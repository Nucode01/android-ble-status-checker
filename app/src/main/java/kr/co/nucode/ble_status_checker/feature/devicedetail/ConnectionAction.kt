package kr.co.nucode.ble_status_checker.feature.devicedetail

import kr.co.nucode.ble_status_checker.domain.BlePhy
import kr.co.nucode.ble_status_checker.domain.ConnectFailure

/**
 * 기기 상세(연결) 화면 인텐트. 버튼 탭 / Core 콜백 / 화면 생명주기가 발생시킨다.
 * (state, action) 미정의 조합은 [reduceConnection] 에서 자동 무시된다.
 */
sealed interface ConnectionAction {
    /** Connect 버튼 탭(Idle). */
    data object ConnectTapped : ConnectionAction

    /** Disconnect 버튼 탭(Connecting/Connected). */
    data object DisconnectTapped : ConnectionAction

    /** 재연결 버튼 탭(Failed). */
    data object RetryTapped : ConnectionAction

    /** Core onConnected 콜백. */
    data object DidConnect : ConnectionAction

    /** Core onFailedToConnect 콜백. 재시도/실패 결정은 리듀서 몫. */
    data class DidFailToConnect(val reason: ConnectFailure) : ConnectionAction

    /** Core onDisconnected 콜백. */
    data object DidDisconnect : ConnectionAction

    /** Core onRssiRead 콜백. Connected 일 때만 색/값 갱신. */
    data class RssiUpdated(val rssi: Int) : ConnectionAction

    /** 화면 백그라운드 이탈(ON_STOP). 연결 유지, 폴링만 일시정지. */
    data object AppStopped : ConnectionAction

    /** 화면 포그라운드 복귀(ON_START). 연결 중이면 폴링 재개. */
    data object AppStarted : ConnectionAction

    /**
     * 사용자가 연결 PHY 선택(UI 세그먼트). 연결 상태머신 밖(PHY 는 연결 상태 아님) —
     * VM 의 preferredPhy 만 갱신, ConnectionState 는 불변. Idle/Failed 일 때만 UI 활성.
     */
    data class PhySelected(val phy: BlePhy) : ConnectionAction

    /**
     * Core onPhyChanged 콜백. 협상된 PHY 통지 — VM 의 activePhy 갱신, ConnectionState 는 불변.
     */
    data class PhyUpdated(val phy: BlePhy) : ConnectionAction
}
