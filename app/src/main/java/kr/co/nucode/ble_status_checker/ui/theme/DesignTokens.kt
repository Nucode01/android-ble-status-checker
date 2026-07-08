package kr.co.nucode.ble_status_checker.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * 디자인 SSOT(docs/design-scope.md "색상 토큰"). 다크 딥 블루그레이 팔레트.
 */
object BleColors {
    val BgBase = Color(0xFF12161A)
    val BgSurface = Color(0xFF161B21)
    val Border = Color(0xFF2A313A)
    val Primary = Color(0xFF818CF8)
    val StatusOk = Color(0xFF3ECF8E)
    val StatusWarn = Color(0xFFFFB84D)
    val StatusError = Color(0xFFFF5F56)
    val TextPrimary = Color(0xFFE6E9ED)
    val TextSecondary = Color(0xFF8A94A3)
    val TextMuted = Color(0xFF5A6472)
}

/**
 * RSSI(dBm) -> 신호 등급 색(docs/design-scope.md "RSSI 임계값").
 *  - 강함  -30 ~ -60 : StatusOk
 *  - 중간  -61 ~ -80 : StatusWarn
 *  - 약함  -81 이하   : StatusError
 */
fun rssiColor(rssi: Int): Color = when {
    rssi >= -60 -> BleColors.StatusOk
    rssi >= -80 -> BleColors.StatusWarn
    else -> BleColors.StatusError
}
