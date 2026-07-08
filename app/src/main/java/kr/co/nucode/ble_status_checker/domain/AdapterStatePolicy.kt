package kr.co.nucode.ble_status_checker.domain

/**
 * 세 소스(어댑터 존재/권한/위치서비스/on-off)를 하나의 어댑터 상태로 합성한다(D2).
 *
 * 우선순위(첫 true 반환):
 *  1. !exists      -> unsupported
 *  2. !permitted   -> unauthorized
 *  3. !locationOn  -> locationDisabled  (API31+ 에서는 항상 true 취급 = neverForLocation)
 *  4. !enabled     -> off
 *  5. else         -> on
 */
fun composeAdapterState(
    exists: Boolean,
    enabled: Boolean,
    permitted: Boolean,
    locationOn: Boolean,
): BluetoothAdapterState = when {
    !exists -> BluetoothAdapterState.unsupported
    !permitted -> BluetoothAdapterState.unauthorized
    !locationOn -> BluetoothAdapterState.locationDisabled
    !enabled -> BluetoothAdapterState.off
    else -> BluetoothAdapterState.on
}
