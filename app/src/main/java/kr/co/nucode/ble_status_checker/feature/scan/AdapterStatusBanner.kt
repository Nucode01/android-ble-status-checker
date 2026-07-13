package kr.co.nucode.ble_status_checker.feature.scan

import android.bluetooth.BluetoothAdapter
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.StringRes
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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kr.co.nucode.ble_status_checker.R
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
                text = stringResource(info.titleRes),
                color = BleColors.TextPrimary,
                fontWeight = FontWeight.Medium,
                fontSize = 14.sp,
                modifier = Modifier.padding(start = 8.dp),
            )
        }
        Text(
            text = info.detailArg?.let { stringResource(info.detailRes, it) }
                ?: stringResource(info.detailRes),
            color = BleColors.TextSecondary,
            fontSize = 12.sp,
        )

        info.actionLabelRes?.let { labelRes ->
            Button(
                onClick = { onBannerAction(context, state, onRequestPermissions) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = BleColors.Primary,
                    contentColor = BleColors.BgBase,
                ),
                shape = RoundedCornerShape(8.dp),
            ) {
                Text(stringResource(labelRes), fontWeight = FontWeight.Medium)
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
    @StringRes val titleRes: Int,
    @StringRes val detailRes: Int,
    /** detailRes 가 포맷 인자(%1$d)를 가질 때 그 값. 없으면 null. */
    val detailArg: Int?,
    val accent: Color,
    @StringRes val actionLabelRes: Int?,
)

private fun bannerInfo(state: BluetoothAdapterState): BannerInfo = when (state) {
    BluetoothAdapterState.off -> BannerInfo(
        titleRes = R.string.banner_bt_off_title,
        detailRes = R.string.banner_bt_off_detail,
        detailArg = null,
        accent = BleColors.StatusWarn,
        actionLabelRes = R.string.banner_bt_off_action,
    )

    BluetoothAdapterState.unauthorized -> BannerInfo(
        titleRes = R.string.banner_unauth_title,
        detailRes = R.string.banner_unauth_detail,
        detailArg = requiredBlePermissions(Build.VERSION.SDK_INT).size,
        accent = BleColors.StatusError,
        actionLabelRes = R.string.banner_unauth_action,
    )

    BluetoothAdapterState.locationDisabled -> BannerInfo(
        titleRes = R.string.banner_location_title,
        detailRes = R.string.banner_location_detail,
        detailArg = null,
        accent = BleColors.StatusWarn,
        actionLabelRes = R.string.banner_location_action,
    )

    BluetoothAdapterState.unsupported -> BannerInfo(
        titleRes = R.string.banner_unsupported_title,
        detailRes = R.string.banner_unsupported_detail,
        detailArg = null,
        accent = BleColors.StatusError,
        actionLabelRes = null,
    )

    // on: 상단 early return 으로 도달 불가. 배너 미표시라 문자열은 쓰이지 않음.
    BluetoothAdapterState.on -> BannerInfo(
        titleRes = R.string.banner_unsupported_title,
        detailRes = R.string.banner_unsupported_detail,
        detailArg = null,
        accent = BleColors.StatusOk,
        actionLabelRes = null,
    )
}

private fun appSettingsIntent(packageName: String): Intent =
    Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", packageName, null),
    )

private fun launch(context: Context, intent: Intent) {
    runCatching { context.startActivity(intent) }
}
