package kr.co.nucode.ble_status_checker.feature.devicedetail

import kr.co.nucode.ble_status_checker.domain.ConnectionState

/**
 * 연결 리듀서가 유발하는 부수효과(D3). [DeviceDetailViewModel] 이 실제 Core 호출로 실행한다.
 *  - StartConnect / Retry : connectionFactory 로 **새** BleDeviceConnection 생성 후 connect().
 *  - Disconnect           : connection.disconnect()(내부에서 폴링도 정지).
 *  - StartPolling / StopPolling : RSSI 폴링 on/off(백그라운드 일시정지 포함, D4).
 */
sealed interface ConnectionEffect {
    data object StartConnect : ConnectionEffect
    data object Retry : ConnectionEffect
    data object Disconnect : ConnectionEffect
    data object StartPolling : ConnectionEffect
    data object StopPolling : ConnectionEffect
}

/**
 * 순수 리듀서(D3, plan transition table). when 만으로 (state, action) 전이. 미정의 조합은 상태 그대로(자동 무시).
 *
 * | State \ Action | ConnectTapped | DisconnectTapped | RetryTapped | DidConnect | DidFail | DidDisconnect | RssiUpdated |
 * |---|---|---|---|---|---|---|---|
 * | Idle          | Connecting(1) | -                | -           | -          | -                              | -    | -            |
 * | Connecting(n) | -             | Disconnecting    | -           | Connected  | n<2→Connecting(n+1) / else Failed | ignore | ignore    |
 * | Connected     | -             | Disconnecting    | -           | ignore     | -                              | Idle | Connected(r) |
 * | Disconnecting | -             | -                | -           | -          | -                              | Idle | -            |
 * | Failed        | -             | -                | Connecting(1)| -         | -                              | -    | -            |
 *
 * AppStopped/AppStarted 는 상태를 바꾸지 않는다(Connected 유지) — 폴링 effect 만 낸다([connectionEffect]).
 */
fun reduceConnection(state: ConnectionState, action: ConnectionAction): ConnectionState = when (state) {
    ConnectionState.Idle -> when (action) {
        ConnectionAction.ConnectTapped -> ConnectionState.Connecting(attempt = 1)
        else -> state
    }

    is ConnectionState.Connecting -> when (action) {
        ConnectionAction.DidConnect -> ConnectionState.Connected(rssi = null)
        is ConnectionAction.DidFailToConnect ->
            if (state.attempt < MAX_ATTEMPTS) ConnectionState.Connecting(attempt = state.attempt + 1)
            else ConnectionState.Failed(message = action.message)
        ConnectionAction.DisconnectTapped -> ConnectionState.Disconnecting
        else -> state // DidDisconnect / RssiUpdated 등 늦게 온 콜백 무시
    }

    is ConnectionState.Connected -> when (action) {
        is ConnectionAction.RssiUpdated -> ConnectionState.Connected(rssi = action.rssi)
        ConnectionAction.DisconnectTapped -> ConnectionState.Disconnecting
        ConnectionAction.DidDisconnect -> ConnectionState.Idle
        else -> state // DidConnect 무시 / AppStopped·AppStarted 는 상태 불변(effect 만)
    }

    ConnectionState.Disconnecting -> when (action) {
        ConnectionAction.DidDisconnect -> ConnectionState.Idle
        else -> state
    }

    is ConnectionState.Failed -> when (action) {
        ConnectionAction.RetryTapped -> ConnectionState.Connecting(attempt = 1)
        else -> state
    }
}

/**
 * 전이/액션 기반 효과 계산(D3). 대부분 전이 기반이지만 AppStopped/AppStarted 는 상태를 안 바꾸므로
 * 액션 기반으로 폴링 effect 를 낸다(D4 백그라운드 일시정지).
 *
 * - Idle→Connecting  : StartConnect (새 인스턴스)
 * - Failed→Connecting: StartConnect (재연결, 새 인스턴스)
 * - Connecting→Connecting: Retry (Status 133 등 실패 후 재시도 — **반드시 새 인스턴스**)
 * - Connecting→Connected : StartPolling
 * - *→Disconnecting      : Disconnect (disconnect() 가 내부에서 폴링도 정지)
 * - Connected→Idle       : StopPolling (외부 끊김 — 폴링 루프 정지)
 * - AppStopped(Connected 유지) : StopPolling / AppStarted(Connected 유지) : StartPolling
 */
fun connectionEffect(
    action: ConnectionAction,
    prev: ConnectionState,
    result: ConnectionState,
): ConnectionEffect? = when {
    prev is ConnectionState.Idle && result is ConnectionState.Connecting -> ConnectionEffect.StartConnect
    prev is ConnectionState.Failed && result is ConnectionState.Connecting -> ConnectionEffect.StartConnect
    // 재시도: DidFail 로 Connecting 이 유지될 때만(attempt 증가). 늦게 온 콜백이 Connecting 을
    // 그대로 반환하는 경우와 구분하려고 action 을 명시적으로 검사한다.
    action is ConnectionAction.DidFailToConnect && result is ConnectionState.Connecting -> ConnectionEffect.Retry
    prev is ConnectionState.Connecting && result is ConnectionState.Connected -> ConnectionEffect.StartPolling
    result is ConnectionState.Disconnecting && prev !is ConnectionState.Disconnecting -> ConnectionEffect.Disconnect
    prev is ConnectionState.Connected && result is ConnectionState.Idle -> ConnectionEffect.StopPolling
    action is ConnectionAction.AppStopped && result is ConnectionState.Connected -> ConnectionEffect.StopPolling
    action is ConnectionAction.AppStarted && result is ConnectionState.Connected -> ConnectionEffect.StartPolling
    else -> null
}

/** 재시도 캡(D3): attempt 1,2 까지 재시도, 그 이상은 Failed. */
private const val MAX_ATTEMPTS = 2
