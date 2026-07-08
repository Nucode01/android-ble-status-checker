package kr.co.nucode.ble_status_checker.core

import kr.co.nucode.ble_status_checker.domain.BlePhy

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

    /** 협상된 PHY 통지(연결 시 지정 + 연결 후 readPhy 결과). dispatcher 마샬링 후 호출(D5). */
    var onPhyChanged: ((BlePhy) -> Unit)?

    /**
     * 연결 시작. [phy] 로 선호 PHY 지정(API 26+에서만 유효, 24~25 는 무시).
     * 기본값 LE_1M 으로 기존 호출부 후방호환.
     */
    fun connect(phy: BlePhy = BlePhy.LE_1M)
    fun disconnect()
    fun startRssiPolling()
    fun stopRssiPolling()
}
