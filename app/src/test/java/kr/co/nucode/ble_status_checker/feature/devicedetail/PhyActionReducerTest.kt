package kr.co.nucode.ble_status_checker.feature.devicedetail

import kr.co.nucode.ble_status_checker.domain.BlePhy
import kr.co.nucode.ble_status_checker.domain.ConnectFailure
import kr.co.nucode.ble_status_checker.domain.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * PHY 액션(PhySelected/PhyUpdated)이 연결 상태머신 **밖**임을 게이트한다:
 * reduceConnection 은 어떤 상태에서도 상태를 바꾸지 않고(자동 무시), connectionEffect 도 null 이어야 한다.
 * (PHY 부가 상태 preferredPhy/activePhy 갱신은 DeviceDetailViewModel 이 별도로 처리 — 리듀서 불변 보장.)
 */
class PhyActionReducerTest {

    private val allStates = listOf(
        ConnectionState.Idle,
        ConnectionState.Connecting(attempt = 1),
        ConnectionState.Connected(rssi = -50),
        ConnectionState.Disconnecting,
        ConnectionState.Failed(reason = ConnectFailure.Timeout),
    )

    @Test
    fun phySelected_never_changes_state_and_emits_no_effect() {
        val action = ConnectionAction.PhySelected(BlePhy.LE_2M)
        allStates.forEach { prev ->
            val next = reduceConnection(prev, action)
            assertEquals(prev, next)
            assertNull(connectionEffect(action, prev, next))
        }
    }

    @Test
    fun phyUpdated_never_changes_state_and_emits_no_effect() {
        val action = ConnectionAction.PhyUpdated(BlePhy.LE_CODED)
        allStates.forEach { prev ->
            val next = reduceConnection(prev, action)
            assertEquals(prev, next)
            assertNull(connectionEffect(action, prev, next))
        }
    }
}
