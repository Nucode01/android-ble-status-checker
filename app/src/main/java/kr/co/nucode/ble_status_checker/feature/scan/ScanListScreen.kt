package kr.co.nucode.ble_status_checker.feature.scan

import android.bluetooth.le.ScanCallback
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.delay
import kr.co.nucode.ble_status_checker.R
import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.ui.theme.BleColors
import kr.co.nucode.ble_status_checker.ui.theme.MonoFontFamily
import kr.co.nucode.ble_status_checker.ui.theme.rssiColor

/**
 * 스캔(Devices) 화면. 순서는 배너 → 헤더 → 검색 → 리스트. 헤더 하단에 이름+MAC 검색 텍스트필드를
 * 둔다(Android 고유 — design-scope "filter by name or UUID"; iOS 는 필터 시트로만, 여기선 인라인).
 * RSSI/연결가능/비활성 표시 필터는 헤더의 아이콘 버튼(iOS 툴바 아이콘 대응)이 여는 시트에서 조정한다.
 * 화면 STOP/START 를 [Lifecycle] 로 관찰해 포그라운드 전용 스캔을 배선한다.
 *
 * staleness([DiscoveredDevice.isStale])는 경과 시간 함수라 상태 변화만으로는 갱신되지 않는다 —
 * iOS TimelineView(.periodic, by:1) 대응으로 1초 틱([produceState])을 돌려 filteredDevices/디밍을 재평가한다.
 *
 * @param viewModel 생성자 주입 VM(팩토리 배선은 app wave).
 * @param onDeviceClick 카드 탭 → nav(배선은 app wave). MAC(id) 전달.
 * @param onRequestPermissions unauthorized 배너의 권한 요청 훅. app wave 가 런타임 권한 런처를 주입.
 *   null 이면 배너가 앱 설정 화면으로 폴백한다.
 */
@Composable
fun ScanListScreen(
    viewModel: ScanViewModel,
    onDeviceClick: (mac: String) -> Unit,
    modifier: Modifier = Modifier,
    onRequestPermissions: (() -> Unit)? = null,
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // 포그라운드 전용: ON_START → 스캔 재개, ON_STOP → 중지.
    val lifecycleOwner = LocalLifecycleOwner.current
    // viewModel 도 key 로 — VM 교체(stale 인스턴스) 시 observer 재바인딩해 옛 VM 으로 action 전송 방지.
    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> viewModel.send(ScanAction.ViewAppeared)
                Lifecycle.Event.ON_STOP -> viewModel.send(ScanAction.ViewStopped)
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // iOS TimelineView(.periodic by:1) 대응 — 1초마다 now 갱신해 stale 필터/디밍을 재평가.
    // produceState 의 코루틴은 컴포지션 이탈 시 취소되어 누수 없음.
    val now by produceState(initialValue = System.currentTimeMillis()) {
        while (true) {
            value = System.currentTimeMillis()
            delay(1_000)
        }
    }
    // 상태(devices/filter) 변화와 now(1초 틱) 양쪽에 반응해 재계산.
    val filteredDevices = remember(state.devices, state.filter, now) {
        viewModel.filteredDevices(now)
    }

    var showFilterSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BleColors.BgBase)
            // 상단 고정 영역(배너/헤더): 상태바 inset 만큼만 아래로. statusBars insets 는 top 만 있어
            // 하단(LazyColumn 바닥)은 그대로 화면 끝(내비바 뒤)까지 유지된다(정석 edge-to-edge).
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        // iOS 순서: 배너 → 헤더 → 리스트. 어댑터 off/미승인 등에서만 노출.
        if (state.adapterState != BluetoothAdapterState.on) {
            Spacer(Modifier.size(12.dp))
            AdapterStatusBanner(
                state = state.adapterState,
                onRequestPermissions = onRequestPermissions,
            )
        }

        ScanHeader(
            userScanEnabled = state.userScanEnabled,
            onToggleScan = { viewModel.send(ScanAction.ScanToggled) },
            onFilterClick = { showFilterSheet = true },
        )

        // 헤더 하단 인라인 검색(이름 또는 MAC). 필터의 nameContains 를 그대로 편집(FilterChanged 액션).
        ScanSearchField(
            value = state.filter.nameContains,
            onValueChange = {
                viewModel.send(ScanAction.FilterChanged(state.filter.copy(nameContains = it)))
            },
        )

        state.scanFailureCode?.let { code ->
            Spacer(Modifier.size(8.dp))
            Text(
                text = scanFailureMessage(code),
                color = BleColors.StatusError,
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        Spacer(Modifier.size(12.dp))

        if (filteredDevices.isEmpty()) {
            // iOS emptyState: 실제 스캔 중이면 "Searching…", 아니면 "No devices found".
            EmptyState(
                isScanning = state.isScanning,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            )
        } else {
            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                // 스크롤 리스트: 하단 내비바 inset 을 콘텐츠 패딩으로(+ 기존 24.dp 여백 병합) — 리스트는
                // 내비바 뒤로 스크롤되되 마지막 아이템이 바 위로 올라온다(정석 edge-to-edge).
                contentPadding = PaddingValues(
                    bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
                ),
            ) {
                items(filteredDevices, key = { it.id }) { device ->
                    DeviceCard(
                        device = device,
                        isStale = device.isStale(now),
                        onClick = { onDeviceClick(device.id) },
                    )
                }
            }
        }
    }

    if (showFilterSheet) {
        ScanFilterSheet(
            filter = state.filter,
            onFilterChange = { viewModel.send(ScanAction.FilterChanged(it)) },
            onDismiss = { showFilterSheet = false },
        )
    }
}

@Composable
private fun ScanHeader(
    userScanEnabled: Boolean,
    onToggleScan: () -> Unit,
    onFilterClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = stringResource(R.string.scan_title),
            color = BleColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            fontSize = 24.sp,
        )
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            // iOS 툴바의 필터 아이콘 대응 — 헤더에 얹는다(TopAppBar 신설 대신).
            FilterIconButton(onClick = onFilterClick)
            // 별도 "scanning" 점 인디케이터 없음 — 캡슐 버튼이 상태를 겸한다(iOS 정합).
            ScanToggleButton(userScanEnabled = userScanEnabled, onClick = onToggleScan)
        }
    }
}

/**
 * 헤더 하단 검색 필드(design-scope "filter by name or UUID"). 이름 또는 MAC 부분일치를
 * [applyScanFilter] 가 처리하며, 여기선 filter.nameContains 문자열만 편집한다.
 * BgSurface 표면 + Border 테두리로 BgBase 배경 위에서 구분되게 한다(카드와 동일 표면 계열).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ScanSearchField(
    value: String,
    onValueChange: (String) -> Unit,
) {
    val searchCd = stringResource(R.string.scan_search_cd)
    OutlinedTextField(
        value = value,
        onValueChange = onValueChange,
        placeholder = {
            Text(stringResource(R.string.scan_search_placeholder), color = BleColors.TextMuted, fontSize = 14.sp)
        },
        leadingIcon = { SearchGlyph() },
        singleLine = true,
        shape = RoundedCornerShape(10.dp),
        colors = searchFieldColors(),
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 12.dp)
            .semantics { contentDescription = searchCd },
    )
}

/** 돋보기 글리프 — material-icons 의존 회피(Canvas 직접 그림). 원 + 손잡이 선. */
@Composable
private fun SearchGlyph() {
    Canvas(modifier = Modifier.size(16.dp)) {
        val stroke = size.minDimension / 9f
        val r = size.minDimension * 0.30f
        val center = Offset(size.width * 0.40f, size.height * 0.40f)
        drawCircle(
            color = BleColors.TextMuted,
            radius = r,
            center = center,
            style = Stroke(width = stroke),
        )
        drawLine(
            color = BleColors.TextMuted,
            start = Offset(center.x + r * 0.7f, center.y + r * 0.7f),
            end = Offset(size.width * 0.92f, size.height * 0.92f),
            strokeWidth = stroke,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun searchFieldColors() = TextFieldDefaults.colors(
    focusedContainerColor = BleColors.BgSurface,
    unfocusedContainerColor = BleColors.BgSurface,
    focusedIndicatorColor = BleColors.Primary,
    unfocusedIndicatorColor = BleColors.Border,
    focusedTextColor = BleColors.TextPrimary,
    unfocusedTextColor = BleColors.TextPrimary,
    cursorColor = BleColors.Primary,
    focusedLeadingIconColor = BleColors.TextMuted,
    unfocusedLeadingIconColor = BleColors.TextMuted,
)

/**
 * iOS scanToggleButton 정합 캡슐 버튼. 라벨/스타일은 사용자 의도(userScanEnabled)를 따른다 —
 * iOS 의 state.isScanning 은 "명시 의도" 플래그로, Android 에서는 userScanEnabled 가 그 대응이다
 * (isScanning 은 어댑터/포그라운드로 게이트된 실제 스캔 여부라 버튼 토글의 소스로는 부적합).
 *  - 켜짐: primary 배경 + bgBase 텍스트, "Stop" + stop(사각) 글리프, 테두리 없음.
 *  - 꺼짐: bgBase 배경 + primary 테두리/텍스트, "Scan" + play(삼각) 글리프.
 */
@Composable
private fun ScanToggleButton(
    userScanEnabled: Boolean,
    onClick: () -> Unit,
) {
    val fg = if (userScanEnabled) BleColors.BgBase else BleColors.Primary
    val bg = if (userScanEnabled) BleColors.Primary else BleColors.BgBase
    val toggleCd = stringResource(
        if (userScanEnabled) R.string.scan_toggle_scanning_cd else R.string.scan_toggle_stopped_cd,
    )
    Row(
        modifier = Modifier
            .heightIn(min = 40.dp) // 탭 타겟
            .clip(CircleShape) // 캡슐(RoundedCornerShape 50%)
            .background(bg, CircleShape)
            .then(
                if (userScanEnabled) Modifier
                else Modifier.border(1.dp, BleColors.Primary, CircleShape),
            )
            .clickable(onClick = onClick)
            .semantics { contentDescription = toggleCd }
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        ScanGlyph(isStop = userScanEnabled, color = fg)
        Text(
            text = stringResource(if (userScanEnabled) R.string.scan_action_stop else R.string.scan_action_scan),
            color = fg,
            fontWeight = FontWeight.SemiBold,
            fontSize = 13.sp,
        )
    }
}

/** play(오른쪽 삼각)/stop(사각) 글리프 — material-icons 의존 회피(Canvas 직접 그림). */
@Composable
private fun ScanGlyph(isStop: Boolean, color: Color) {
    Canvas(modifier = Modifier.size(9.dp)) {
        if (isStop) {
            drawRect(color = color)
        } else {
            val triangle = Path().apply {
                moveTo(0f, 0f)
                lineTo(size.width, size.height / 2f)
                lineTo(0f, size.height)
                close()
            }
            drawPath(triangle, color)
        }
    }
}

/** iOS "line.3.horizontal.decrease" 대응 — 폭이 줄어드는 3선 필터 글리프(Canvas 직접 그림). */
@Composable
private fun FilterIconButton(onClick: () -> Unit) {
    val filterCd = stringResource(R.string.scan_filter_cd)
    Box(
        modifier = Modifier
            .size(40.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .semantics { contentDescription = filterCd },
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.size(18.dp)) {
            val lineH = size.height / 8f
            val step = size.height / 3f
            listOf(1f, 0.66f, 0.33f).forEachIndexed { i, ratio ->
                val w = size.width * ratio
                drawRoundRect(
                    color = BleColors.Primary,
                    topLeft = Offset((size.width - w) / 2f, i * step + lineH),
                    size = Size(w, lineH),
                    cornerRadius = CornerRadius(lineH / 2f),
                )
            }
        }
    }
}

/**
 * 스캔 실패 코드 → 사용자 문구. 스로틀(SCAN_FAILED_SCANNING_TOO_FREQUENTLY, 30초 5회 제한)만
 * 대처법을 별도 안내하고 나머지는 코드 포함 일반 문구. 상수는 컴파일 타임 인라인이라 minSdk 24 에서도 안전.
 */
@Composable
private fun scanFailureMessage(code: Int): String = when (code) {
    ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY -> stringResource(R.string.scan_error_throttled)
    else -> stringResource(R.string.scan_error_generic, code)
}

@Composable
private fun EmptyState(isScanning: Boolean, modifier: Modifier = Modifier) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = stringResource(
                if (isScanning) R.string.scan_empty_searching else R.string.scan_empty_none,
            ),
            color = BleColors.TextMuted,
            fontSize = 14.sp,
        )
    }
}

/**
 * 단일 발견 기기 카드(iOS DeviceRow 정합). 이름/식별자 좌측, RSSI 우측.
 * [isStale] 이면 opacity 0.5 + 이름/RSSI 색을 textMuted 로 디밍한다 — 단, 카드는 여전히 탭 가능
 * (stale 판정은 오탐 가능성이 있고 기저 기기 참조는 유효, iOS DeviceRow 주석).
 */
@Composable
private fun DeviceCard(
    device: DiscoveredDevice,
    isStale: Boolean,
    onClick: () -> Unit,
) {
    val nameColor = if (isStale) BleColors.TextMuted else BleColors.TextPrimary
    val rssiTextColor = if (isStale) BleColors.TextMuted else rssiColor(device.rssi)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .alpha(if (isStale) 0.5f else 1f)
            .background(BleColors.BgSurface, RoundedCornerShape(12.dp))
            .border(1.dp, BleColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.displayName ?: stringResource(R.string.device_unnamed),
                color = nameColor,
                fontWeight = FontWeight.Medium,
                fontSize = 15.sp,
            )
            Text(
                text = device.id,
                color = BleColors.TextMuted,
                fontFamily = MonoFontFamily,
                fontSize = 12.sp,
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            text = "${device.rssi} dBm",
            color = rssiTextColor,
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
        )
    }
}
