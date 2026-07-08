package kr.co.nucode.ble_status_checker.domain

/**
 * DeviceDetail 화면의 연결 상태. Connecting 은 재시도 정책(D3)을 위해 attempt 를 보유한다.
 */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data class Connecting(val attempt: Int) : ConnectionState
    data class Connected(val rssi: Int?) : ConnectionState
    data object Disconnecting : ConnectionState
    data class Failed(val message: String) : ConnectionState
}
