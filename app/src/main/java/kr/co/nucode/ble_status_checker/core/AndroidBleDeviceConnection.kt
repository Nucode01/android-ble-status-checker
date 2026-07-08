package kr.co.nucode.ble_status_checker.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothProfile
import android.content.Context
import android.os.Build
import androidx.annotation.RequiresApi
import kr.co.nucode.ble_status_checker.domain.BlePhy
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicBoolean

/**
 * [BleDeviceConnection] 의 android.bluetooth 구현(D1,D4,D5).
 * connectGatt(TRANSPORT_LE) + 10초 타임아웃 + RSSI 폴링(콜백 직렬화) + dead-gatt closed 가드.
 *
 * 재시도는 하지 않는다 — status != GATT_SUCCESS 는 실패만 통지하고 재시도는 상위 리듀서 몫(D3).
 *
 * 동시성: 바인더-스레드 콜백([gattCallback])과 [dispatcher] 코루틴(폴링/타임아웃)이 내부 상태를
 * 공유하므로 크로스-스레드로 보이는 필드는 모두 @Volatile / Atomic 이다(A1).
 */
class AndroidBleDeviceConnection(
    private val device: BluetoothDevice,
    private val context: Context,
    private val dispatcher: CoroutineDispatcher = Dispatchers.Main,
) : BleDeviceConnection {

    override var onConnected: (() -> Unit)? = null
    override var onFailedToConnect: ((String) -> Unit)? = null
    override var onDisconnected: (() -> Unit)? = null
    override var onRssiRead: ((Int) -> Unit)? = null
    override var onPhyChanged: ((BlePhy) -> Unit)? = null

    private val scope = CoroutineScope(dispatcher + SupervisorJob())

    /** 바인더 콜백에서 쓰고 dispatcher 코루틴에서 읽음 → @Volatile 가시성(A1). */
    @Volatile
    private var gatt: BluetoothGatt? = null

    /** dead gatt 재진입 차단(D4). close() 직전 true 로 세팅. */
    @Volatile
    private var closed = false

    /** STATE_CONNECTED 콜백에서 쓰고 타임아웃/에러 경로에서 읽음 → @Volatile(A1). */
    @Volatile
    private var connected = false

    /**
     * connect 시도의 결과 확정 가드(A3): 성공(onConnected) 과 실패(timeout/GATT error) 가
     * 별도 스레드에서 경합해도 **최초 1회만** 확정되게 CAS. timeout↔GATT-error 이중 실패 통지 차단.
     */
    private val connectResolved = AtomicBoolean(false)

    private var connectTimeoutJob: Job? = null
    private var rssiPollingJob: Job? = null

    /** RSSI 폴링 직렬화(D5): readRemoteRssi() 후 onReadRemoteRssi 콜백을 이 deferred 로 대기. */
    @Volatile
    private var rssiDeferred: CompletableDeferred<Pair<Int, Int>>? = null

    /**
     * RSSI 폴링 세션 세대(A2 재설계 — generation token). start 마다 증가해 세션을 식별하고,
     * stop 마다 증가해 진행 중 세션을 무효화한다. 폴링 루프는 시작 시 세대를 캡처하고, 결과를
     * 반영하기 전 `rssiSession == 캡처값` 을 확인 — stop/restart 로 세대가 바뀌면 그 결과를 버린다.
     * count 누적이 없어 고아 카운트(sticky 영구정지)가 생기지 않는다.
     */
    @Volatile
    private var rssiSession = 0

    /** readPhy() 응답(onPhyRead) 대기용 — RSSI 와 같은 폴링 코루틴에서 직렬 처리(GATT 커맨드 슬롯 1개). */
    @Volatile
    private var phyDeferred: CompletableDeferred<Pair<Int, Int>>? = null

    @SuppressLint("MissingPermission")
    override fun connect(phy: BlePhy) {
        if (closed) return
        // A5: 세션 중 권한 회수 시 connectGatt 가 SecurityException → runCatching 으로 실패 라우팅.
        val g = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                // API 26+: 선호 PHY 를 마스크로 지정(연결 시 지정만 — setPreferredPhy 변경은 스코프 밖).
                device.connectGatt(
                    context,
                    /* autoConnect = */ false,
                    gattCallback,
                    BluetoothDevice.TRANSPORT_LE, // 듀얼모드 transport 오판 방지
                    phyMask(phy),
                )
            } else {
                // API 24~25: PHY 미지원 — 기존 4-arg. phy 무시.
                device.connectGatt(
                    context,
                    /* autoConnect = */ false,
                    gattCallback,
                    BluetoothDevice.TRANSPORT_LE,
                )
            }
        }.getOrNull()
        if (g == null) {
            // connectGatt 실패(권한 회수/null 반환) → 실패 통지 + 정리(A3,A5).
            if (connectResolved.compareAndSet(false, true)) {
                closeGatt()
                notifyTerminal { onFailedToConnect?.invoke("connect failed") }
            }
            return
        }
        gatt = g
        // 10초 타임아웃 — 콜백이 안 오면 정리하고 실패 통지. 성공/GATT-error 와 경합해도 최초 1회만(A3).
        connectTimeoutJob = scope.launch {
            delay(CONNECT_TIMEOUT_MS)
            if (connectResolved.compareAndSet(false, true)) {
                closeGatt()
                notifyTerminal { onFailedToConnect?.invoke("connect timeout") }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun disconnect() {
        stopRssiPolling()
        connectTimeoutJob?.cancel()
        val g = gatt
        if (g == null) {
            // 이미 닫혔거나 연결 전 — 남은 코루틴 정리(A7).
            disposeScope()
            return
        }
        // disconnect → onConnectionStateChange(STATE_DISCONNECTED) 에서 close.
        runCatching { g.disconnect() }
        // A4: STATE_DISCONNECTED 콜백 유실 시 gatt.close() 영구 미호출(GATT 클라이언트 누수) 방지 —
        // bounded timeout 후 미도착이면 강제 close + 끊김 통지.
        scope.launch {
            delay(CONNECT_TIMEOUT_MS)
            if (!closed) {
                closeGatt()
                notifyTerminal { onDisconnected?.invoke() }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun startRssiPolling() {
        if (closed) return
        if (rssiPollingJob?.isActive == true) return
        val session = ++rssiSession // 이 폴링 세션 세대(A2)
        rssiPollingJob = scope.launch {
            // GATT 커맨드 직렬화(HIGH fix): readRemoteRssi 전에 PHY 를 같은 코루틴에서 1회 조회 —
            // readPhy/readRemoteRssi 가 별도 경로에서 동시에 아웃스탠딩되어 슬롯 충돌하는 것을 방지.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val g = gatt
                if (g != null && !closed) {
                    val phyDef = CompletableDeferred<Pair<Int, Int>>()
                    phyDeferred = phyDef
                    val started = runCatching { g.readPhy() }.isSuccess
                    if (started) {
                        val res = withTimeoutOrNull(RSSI_CALLBACK_TIMEOUT_MS) { phyDef.await() }
                        if (res != null && rssiSession == session) dispatchPhy(res.first, res.second)
                    }
                    phyDeferred = null
                }
            }
            while (isActive && !closed && rssiSession == session) {
                val g = gatt ?: break
                val deferred = CompletableDeferred<Pair<Int, Int>>()
                rssiDeferred = deferred
                // A5: 권한 회수 시 readRemoteRssi 가 SecurityException → getOrDefault(false) 로 안전 종료.
                val started = runCatching { g.readRemoteRssi() }.getOrDefault(false)
                if (!started) {
                    rssiDeferred = null
                    break
                }
                // 콜백 도착까지 대기(고정 간격 아님). 방어적 타임아웃으로 무한 대기 차단.
                val result = withTimeoutOrNull(RSSI_CALLBACK_TIMEOUT_MS) { deferred.await() }
                rssiDeferred = null
                // stop/restart 로 세대가 바뀌었으면 이 결과는 무효(오염 방지) — 반영 없이 종료(A2).
                if (rssiSession != session) break
                if (result != null) {
                    val (rssi, status) = result
                    if (status == BluetoothGatt.GATT_SUCCESS && rssi != 127) {
                        onRssiRead?.invoke(rssi) // 이미 dispatcher 스코프 내부 → 마샬링 완료.
                    }
                }
                // 타임아웃(result==null)이어도 폴링을 끝내지 않고 다음 주기 재시도 —
                // 콜백 일시 유실이 폴링 영구 정지로 이어지지 않게(failure#1 개선).
                delay(RSSI_POLL_INTERVAL_MS) // 콜백 도착 후 1초(D5)
            }
        }
    }

    override fun stopRssiPolling() {
        // A2: 세대를 올려 진행 중 루프의 결과를 무효화(다음 콜백이 새 세션을 오염시키지 않음).
        rssiSession++
        rssiPollingJob?.cancel()
        rssiPollingJob = null
        rssiDeferred?.cancel()
        rssiDeferred = null
        phyDeferred?.cancel()
        phyDeferred = null
    }

    @SuppressLint("MissingPermission")
    private fun closeGatt() {
        closed = true // close() 직전 closed=true (D4)
        // A5: close 는 권한 회수 상태에서도 반드시 실행돼야 하므로 runCatching 으로 보호.
        runCatching { gatt?.close() }
        gatt = null
    }

    /**
     * 마샬링된 종료 콜백을 전달한 뒤 이 인스턴스의 스코프를 정리(A7). 콜백 전달 완료 후 취소하므로
     * 통지가 유실되지 않는다. 이후 폴링/타임아웃 잔여 잡도 함께 취소돼 버려진 인스턴스가 누수되지 않는다.
     */
    private fun notifyTerminal(deliver: () -> Unit) {
        scope.launch { deliver() }.invokeOnCompletion { disposeScope() }
    }

    /** 이 인스턴스의 모든 코루틴 정리(A7). idempotent — 정상 동작 중엔 종료/실패 경로에서만 호출. */
    private fun disposeScope() {
        scope.cancel()
    }

    private val gattCallback = object : BluetoothGattCallback() {
        // readPhy() 는 BLUETOOTH_CONNECT 필요 — runCatching 으로 SecurityException 방어(A5)하므로 억제.
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (closed) return // dead gatt 재진입 차단(D4)

            if (status != BluetoothGatt.GATT_SUCCESS) {
                if (!connected) {
                    // 연결 단계 실패(Status 133/GATT_ERROR 포함): 재시도 안 하고 실패만 통지(D3).
                    // connect 타임아웃과 경합해도 CAS 로 최초 1회만(A3).
                    if (connectResolved.compareAndSet(false, true)) {
                        connectTimeoutJob?.cancel()
                        closeGatt()
                        notifyTerminal { onFailedToConnect?.invoke("GATT error $status") }
                    }
                } else {
                    // 연결 후 에러 드롭 → 끊김으로 처리(closed 가드로 재진입 차단). 정상 disconnect 경로와 정합.
                    closeGatt()
                    notifyTerminal { onDisconnected?.invoke() }
                }
                return
            }

            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    // 타임아웃과 경합 — CAS 로 최초 1회만 성공 확정(A3).
                    if (connectResolved.compareAndSet(false, true)) {
                        connected = true
                        connectTimeoutJob?.cancel()
                        // discoverServices() 호출 안 함 — RSSI 만 필요(스코프).
                        // PHY 조회(readPhy)는 여기서 하지 않는다 — 여기서 발사하면 그 응답 전에
                        // onConnected→StartPolling→readRemoteRssi 가 먼저 나가 두 GATT 커맨드가 동시
                        // 아웃스탠딩(슬롯 1개)이 된다. 폴링 코루틴 첫머리에서 직렬로 1회 조회한다.
                        scope.launch { onConnected?.invoke() }
                    }
                }

                BluetoothProfile.STATE_DISCONNECTED -> {
                    closeGatt()
                    notifyTerminal { onDisconnected?.invoke() }
                }
            }
        }

        override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
            if (closed) return
            // 현재 대기 중인 deferred 를 완료(volatile 읽기, complete 는 thread-safe·멱등).
            // stale/무효 세션 판정은 폴링 루프의 rssiSession 비교가 담당(A2) — 여기선 카운팅하지 않는다.
            rssiDeferred?.complete(rssi to status)
        }

        override fun onPhyUpdate(g: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            if (closed) return // dead gatt 재진입 차단(D4)
            // 이 콜백은 API 26+ 에서만 발생하지만 lint(NewApi) 만족 위해 SDK 가드도 둔다.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) dispatchPhy(txPhy, status)
        }

        override fun onPhyRead(g: BluetoothGatt, txPhy: Int, rxPhy: Int, status: Int) {
            if (closed) return // dead gatt 재진입 차단(D4)
            // readPhy() 요청의 응답 — 폴링 코루틴이 직렬 대기 중이므로 deferred 로만 전달(HIGH fix).
            // dispatchPhy(마샬링·정규화)는 폴링 루프가 결과를 받아 수행한다.
            phyDeferred?.complete(txPhy to status)
        }
    }

    /** LE_1M/2M/CODED → Android 연결 PHY 마스크(도메인 순수 유지 위해 매핑은 여기). */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun phyMask(phy: BlePhy): Int = when (phy) {
        BlePhy.LE_1M -> BluetoothDevice.PHY_LE_1M_MASK
        BlePhy.LE_2M -> BluetoothDevice.PHY_LE_2M_MASK
        BlePhy.LE_CODED -> BluetoothDevice.PHY_LE_CODED_MASK
    }

    /**
     * onPhyUpdate/onPhyRead 공통 처리(바인더 스레드). status==GATT_SUCCESS 일 때 txPhy 를
     * BlePhy 로 정규화한 뒤 **dispatcher 로 마샬링**해 통지한다(A1/D5 — 바인더 스레드 직접 람다 호출 금지).
     *
     * txPhy 만 사용 — 표시 대상은 단일 PHY 라벨이고 대칭 연결에선 tx/rx PHY 가 통상 동일하다.
     * 정규화 불가(알 수 없는 값)면 통지하지 않는다.
     */
    @RequiresApi(Build.VERSION_CODES.O)
    private fun dispatchPhy(txPhy: Int, status: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) return
        val phy = when (txPhy) {
            BluetoothDevice.PHY_LE_1M -> BlePhy.LE_1M
            BluetoothDevice.PHY_LE_2M -> BlePhy.LE_2M
            BluetoothDevice.PHY_LE_CODED -> BlePhy.LE_CODED
            else -> return
        }
        scope.launch { onPhyChanged?.invoke(phy) }
    }

    private companion object {
        const val CONNECT_TIMEOUT_MS = 10_000L
        const val RSSI_POLL_INTERVAL_MS = 1_000L
        const val RSSI_CALLBACK_TIMEOUT_MS = 5_000L
    }
}
