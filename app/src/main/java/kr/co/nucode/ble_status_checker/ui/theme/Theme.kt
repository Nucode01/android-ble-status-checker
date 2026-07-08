package kr.co.nucode.ble_status_checker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

/**
 * 다크 강제(CLAUDE.md). 라이트/dynamicColor 미정의. design-scope 토큰을 Material3 스킴에 매핑.
 */
private val BleDarkColorScheme = darkColorScheme(
    primary = BleColors.Primary,
    onPrimary = BleColors.BgBase,
    background = BleColors.BgBase,
    onBackground = BleColors.TextPrimary,
    surface = BleColors.BgSurface,
    onSurface = BleColors.TextPrimary,
    surfaceVariant = BleColors.BgSurface,
    onSurfaceVariant = BleColors.TextSecondary,
    outline = BleColors.Border,
    error = BleColors.StatusError,
    onError = BleColors.BgBase,
)

@Composable
fun Ble_status_checkerTheme(
    content: @Composable () -> Unit,
) {
    MaterialTheme(
        colorScheme = BleDarkColorScheme,
        typography = Typography,
        content = content,
    )
}
