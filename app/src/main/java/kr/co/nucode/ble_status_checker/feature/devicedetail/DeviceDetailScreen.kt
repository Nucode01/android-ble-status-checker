package kr.co.nucode.ble_status_checker.feature.devicedetail

import android.os.Build
import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kr.co.nucode.ble_status_checker.R
import kr.co.nucode.ble_status_checker.domain.BlePhy
import kr.co.nucode.ble_status_checker.domain.ConnectFailure
import kr.co.nucode.ble_status_checker.domain.ConnectionState
import kr.co.nucode.ble_status_checker.ui.theme.BleColors
import kr.co.nucode.ble_status_checker.ui.theme.MonoFontFamily
import kr.co.nucode.ble_status_checker.ui.theme.rssiColor

/**
 * 기기 상세 화면. 연결 상태 점 + 큰 RSSI 숫자 + 신호 바 + MAC + 협상 PHY 라벨 + PHY 선택 +
 * Connect/Disconnect 버튼 + 에러 배너. 상태는 색 + 텍스트 병행(접근성).
 *
 * 화면 STOP/START 를 [Lifecycle] 로 관찰해 연결은 유지한 채 폴링만 일시정지/재개한다.
 *
 * @param viewModel 생성자 주입 VM(팩토리 배선은 MainActivity).
 * @param deviceName 스캔 캐시의 이름. null 이면 "(unnamed)".
 * @param mac 식별자(MAC).
 * @param onBack 뒤로가기(nav 배선은 MainActivity).
 */
@Composable
fun DeviceDetailScreen(
    viewModel: DeviceDetailViewModel,
    deviceName: String?,
    mac: String,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val state = uiState.connection

    // PHY 선택은 API 26+ 에서만 가능. Idle/Failed(미연결)일 때만 활성 — 연결 시 지정만(스코프).
    val phySupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
    val phySelectable = phySupported &&
        (state is ConnectionState.Idle || state is ConnectionState.Failed)

    // 포그라운드 전용 폴링: ON_STOP → 폴링 일시정지(연결 유지), ON_START → 재개.
    val lifecycleOwner = LocalLifecycleOwner.current
    // viewModel 도 key 로 — VM 교체(stale 인스턴스) 시 observer 재바인딩해 옛 VM 으로 action 전송 방지.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> viewModel.send(ConnectionAction.AppStopped)
                Lifecycle.Event.ON_START -> viewModel.send(ConnectionAction.AppStarted)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BleColors.BgBase)
            // 상단 고정 영역(헤더 등): 상태바 inset 만큼만 아래로. statusBars insets 는 top 만 있어
            // 하단은 화면 끝까지 유지 — 하단 고정 영역은 아래 Column 에서 navigationBarsPadding 로 별도 처리.
            .statusBarsPadding()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DetailHeader(
            deviceName = deviceName,
            state = state,
            onBack = onBack,
        )

        // 본문(측정값): 헤더와 하단 버튼 사이 남은 공간을 채우고 그 안에서 중앙 정렬.
        // weight(1f) 가 공간을 차지하므로 최상위 Column 에 verticalArrangement=Center 를 주면
        // 무효가 된다 — 중앙 정렬은 이 컨테이너 내부에서 한다.
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            // 본문: RSSI → 신호 바 → 식별자, 16dp 간격.
            RssiReadout(state = state)

            Spacer(Modifier.height(16.dp))

            SignalBar(state = state)

            Spacer(Modifier.height(16.dp))

            Text(
                text = mac,
                color = BleColors.TextMuted,
                fontFamily = MonoFontFamily,
                fontSize = 13.sp,
            )

            ActivePhyReadout(state = state, activePhy = uiState.activePhy)
        }

        // 하단 고정 영역(에러 배너 + PHY 선택 + Connect/Disconnect 버튼): 내비바 inset 만큼 위로 —
        // 버튼이 시스템 내비게이션 바에 가리지 않게(정석 edge-to-edge). 배경은 Column 이 화면 끝까지 유지.
        Column(modifier = Modifier.navigationBarsPadding()) {
            (state as? ConnectionState.Failed)?.let { failed ->
                ErrorBanner(message = connectFailureMessage(failed.reason))
                Spacer(Modifier.height(12.dp))
            }

            PhySelector(
                selected = uiState.preferredPhy,
                enabled = phySelectable,
                supported = phySupported,
                onSelect = { viewModel.send(ConnectionAction.PhySelected(it)) },
            )

            Spacer(Modifier.height(12.dp))

            ConnectButton(
                state = state,
                onSend = viewModel::send,
            )

            Spacer(Modifier.height(24.dp))
        }
    }
}

// region 협상 PHY 표시 + PHY 선택

/** 연결됨일 때만 협상된 PHY 표시(mono, MAC 아래). activePhy null 이면 "—". */
@Composable
private fun ActivePhyReadout(state: ConnectionState, activePhy: BlePhy?) {
    if (state !is ConnectionState.Connected) return
    Spacer(Modifier.height(6.dp))
    Text(
        text = stringResource(R.string.detail_active_phy, activePhy?.displayLabel ?: "—"),
        color = BleColors.TextSecondary,
        fontFamily = MonoFontFamily,
        fontSize = 13.sp,
    )
}

/**
 * 연결 PHY 선택 세그먼트(1M/2M/Coded). [enabled] 일 때만(Idle/Failed + API 26+) 선택 가능,
 * 연결 중/연결됨엔 비활성(연결 시 지정만). [supported] 가 false(API 26 미만)면 힌트 표시.
 * 활성 선택은 primary 테두리 + 텍스트 마커(● )로 색+텍스트 병행(접근성).
 */
@Composable
private fun PhySelector(
    selected: BlePhy,
    enabled: Boolean,
    supported: Boolean,
    onSelect: (BlePhy) -> Unit,
) {
    Column {
        Text(
            text = stringResource(R.string.detail_connection_phy),
            color = BleColors.TextSecondary,
            fontSize = 13.sp,
        )
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BlePhy.entries.forEach { phy ->
                PhyChip(
                    label = phy.displayLabel,
                    active = phy == selected,
                    enabled = enabled,
                    onClick = { onSelect(phy) },
                    modifier = Modifier.weight(1f),
                )
            }
        }
        if (!supported) {
            Spacer(Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.detail_phy_unsupported),
                color = BleColors.TextMuted,
                fontSize = 12.sp,
            )
        }
    }
}

@Composable
private fun PhyChip(
    label: String,
    active: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val borderColor = if (enabled && active) BleColors.Primary else BleColors.Border
    val textColor = when {
        active && enabled -> BleColors.TextPrimary
        active -> BleColors.TextSecondary // 비활성이어도 선택값은 구분(색+텍스트, 접근성)
        enabled -> BleColors.TextSecondary
        else -> BleColors.TextMuted
    }
    val bg = if (active) BleColors.BgSurface else BleColors.BgBase
    Box(
        modifier = modifier
            .heightIn(min = 40.dp)
            .background(bg, RoundedCornerShape(10.dp))
            .border(1.dp, borderColor, RoundedCornerShape(10.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        // 색만으로 정보 전달 금지 — 활성 선택에 텍스트 마커 병행.
        Text(
            text = if (active) "● $label" else label,
            color = textColor,
            fontWeight = if (active) FontWeight.Medium else FontWeight.Normal,
            fontSize = 14.sp,
        )
    }
}

// endregion

// region 헤더 + 상태 점

@Composable
private fun DetailHeader(
    deviceName: String?,
    state: ConnectionState,
    onBack: () -> Unit,
) {
    val status = state.statusDescriptor()
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "←",
            color = BleColors.TextPrimary,
            fontSize = 22.sp,
            modifier = Modifier
                .size(44.dp)
                .clickable(onClick = onBack)
                .padding(vertical = 8.dp),
        )
        Spacer(Modifier.width(4.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = deviceName ?: stringResource(R.string.device_unnamed),
                color = BleColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 20.sp,
            )
            // 상태 표시: 8dp 점 + 라벨을 기기명 아래 한 줄로.
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(status.color, CircleShape),
                )
                Text(
                    text = stringResource(status.labelRes),
                    color = BleColors.TextSecondary,
                    fontWeight = FontWeight.Medium,
                    fontSize = 14.sp,
                    modifier = Modifier.padding(start = 8.dp),
                )
            }
        }
    }
}

private data class StatusDescriptor(val color: Color, @StringRes val labelRes: Int)

/**
 * 상태 점 색 + 라벨(색만으로 정보 전달 금지):
 * Connected=Ok, Connecting/Disconnecting=Warn, Failed=Error, Idle=Muted.
 */
private fun ConnectionState.statusDescriptor(): StatusDescriptor = when (this) {
    is ConnectionState.Connected -> StatusDescriptor(BleColors.StatusOk, R.string.state_connected)
    is ConnectionState.Connecting -> StatusDescriptor(BleColors.StatusWarn, R.string.state_connecting)
    ConnectionState.Disconnecting -> StatusDescriptor(BleColors.StatusWarn, R.string.state_disconnecting)
    is ConnectionState.Failed -> StatusDescriptor(BleColors.StatusError, R.string.state_failed)
    ConnectionState.Idle -> StatusDescriptor(BleColors.TextMuted, R.string.state_idle)
}

// endregion

// region 큰 RSSI 숫자

@Composable
private fun RssiReadout(state: ConnectionState) {
    val rssi = (state as? ConnectionState.Connected)?.rssi
    Row(verticalAlignment = Alignment.Bottom) {
        Text(
            text = rssi?.toString() ?: "—",
            color = rssi?.let { rssiColor(it) } ?: BleColors.TextMuted,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 48.sp,
        )
        if (rssi != null) {
            Text(
                text = " dBm",
                color = BleColors.TextSecondary,
                fontFamily = MonoFontFamily,
                fontSize = 18.sp,
                modifier = Modifier.padding(bottom = 8.dp, start = 4.dp),
            )
        }
    }
}

// endregion

// region 신호 강도 바(5단계)

@Composable
private fun SignalBar(state: ConnectionState) {
    val rssi = (state as? ConnectionState.Connected)?.rssi
    val filled = rssi?.let { rssiBars(it) } ?: 0
    val activeColor = rssi?.let { rssiColor(it) } ?: BleColors.Border
    Row(
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        for (i in 1..SIGNAL_BAR_COUNT) {
            Box(
                modifier = Modifier
                    .width(10.dp)
                    .height((10 + i * 6).dp)
                    .background(
                        color = if (i <= filled) activeColor else BleColors.Border,
                        shape = RoundedCornerShape(2.dp),
                    ),
            )
        }
    }
}

// endregion

// region 에러 배너 + Connect 버튼

/**
 * 실패 원인(순수 값) → 표시 문구. 순수 계층은 원인만 들고 문구는 여기서 만든다.
 * GATT status 는 숫자를 그대로 보여준다 — 133 은 검색해서 찾아보게 되는 값이라 감추지 않는다.
 */
@Composable
private fun connectFailureMessage(reason: ConnectFailure): String = when (reason) {
    ConnectFailure.NotStarted -> stringResource(R.string.connect_error_not_started)
    ConnectFailure.Timeout -> stringResource(R.string.connect_error_timeout)
    is ConnectFailure.GattError -> stringResource(R.string.connect_error_gatt, reason.status)
}

@Composable
private fun ErrorBanner(message: String) {
    Text(
        text = message,
        color = BleColors.StatusError,
        fontSize = 13.sp,
        modifier = Modifier
            .fillMaxWidth()
            .background(BleColors.BgSurface, RoundedCornerShape(10.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
    )
}

/** 화면당 primary 버튼 하나: 상태에 따라 라벨/동작/활성 전환. */
@Composable
private fun ConnectButton(
    state: ConnectionState,
    onSend: (ConnectionAction) -> Unit,
) {
    val spec = when (state) {
        ConnectionState.Idle -> ButtonSpec(R.string.btn_connect, enabled = true) { onSend(ConnectionAction.ConnectTapped) }
        is ConnectionState.Failed -> ButtonSpec(R.string.btn_connect, enabled = true) { onSend(ConnectionAction.RetryTapped) }
        is ConnectionState.Connecting -> ButtonSpec(R.string.btn_connecting, enabled = false) {}
        is ConnectionState.Connected -> ButtonSpec(R.string.btn_disconnect, enabled = true) { onSend(ConnectionAction.DisconnectTapped) }
        ConnectionState.Disconnecting -> ButtonSpec(R.string.btn_disconnecting, enabled = false) {}
    }
    val bg = if (spec.enabled) BleColors.Primary else BleColors.Border
    val fg = if (spec.enabled) BleColors.BgBase else BleColors.TextMuted // primary=어두운 텍스트
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .background(bg, RoundedCornerShape(10.dp))
            .clickable(enabled = spec.enabled, onClick = spec.onClick)
            .padding(vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text = stringResource(spec.labelRes), color = fg, fontWeight = FontWeight.Medium, fontSize = 15.sp)
    }
}

private data class ButtonSpec(@StringRes val labelRes: Int, val enabled: Boolean, val onClick: () -> Unit)

// endregion

/**
 * RSSI → 신호 바 채움 단계(1..5). 표시 임계값(-60/-80)을 5단계로 세분:
 *  -50↑=5, -60↑=4, -70↑=3, -80↑=2, 그 이하=1. (실기기에서 튜닝할 값.)
 */
private fun rssiBars(rssi: Int): Int = when {
    rssi >= -50 -> 5
    rssi >= -60 -> 4
    rssi >= -70 -> 3
    rssi >= -80 -> 2
    else -> 1
}

private const val SIGNAL_BAR_COUNT = 5
