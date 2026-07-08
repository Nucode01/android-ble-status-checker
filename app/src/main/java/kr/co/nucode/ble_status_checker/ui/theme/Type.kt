package kr.co.nucode.ble_status_checker.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** RSSI dBm / 식별자(MAC/UUID) 등 정렬이 중요한 값에 쓰는 mono 폰트(design-scope §타이포). */
val MonoFontFamily: FontFamily = FontFamily.Monospace

/** UI 제목·버튼·라벨용 sans 기본 타이포. 굵기 400/500 두 단계. */
val Typography = Typography(
    bodyLarge = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.Normal,
        fontSize = 16.sp,
        lineHeight = 24.sp,
        letterSpacing = 0.5.sp,
    ),
)
