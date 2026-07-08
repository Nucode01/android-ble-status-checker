package kr.co.nucode.ble_status_checker.feature.devicedetail

import android.bluetooth.BluetoothDevice
import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kr.co.nucode.ble_status_checker.core.BleDeviceConnection
import kr.co.nucode.ble_status_checker.domain.ConnectionState

/**
 * 기기 상세(연결) 화면 ViewModel(D1, D4).
 *
 * [connectionFactory] 를 **주입**받아 [BleDeviceConnection] 을 생성한다 — 직접 `new` 금지(D1).
 * fake 팩토리를 주입하면 콜백→Action 매핑, effect→실제 호출을 단위 테스트로 검증 가능.
 *
 * - [send] 가 순수 [reduceConnection] 으로 상태를 갱신하고 [connectionEffect] 를 실제 Core 호출로 실행한다.
 * - StartConnect/Retry 는 항상 **새 인스턴스**를 만든다(D3): core 는 실패 시 closed=true 라
 *   같은 인스턴스를 재connect 하면 콜백이 무시된다. 그래서 재시도도 새로 생성해야 한다.
 * - [onCleared] 정리 순서 고정: stopRssiPolling() → disconnect() → 콜백 null(D4).
 * - 백그라운드: Screen 이 ON_STOP→[ConnectionAction.AppStopped], ON_START→[ConnectionAction.AppStarted]
 *   를 보내면 연결은 유지한 채 폴링만 일시정지/재개한다(D4).
 */
class DeviceDetailViewModel(
    private val device: BluetoothDevice,
    private val connectionFactory: (BluetoothDevice) -> BleDeviceConnection,
) : ViewModel() {

    private val _state = MutableStateFlow<ConnectionState>(ConnectionState.Idle)
    val state: StateFlow<ConnectionState> = _state.asStateFlow()

    /** 현재 GATT 연결 인스턴스. 실패/끊김 후에도 다음 connect 까지 참조 유지, 재연결 시 교체. */
    private var connection: BleDeviceConnection? = null

    fun send(action: ConnectionAction) {
        val prev = _state.value
        val next = reduceConnection(prev, action)
        _state.value = next
        when (connectionEffect(action, prev, next)) {
            ConnectionEffect.StartConnect, ConnectionEffect.Retry -> startNewConnection()
            ConnectionEffect.StartPolling -> connection?.startRssiPolling()
            ConnectionEffect.StopPolling -> connection?.stopRssiPolling()
            ConnectionEffect.Disconnect -> connection?.disconnect()
            null -> Unit
        }
    }

    /**
     * 새 [BleDeviceConnection] 을 만들고 콜백을 Action 으로 배선한 뒤 connect().
     * 기존 인스턴스는 콜백을 떼고 disconnect() 로 확실히 정리한다 — clearCallbacks 만으로는
     * 이전 인스턴스의 GATT/코루틴 스코프가 살아있을 수 있다(A7, failure#2). disconnect() 가
     * gatt.close() + scope.cancel() 을 보장한다(재connect 금지, D3).
     */
    private fun startNewConnection() {
        connection?.let { old ->
            old.clearCallbacks() // 옛 인스턴스 콜백이 이 VM 으로 재진입하지 않도록 먼저 해제
            old.disconnect()     // A7: gatt close + 인스턴스 scope cancel 보장
        }
        val next = connectionFactory(device).apply {
            onConnected = { send(ConnectionAction.DidConnect) }
            onFailedToConnect = { message -> send(ConnectionAction.DidFailToConnect(message)) }
            onDisconnected = { send(ConnectionAction.DidDisconnect) }
            onRssiRead = { rssi -> send(ConnectionAction.RssiUpdated(rssi)) }
        }
        connection = next
        next.connect()
    }

    override fun onCleared() {
        connection?.let { c ->
            c.stopRssiPolling() // 순서 고정(D4): 폴링 정지 먼저
            c.disconnect()      // 그다음 disconnect(내부에서 close 는 콜백에서)
            c.clearCallbacks()  // 마지막으로 콜백 null — 정리 중 재진입 차단
        }
        connection = null
    }

    private fun BleDeviceConnection.clearCallbacks() {
        onConnected = null
        onFailedToConnect = null
        onDisconnected = null
        onRssiRead = null
    }
}
