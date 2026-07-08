package kr.co.nucode.ble_status_checker.domain

/**
 * 스캔 목록 필터. [nameContains] 빈 문자열=전체 통과, [minRssi] null=전체 통과.
 */
data class ScanFilter(
    val nameContains: String = "",
    val minRssi: Int? = null,
    val connectableOnly: Boolean = false,
)
