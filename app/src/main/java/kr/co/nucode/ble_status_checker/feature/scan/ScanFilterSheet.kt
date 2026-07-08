package kr.co.nucode.ble_status_checker.feature.scan

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.ScanFilter
import kr.co.nucode.ble_status_checker.ui.theme.BleColors
import kr.co.nucode.ble_status_checker.ui.theme.MonoFontFamily

/** minRssi 슬라이더 하한. 이 값이면 "제한 없음"(null) 으로 취급. */
private const val MIN_RSSI_FLOOR = -100

/**
 * 스캔 필터 시트(D2 필터 컨트롤). minRssi / connectableOnly / showInactiveDevices 를 편집해
 * [onFilterChange] 로 통지한다. 이름/MAC 검색은 헤더 하단 인라인 텍스트필드로 이관.
 * design-scope 컨트롤 스타일(테두리, 활성 primary).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanFilterSheet(
    filter: ScanFilter,
    onFilterChange: (ScanFilter) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = BleColors.BgSurface,
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text(
                text = "필터",
                color = BleColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 18.sp,
            )

            // 이름/MAC 검색은 헤더 하단 인라인 텍스트필드로 이관(중복 방지). 시트엔 RSSI/연결가능/비활성만.

            // 최소 RSSI
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("최소 RSSI", color = BleColors.TextSecondary, fontSize = 14.sp)
                    Text(
                        text = filter.minRssi?.let { "$it dBm" } ?: "제한 없음",
                        color = BleColors.TextPrimary,
                        fontFamily = MonoFontFamily,
                        fontSize = 14.sp,
                    )
                }
                Slider(
                    value = (filter.minRssi ?: MIN_RSSI_FLOOR).toFloat(),
                    onValueChange = { value ->
                        val v = value.toInt()
                        onFilterChange(
                            filter.copy(minRssi = if (v <= MIN_RSSI_FLOOR) null else v),
                        )
                    },
                    valueRange = MIN_RSSI_FLOOR.toFloat()..-30f,
                    colors = SliderDefaults.colors(
                        thumbColor = BleColors.Primary,
                        activeTrackColor = BleColors.Primary,
                        inactiveTrackColor = BleColors.Border,
                    ),
                )
            }

            // connectable only
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("연결 가능만", color = BleColors.TextSecondary, fontSize = 14.sp)
                Switch(
                    checked = filter.connectableOnly,
                    onCheckedChange = { onFilterChange(filter.copy(connectableOnly = it)) },
                    colors = switchColors(),
                )
            }

            // 비활성(stale) 기기 표시(iOS ScanFilter.showInactiveDevices 정합).
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("비활성 기기 표시", color = BleColors.TextSecondary, fontSize = 14.sp)
                    Switch(
                        checked = filter.showInactiveDevices,
                        onCheckedChange = { onFilterChange(filter.copy(showInactiveDevices = it)) },
                        colors = switchColors(),
                    )
                }
                Text(
                    text = "끔(기본): 최근 " +
                        "${DiscoveredDevice.STALE_THRESHOLD_MILLIS / 1000}초간 안 보인 기기를 숨김. " +
                        "켬: 목록에 남기고 디밍. BLE 는 '사라짐' 신호가 없어 best-effort 추정임.",
                    color = BleColors.TextMuted,
                    fontSize = 12.sp,
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = BleColors.BgBase,
    checkedTrackColor = BleColors.Primary,
    uncheckedThumbColor = BleColors.TextMuted,
    uncheckedTrackColor = BleColors.BgSurface,
    uncheckedBorderColor = BleColors.Border,
)
