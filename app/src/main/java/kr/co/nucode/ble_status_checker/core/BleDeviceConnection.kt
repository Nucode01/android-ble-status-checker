package kr.co.nucode.ble_status_checker.core

/**
 * 단일 기기 GATT 연결 + 실시간 RSSI 폴링(D1). 소유자는 DeviceDetailViewModel 단독.
 * 콜백은 구현에서 주입된 dispatcher 로 마샬링된 뒤 호출된다(D5).
 *
 * 재시도는 여기서 하지 않는다 — 실패만 통지하고 재시도 결정은 상위 ConnectionReducer 몫(D3).
 */
interface BleDeviceConnection {
    var onConnected: (() -> Unit)?
    var onFailedToConnect: ((String) -> Unit)?
    var onDisconnected: (() -> Unit)?
    var onRssiRead: ((Int) -> Unit)?

    fun connect()
    fun disconnect()
    fun startRssiPolling()
    fun stopRssiPolling()
}
