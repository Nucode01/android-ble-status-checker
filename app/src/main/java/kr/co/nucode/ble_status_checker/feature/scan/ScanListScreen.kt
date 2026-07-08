package kr.co.nucode.ble_status_checker.feature.scan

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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.DisposableEffect
import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.ui.theme.BleColors
import kr.co.nucode.ble_status_checker.ui.theme.MonoFontFamily
import kr.co.nucode.ble_status_checker.ui.theme.rssiColor

/**
 * 스캔(Devices) 화면(design-scope §4.1). 헤더 + 스캐닝 인디케이터 + 검색/필터 + 어댑터 배너 +
 * 기기 카드 리스트. 화면 STOP/START 를 [Lifecycle] 로 관찰해 포그라운드 전용 스캔을 배선한다(D4).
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
    val filteredDevices by viewModel.filteredDevices.collectAsStateWithLifecycle()

    // 포그라운드 전용: ON_START → 스캔 재개, ON_STOP → 중지(D4).
    val lifecycleOwner = LocalLifecycleOwner.current
    // viewModel 도 key 로 — VM 교체(stale 인스턴스) 시 observer 재바인딩해 옛 VM 으로 action 전송 방지(C1).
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

    var showFilterSheet by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(BleColors.BgBase)
            // 상단 고정 영역(헤더/검색/필터/배너): 상태바 inset 만큼만 아래로. statusBars insets 는
            // top 만 있어 하단(LazyColumn 바닥)은 그대로 화면 끝(내비바 뒤)까지 유지된다(정석 edge-to-edge).
            .statusBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        ScanHeader(
            isScanning = state.isScanning,
            userScanEnabled = state.userScanEnabled,
            onToggleScan = { viewModel.send(ScanAction.ScanToggled) },
        )

        Spacer(Modifier.size(12.dp))

        SearchRow(
            query = state.filter.nameContains,
            onQueryChange = { viewModel.send(ScanAction.FilterChanged(state.filter.copy(nameContains = it))) },
            onFilterClick = { showFilterSheet = true },
        )

        if (state.adapterState != BluetoothAdapterState.on) {
            Spacer(Modifier.size(12.dp))
            AdapterStatusBanner(
                state = state.adapterState,
                onRequestPermissions = onRequestPermissions,
            )
        }

        state.error?.let { message ->
            Spacer(Modifier.size(8.dp))
            Text(
                text = message,
                color = BleColors.StatusError,
                fontSize = 12.sp,
                modifier = Modifier.padding(vertical = 4.dp),
            )
        }

        Spacer(Modifier.size(12.dp))

        LazyColumn(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            // 스크롤 리스트: 하단 내비바 inset 을 콘텐츠 패딩으로(+ 기존 24.dp 여백 병합) — 리스트는
            // 내비바 뒤로 스크롤되되 마지막 아이템이 바 위로 올라온다. 리스트에 navigationBarsPadding 을
            // 주면 내비바 위에서 잘려 콘텐츠가 바 뒤로 못 흐르므로 금지(정석 edge-to-edge).
            contentPadding = PaddingValues(
                bottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 24.dp,
            ),
        ) {
            items(filteredDevices, key = { it.id }) { device ->
                DeviceCard(device = device, onClick = { onDeviceClick(device.id) })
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
    isScanning: Boolean,
    userScanEnabled: Boolean,
    onToggleScan: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 16.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = "Devices",
            color = BleColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            fontSize = 24.sp,
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            // 인디케이터는 실제 스캔 여부(isScanning) 기준 — 의도(userScanEnabled)와 구분.
            if (isScanning) {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .background(BleColors.Primary, CircleShape),
                )
                Text(
                    text = "scanning",
                    color = BleColors.TextSecondary,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(start = 6.dp, end = 12.dp),
                )
            }
            // 버튼 라벨은 의도(userScanEnabled) 기준 — 어댑터 off 여도 켠 상태면 "Stop".
            ScanToggleButton(userScanEnabled = userScanEnabled, onClick = onToggleScan)
        }
    }
}

/**
 * Start/Stop 토글 버튼(design-scope §5 Primary = primary 배경 + 어두운 텍스트, 화면당 하나).
 * 라벨은 사용자 의도(userScanEnabled)를 따른다: 켜짐 "Stop" / 꺼짐 "Start".
 * 색(primary 배경)만이 아니라 텍스트 라벨로도 상태를 병행 전달한다(접근성 §7).
 */
@Composable
private fun ScanToggleButton(
    userScanEnabled: Boolean,
    onClick: () -> Unit,
) {
    Box(
        modifier = Modifier
            .heightIn(min = 44.dp) // 탭 타겟 최소 44px(design-scope 레이아웃)
            .background(BleColors.Primary, RoundedCornerShape(8.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = if (userScanEnabled) "Stop" else "Start",
            color = BleColors.BgBase, // primary 위 어두운 텍스트(§5)
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SearchRow(
    query: String,
    onQueryChange: (String) -> Unit,
    onFilterClick: () -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("filter by name or UUID", color = BleColors.TextMuted) },
            singleLine = true,
            modifier = Modifier.weight(1f),
            colors = TextFieldDefaults.colors(
                focusedContainerColor = BleColors.BgSurface,
                unfocusedContainerColor = BleColors.BgSurface,
                focusedIndicatorColor = BleColors.Primary,
                unfocusedIndicatorColor = BleColors.Border,
                focusedTextColor = BleColors.TextPrimary,
                unfocusedTextColor = BleColors.TextPrimary,
                cursorColor = BleColors.Primary,
            ),
        )
        Spacer(Modifier.width(8.dp))
        TextButton(onClick = onFilterClick) {
            Text("필터", color = BleColors.Primary, fontWeight = FontWeight.Medium)
        }
    }
}

@Composable
private fun DeviceCard(
    device: DiscoveredDevice,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .background(BleColors.BgSurface, RoundedCornerShape(12.dp))
            .border(1.dp, BleColors.Border, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        DeviceIcon()
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = device.displayName ?: "(unnamed)",
                color = BleColors.TextPrimary,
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
            color = rssiColor(device.rssi),
            fontFamily = MonoFontFamily,
            fontWeight = FontWeight.Medium,
            fontSize = 14.sp,
        )
    }
}

/** 벡터 아이콘 의존(material-icons) 회피 — 단순 색 인디케이터로 대체. */
@Composable
private fun DeviceIcon(color: Color = BleColors.Primary) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .background(BleColors.BgBase, RoundedCornerShape(10.dp))
            .border(1.dp, BleColors.Border, RoundedCornerShape(10.dp)),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(12.dp)
                .background(color, CircleShape),
        )
    }
}
