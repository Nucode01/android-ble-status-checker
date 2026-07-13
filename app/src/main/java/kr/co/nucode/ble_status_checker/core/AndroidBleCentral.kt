package kr.co.nucode.ble_status_checker.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.location.LocationManager
import android.os.Build
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.composeAdapterState
import java.util.concurrent.ConcurrentHashMap

/**
 * [BleCentral] 의 android.bluetooth 구현(D1). 스캔 + 어댑터/위치 상태 브로드캐스트를 소유하고
 * 모든 바인더-스레드 콜백을 주입된 [dispatcher] 로 마샬링한다(D5).
 */
class AndroidBleCentral(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
) : BleCentral {

    override var onAdapterStateChanged: ((BluetoothAdapterState) -> Unit)? = null
    override var onDeviceDiscovered: ((DiscoveredDevice) -> Unit)? = null

    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    /** 스캔 캐시. 바인더 스레드(onScanResult) 와 조회 스레드가 함께 접근 → ConcurrentHashMap. */
    private val scanCache = ConcurrentHashMap<String, BluetoothDevice>()

    private var scanner: BluetoothLeScanner? = null
    private var scanning = false

    private var adapterReceiverRegistered = false
    private var locationReceiverRegistered = false

    // region 스캔

    @SuppressLint("MissingPermission")
    override fun startScan() {
        if (scanning) return
        val leScanner = adapter?.bluetoothLeScanner ?: return
        scanner = leScanner
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        runCatching { leScanner.startScan(null, settings, scanCallback) }
            .onSuccess { scanning = true }
    }

    @SuppressLint("MissingPermission")
    override fun stopScan() {
        if (!scanning) return
        scanner?.let { runCatching { it.stopScan(scanCallback) } }
        scanning = false
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val rssi = result.rssi
            if (rssi == 127) return // HCI "RSSI 없음" sentinel — 건너뜀

            val device = result.device
            scanCache[device.address] = device

            val connectable =
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) result.isConnectable else true
            // 바인더-스레드 콜백(런타임)이라 System.currentTimeMillis() 허용 — 실제 수신 시각을
            // 마샬링 전에 캡처해야 staleness 가 dispatcher 지연에 오염되지 않는다.
            val discovered = DiscoveredDevice(
                id = device.address,
                displayName = result.scanRecord?.deviceName, // device.name 재조회 안 함(D8)
                rssi = rssi,
                isConnectable = connectable,
                lastSeen = System.currentTimeMillis(),
                // 광고에 실린 서비스 UUID(연결 불필요). 없으면 빈 목록. UUID.toString() 은 소문자 128-bit.
                serviceUuids = result.scanRecord?.serviceUuids
                    ?.map { it.uuid.toString() }.orEmpty(),
            )
            scope.launch { onDeviceDiscovered?.invoke(discovered) }
        }

        override fun onScanFailed(errorCode: Int) {
            // D6: 스로틀(SCAN_FAILED_SCANNING_TOO_FREQUENTLY) 등 스캔 실패를 침묵시키지 않고
            // 상태로 표면화. 인터페이스에 별도 에러 채널이 없으므로 현재 어댑터 상태를 재통지해
            // 배너가 최신 상태로 갱신되게 한다.
            scanning = false
            scope.launch { onAdapterStateChanged?.invoke(currentAdapterState()) }
        }
    }

    // endregion

    override fun deviceFor(mac: String): BluetoothDevice? =
        scanCache[mac] ?: runCatching { adapter?.getRemoteDevice(mac) }.getOrNull()

    override fun currentAdapterState(): BluetoothAdapterState {
        val a = adapter
        return composeAdapterState(
            exists = a != null,
            enabled = a?.isEnabled == true,
            permitted = hasBlePermissions(context, Build.VERSION.SDK_INT),
            locationOn = isLocationServiceOn(),
        )
    }

    /** 위치 서비스 on/off *상태 조회*(D7 예외 허용). API31+ 는 neverForLocation 이라 항상 true. */
    private fun isLocationServiceOn(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return true
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as? LocationManager
            ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            lm.isLocationEnabled
        } else {
            // API 24~27: isLocationEnabled 미도입 → provider on/off 조회로 대체.
            @Suppress("DEPRECATION")
            (runCatching { lm.isProviderEnabled(LocationManager.GPS_PROVIDER) }.getOrDefault(false) ||
                runCatching { lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) }.getOrDefault(false))
        }
    }

    // region 생명주기 / 브로드캐스트

    override fun start() {
        registerAdapterReceiver()
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) registerLocationReceiver()
        // baseline 상태 통지 — 배너가 브로드캐스트를 기다리지 않고 즉시 올바른 상태를 갖게.
        scope.launch { onAdapterStateChanged?.invoke(currentAdapterState()) }
    }

    override fun dispose() {
        stopScan()
        if (adapterReceiverRegistered) {
            runCatching { context.unregisterReceiver(adapterReceiver) }
            adapterReceiverRegistered = false
        }
        if (locationReceiverRegistered) {
            runCatching { context.unregisterReceiver(locationReceiver) }
            locationReceiverRegistered = false
        }
        onAdapterStateChanged = null
        onDeviceDiscovered = null
        scanCache.clear()
        scope.cancel()
    }

    private val adapterReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                scope.launch { onAdapterStateChanged?.invoke(currentAdapterState()) }
            }
        }
    }

    private val locationReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == LocationManager.PROVIDERS_CHANGED_ACTION) {
                scope.launch { onAdapterStateChanged?.invoke(currentAdapterState()) }
            }
        }
    }

    private fun registerAdapterReceiver() {
        if (adapterReceiverRegistered) return
        ContextCompat.registerReceiver(
            context,
            adapterReceiver,
            IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        adapterReceiverRegistered = true
    }

    private fun registerLocationReceiver() {
        if (locationReceiverRegistered) return
        ContextCompat.registerReceiver(
            context,
            locationReceiver,
            IntentFilter(LocationManager.PROVIDERS_CHANGED_ACTION),
            ContextCompat.RECEIVER_NOT_EXPORTED,
        )
        locationReceiverRegistered = true
    }

    // endregion
}
