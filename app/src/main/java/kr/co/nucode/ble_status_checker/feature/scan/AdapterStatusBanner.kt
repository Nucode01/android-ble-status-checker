package kr.co.nucode.ble_status_checker.feature.scan

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.requiredBlePermissions
import kr.co.nucode.ble_status_checker.ui.theme.BleColors

/**
 * 어댑터 상태 배너(D6). off/권한/위치/미지원 상태를 색 + **텍스트 병행**으로 노출(design-scope 접근성:
 * 색만으로 정보 전달 금지). on 이면 배너를 숨긴다.
 *
 * @param onRequestPermissions 앱 wave 가 런타임 권한 런처를 주입할 훅. null 이면 앱 설정 화면으로 폴백.
 */
@Composable
fun AdapterStatusBanner(
    state: BluetoothAdapterState,
    modifier: Modifier = Modifier,
    onRequestPermissions: (() -> Unit)? = null,
) {
    if (state == BluetoothAdapterState.on) return

    val context = LocalContext.current
    val info = bannerInfo(state)

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(BleColors.BgSurface, RoundedCornerShape(12.dp))
            .border(1.dp, info.accent, RoundedCornerShape(12.dp))
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .background(info.accent, CircleShape),
            )
            Text(
                text = info.title,
                color = BleColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            text = info.detail,
            color = BleColors.TextSecondary,
            fontSize = 12.sp,
        )

        info.actionLabel?.let { label ->
            Button(
                onClick = { onBannerAction(context, state, onRequestPermissions) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BleColors.Primary,
                    contentColor = BleColors.BgBase,
                ),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(label, fontWeight = FontWeight.Medium)
            }
        }
    }
}

private fun onBannerAction(
    context: Context,
    state: BluetoothAdapterState,
    onRequestPermissions: (() -> Unit)?,
) {
    when (state) {
        BluetoothAdapterState.off ->
            launch(context, Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE))

        BluetoothAdapterState.unauthorized ->
            if (onRequestPermissions != null) onRequestPermissions()
            else launch(context, appSettingsIntent(context.packageName))

        BluetoothAdapterState.locationDisabled ->
            launch(context, Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS))

        else -> Unit
    }
}

private data class BannerInfo(
    val title: String,
    val detail: String,
    val accent: Color,
    val actionLabel: String?,
)

private fun bannerInfo(state: BluetoothAdapterState): BannerInfo = when (state) {
    BluetoothAdapterState.off -> BannerInfo(
        title = "Bluetooth 꺼짐",
        detail = "스캔하려면 Bluetooth 를 켜세요.",
        accent = BleColors.StatusWarn,
        actionLabel = "Bluetooth 켜기",
    )

    BluetoothAdapterState.unauthorized -> BannerInfo(
        title = "권한 필요",
        detail = "BLE 스캔에 필요한 권한(${requiredBlePermissions(Build.VERSION.SDK_INT).size}개)이 없습니다.",
        accent = BleColors.StatusError,
        actionLabel = "권한 허용",
    )

    BluetoothAdapterState.locationDisabled -> BannerInfo(
        title = "위치 서비스 필요",
        detail = "Android 11 이하에서는 BLE 스캔에 위치 서비스가 켜져 있어야 합니다.",
        accent = BleColors.StatusWarn,
        actionLabel = "위치 설정 열기",
    )

    BluetoothAdapterState.unsupported -> BannerInfo(
        title = "BLE 미지원",
        detail = "이 기기는 Bluetooth Low Energy 를 지원하지 않습니다.",
        accent = BleColors.StatusError,
        actionLabel = null,
    )

    BluetoothAdapterState.on -> BannerInfo("", "", BleColors.StatusOk, null)
}

private fun appSettingsIntent(packageName: String): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    )

private fun launch(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
}
