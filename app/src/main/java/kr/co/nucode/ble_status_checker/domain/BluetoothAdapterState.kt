package kr.co.nucode.ble_status_checker.domain

/**
 * BLE 어댑터의 합성 상태. 어댑터 존재 여부 + 권한 + 위치 서비스 + on/off 를
 * [composeAdapterState] 로 하나의 상태로 합성한다.
 */
enum class BluetoothAdapterState {
    unsupported,
    unauthorized,
    locationDisabled,
    off,
    on,
}
