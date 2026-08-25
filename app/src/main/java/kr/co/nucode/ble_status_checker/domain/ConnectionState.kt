package kr.co.nucode.ble_status_checker.domain

/**
 * 연결 실패 원인. 순수 값만 담고 표시 문구는 갖지 않는다 — View 가 @StringRes 로 매핑한다.
 * (스캔 실패가 ScanState.scanFailureCode 로 코드만 넘기는 것과 같은 방식.)
 */
sealed interface ConnectFailure {
    /** connectGatt 가 시작조차 못 함 — 권한 회수, 어댑터 off 등. */
    data object NotStarted : ConnectFailure

    /** 제한 시간 안에 연결 콜백이 오지 않음. */
    data object Timeout : ConnectFailure

    /** GATT 콜백이 실패 status 로 도착. 133(GATT_ERROR)이 최빈. */
    data class GattError(val status: Int) : ConnectFailure
}

/**
 * DeviceDetail 화면의 연결 상태. Connecting 은 재시도 정책을 위해 attempt 를 보유한다.
 */
sealed interface ConnectionState {
    data object Idle : ConnectionState
    data class Connecting(val attempt: Int) : ConnectionState
    data class Connected(val rssi: Int?) : ConnectionState
    data object Disconnecting : ConnectionState
    data class Failed(val reason: ConnectFailure) : ConnectionState
}
