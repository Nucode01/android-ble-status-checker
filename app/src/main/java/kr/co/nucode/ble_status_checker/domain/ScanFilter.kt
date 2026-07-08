package kr.co.nucode.ble_status_checker.domain

/**
 * 스캔 목록 필터. [nameContains] 이름 또는 MAC(id) 부분일치, 빈 문자열=전체 통과. [minRssi] null=전체 통과.
 *
 * [showInactiveDevices] false(기본): [DiscoveredDevice.isStale] 인 기기를 목록에서 숨긴다.
 * true: 숨기지 않고 목록에 남겨 UI 가 디밍 처리한다. 원본 [ScanState.devices] 에서 제거하는 게
 * 아니라 파생 필터에서만 가리는 것(iOS ScanFilter.showInactiveDevices 이식).
 */
data class ScanFilter(
    val nameContains: String = "",
    val minRssi: Int? = null,
    val connectableOnly: Boolean = false,
    val showInactiveDevices: Boolean = false,
)
