package kr.co.nucode.ble_status_checker.feature.devicedetail

import kr.co.nucode.ble_status_checker.domain.ConnectFailure
import kr.co.nucode.ble_status_checker.domain.ConnectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * ConnectionReducer transition table 게이트. 각 셀 + 재시도 정책 + 늦게 온 콜백 무시 +
 * 백그라운드 폴링 effect 검증.
 */
class ConnectionReducerTest {

    private fun effect(action: ConnectionAction, prev: ConnectionState): ConnectionEffect? =
        connectionEffect(action, prev, reduceConnection(prev, action))

    // region Idle

    @Test
    fun idle_connectTapped_goes_connecting1_and_emits_startConnect() {
        val prev = ConnectionState.Idle
        val next = reduceConnection(prev, ConnectionAction.ConnectTapped)

        assertEquals(ConnectionState.Connecting(1), next)
        assertEquals(ConnectionEffect.StartConnect, effect(ConnectionAction.ConnectTapped, prev))
    }

    @Test
    fun idle_ignores_unrelated_actions() {
        val prev = ConnectionState.Idle
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DidConnect))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DidDisconnect))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.RssiUpdated(-50)))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DisconnectTapped))
    }

    @Test
    fun idle_appStopped_no_state_change_and_no_polling_effect() {
        val prev = ConnectionState.Idle
        val next = reduceConnection(prev, ConnectionAction.AppStopped)
        assertEquals(prev, next)
        // 연결 안 된 상태에선 폴링 effect 없음.
        assertNull(effect(ConnectionAction.AppStopped, prev))
    }

    // endregion

    // region Connecting — 재시도 정책

    @Test
    fun connecting_didConnect_goes_connected_null_and_emits_startPolling() {
        val prev = ConnectionState.Connecting(1)
        val next = reduceConnection(prev, ConnectionAction.DidConnect)

        assertEquals(ConnectionState.Connected(null), next)
        assertEquals(ConnectionEffect.StartPolling, effect(ConnectionAction.DidConnect, prev))
    }

    @Test
    fun connecting1_didFail_retries_to_connecting2_and_emits_retry() {
        val prev = ConnectionState.Connecting(1)
        val action = ConnectionAction.DidFailToConnect(ConnectFailure.GattError(133))
        val next = reduceConnection(prev, action)

        assertEquals(ConnectionState.Connecting(2), next)
        assertEquals(ConnectionEffect.Retry, effect(action, prev))
    }

    @Test
    fun connecting2_didFail_goes_failed_and_emits_no_effect() {
        val prev = ConnectionState.Connecting(2)
        val action = ConnectionAction.DidFailToConnect(ConnectFailure.GattError(133))
        val next = reduceConnection(prev, action)

        assertEquals(ConnectionState.Failed(ConnectFailure.GattError(133)), next)
        // 캡 도달 — 재시도 없음, effect 없음.
        assertNull(effect(action, prev))
    }

    @Test
    fun connecting_disconnectTapped_goes_disconnecting_and_emits_disconnect() {
        val prev = ConnectionState.Connecting(1)
        val next = reduceConnection(prev, ConnectionAction.DisconnectTapped)

        assertEquals(ConnectionState.Disconnecting, next)
        assertEquals(ConnectionEffect.Disconnect, effect(ConnectionAction.DisconnectTapped, prev))
    }

    @Test
    fun connecting_ignores_late_didDisconnect_and_rssiUpdated() {
        val prev = ConnectionState.Connecting(1)
        // 늦게 온 콜백: 연결 진행 중 disconnect/rssi 콜백은 무시.
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DidDisconnect))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.RssiUpdated(-40)))
        assertNull(effect(ConnectionAction.DidDisconnect, prev))
        assertNull(effect(ConnectionAction.RssiUpdated(-40), prev))
    }

    // endregion

    // region Connected

    @Test
    fun connected_rssiUpdated_replaces_rssi_no_effect() {
        val prev = ConnectionState.Connected(-70)
        val next = reduceConnection(prev, ConnectionAction.RssiUpdated(-45))

        assertEquals(ConnectionState.Connected(-45), next) // 실시간 색 갱신용 값 교체
        assertNull(effect(ConnectionAction.RssiUpdated(-45), prev))
    }

    @Test
    fun connected_disconnectTapped_goes_disconnecting_and_emits_disconnect() {
        val prev = ConnectionState.Connected(-55)
        val next = reduceConnection(prev, ConnectionAction.DisconnectTapped)

        assertEquals(ConnectionState.Disconnecting, next)
        // disconnect() 가 내부에서 폴링도 정지하므로 Disconnect effect 하나면 충분.
        assertEquals(ConnectionEffect.Disconnect, effect(ConnectionAction.DisconnectTapped, prev))
    }

    @Test
    fun connected_didDisconnect_goes_idle_and_emits_stopPolling() {
        val prev = ConnectionState.Connected(-55)
        val next = reduceConnection(prev, ConnectionAction.DidDisconnect)

        assertEquals(ConnectionState.Idle, next)
        assertEquals(ConnectionEffect.StopPolling, effect(ConnectionAction.DidDisconnect, prev))
    }

    @Test
    fun connected_ignores_late_didConnect() {
        val prev = ConnectionState.Connected(-55)
        // 늦게 온 콜백: 이미 연결됨 상태에서 중복 DidConnect 무시.
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DidConnect))
        assertNull(effect(ConnectionAction.DidConnect, prev))
    }

    @Test
    fun connected_appStopped_keeps_state_and_emits_stopPolling() {
        val prev = ConnectionState.Connected(-55)
        val next = reduceConnection(prev, ConnectionAction.AppStopped)

        // 백그라운드 진입: 연결은 유지(상태 불변), 폴링만 정지.
        assertEquals(prev, next)
        assertEquals(ConnectionEffect.StopPolling, effect(ConnectionAction.AppStopped, prev))
    }

    @Test
    fun connected_appStarted_keeps_state_and_emits_startPolling() {
        val prev = ConnectionState.Connected(-55)
        val next = reduceConnection(prev, ConnectionAction.AppStarted)

        // 포그라운드 복귀: 연결 유지, 폴링 재개.
        assertEquals(prev, next)
        assertEquals(ConnectionEffect.StartPolling, effect(ConnectionAction.AppStarted, prev))
    }

    // endregion

    // region Disconnecting

    @Test
    fun disconnecting_didDisconnect_goes_idle_no_effect() {
        val prev = ConnectionState.Disconnecting
        val next = reduceConnection(prev, ConnectionAction.DidDisconnect)

        assertEquals(ConnectionState.Idle, next)
        // 이미 disconnect() 로 폴링 정지됨 — 추가 effect 없음.
        assertNull(effect(ConnectionAction.DidDisconnect, prev))
    }

    @Test
    fun disconnecting_ignores_late_rssiUpdated() {
        val prev = ConnectionState.Disconnecting
        // 늦게 온 콜백: 끊는 중 RSSI 콜백 무시.
        assertEquals(prev, reduceConnection(prev, ConnectionAction.RssiUpdated(-50)))
        assertNull(effect(ConnectionAction.RssiUpdated(-50), prev))
    }

    // endregion

    // region Failed

    @Test
    fun failed_retryTapped_reconnects_to_connecting1_and_emits_startConnect() {
        val prev = ConnectionState.Failed(ConnectFailure.GattError(133))
        val next = reduceConnection(prev, ConnectionAction.RetryTapped)

        assertEquals(ConnectionState.Connecting(1), next)
        assertEquals(ConnectionEffect.StartConnect, effect(ConnectionAction.RetryTapped, prev))
    }

    @Test
    fun failed_ignores_unrelated_actions() {
        val prev = ConnectionState.Failed(ConnectFailure.Timeout)
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DidConnect))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.RssiUpdated(-50)))
        assertEquals(prev, reduceConnection(prev, ConnectionAction.DisconnectTapped))
        assertNull(effect(ConnectionAction.DidConnect, prev))
    }

    // endregion
}
