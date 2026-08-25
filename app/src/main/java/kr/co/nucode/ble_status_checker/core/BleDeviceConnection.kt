package kr.co.nucode.ble_status_checker.core

import kr.co.nucode.ble_status_checker.domain.BlePhy
import kr.co.nucode.ble_status_checker.domain.ConnectFailure

/**
 * 단일 기기 GATT 연결 + 실시간 RSSI 폴링. 소유자는 DeviceDetailViewModel 단독.
 * 콜백은 구현에서 주입된 dispatcher(기본 메인 스레드)로 넘겨진 뒤 호출된다.
 *
 * 재시도는 여기서 하지 않는다 — 실패만 통지하고 재시도 결정은 상위 ConnectionReducer 몫.
 */
interface BleDeviceConnection {
    var onConnected: (() -> Unit)?
    /** 실패 원인만 전달한다 — 표시 문구는 View 가 만든다. */
    var onFailedToConnect: ((ConnectFailure) -> Unit)?
    var onDisconnected: (() -> Unit)?
    var onRssiRead: ((Int) -> Unit)?

    /** 협상된 PHY 통지(연결 시 지정 + 연결 후 readPhy 결과). dispatcher 스레드로 넘긴 뒤 호출. */
    var onPhyChanged: ((BlePhy) -> Unit)?

    /**
     * 연결 시작. [phy] 로 선호 PHY 지정(API 26+에서만 유효, 24~25 는 무시).
     * 기본값 LE_1M — 모든 BLE 기기가 지원하는 기본 PHY.
     */
    fun connect(phy: BlePhy = BlePhy.LE_1M)
    fun disconnect()
    fun startRssiPolling()
    fun stopRssiPolling()
}
