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
 * [BleCentral] 의 android.bluetooth 구현. 스캔 + 어댑터/위치 상태 브로드캐스트를 소유하고
 * 모든 바인더-스레드 콜백을 주입된 [dispatcher](기본 메인 스레드)로 넘겨 실행한다.
 */
class AndroidBleCentral(
    private val context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
) : BleCentral {

    override var onAdapterStateChanged: ((BluetoothAdapterState) -> Unit)? = null
    override var onDeviceDiscovered: ((DiscoveredDevice) -> Unit)? = null
    override var onScanFailed: ((Int) -> Unit)? = null

    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    private val bluetoothManager: BluetoothManager? =
        context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter?
        get() = bluetoothManager?.adapter

    /** 스캔 캐시. 바인더 스레드(onScanResult) 와 조회 스레드가 함께 접근 → ConcurrentHashMap. */
    private val scanCache = ConcurrentHashMap<String, BluetoothDevice>()

    private var scanner: BluetoothLeScanner? = null

    /** 메인(start/stopScan)과 바인더 스레드(onScanFailed)가 함께 쓰는 플래그 → @Volatile. */
    @Volatile
    private var scanning = false

    private var adapterReceiverRegistered = false
    private var locationReceiverRegistered = false

    // region 스캔

    @SuppressLint("MissingPermission")
    override fun startScan() {
        if (scanning) return
        val leScanner = adapter?.bluetoothLeScanner ?: return
        scanner = leScanner
        // 저지연 모드 + 같은 기기의 매 광고마다 즉시 콜백(reportDelay 0 = 배칭 없음) — 실시간 RSSI 갱신용.
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
            .setReportDelay(0)
            .build()
        // 필터 null = 모든 광고 수신(걸러내기는 앱 레벨 필터가 담당). 필터 없는 스캔은 화면이 꺼지면
        // 결과가 제한될 수 있으나 이 앱은 포그라운드 전용이라 무방. startScan 은 어댑터가 꺼지는 중이거나
        // 권한 회수 직후면 예외가 날 수 있어 runCatching.
        runCatching { leScanner.startScan(null, settings, scanCallback) }
            .onSuccess { scanning = true }
    }

    @SuppressLint("MissingPermission")
    override fun stopScan() {
        if (!scanning) return
        scanner?.let { runCatching { it.stopScan(scanCallback) } } // 어댑터 off 진행 중 예외 방어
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
            // 메인으로 넘기기 전에 캡처해야 staleness 가 dispatcher 지연에 오염되지 않는다.
            val discovered = DiscoveredDevice(
                id = device.address,
                displayName = result.scanRecord?.deviceName, // device.name 재조회 안 함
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
            // 스로틀(SCAN_FAILED_SCANNING_TOO_FREQUENTLY) 등 스캔 실패를 침묵시키지 않고
            // 에러 채널로 표면화한다. 리듀서가 스캔과 사용자 의도(userScanEnabled)를 함께 내려
            // 버튼이 Scan 으로 돌아가고, 화면이 코드별 문구를 띄운다.
            // 어댑터 상태 변화는 브로드캐스트 리시버가 독립적으로 감시하므로 여기서 재통지하지 않는다.
            scanning = false
            scope.launch { onScanFailed?.invoke(errorCode) }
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

    /**
     * 위치 서비스 on/off *상태 조회* — "위치 API 호출 금지" 원칙의 유일한 예외(실제 위치는 읽지 않는다).
     * API31+ 는 neverForLocation 이라 항상 true.
     */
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
        onScanFailed = null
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
