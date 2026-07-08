package kr.co.nucode.ble_status_checker.domain

/**
 * 발견 기기 목록에 필터를 적용한다(D2). ViewModel/Composable 이 filteredDevices 파생에 사용.
 *
 * - nameContains: 대소문자 무시 부분일치. 빈 문자열이면 전체 통과.
 *   displayName 이 null 이고 nameContains 가 비어있지 않으면 이름 필터에서 제외.
 * - minRssi: null 이면 통과, 아니면 rssi >= minRssi.
 * - connectableOnly: true 면 isConnectable == true 만 통과.
 * - showInactiveDevices: false(기본)면 [DiscoveredDevice.isStale] 기기를 숨긴다. true 면 통과(디밍은 UI 담당).
 *   staleness 는 [nowMillis] 기준 경과 시간 함수라 시간이 지나야 결과가 바뀐다 — 호출부가 주기적으로
 *   재평가해야 한다(iOS ScanFilter.matches(_:now:) 이식).
 */
fun applyScanFilter(
    devices: List<DiscoveredDevice>,
    filter: ScanFilter,
    nowMillis: Long,
): List<DiscoveredDevice> = devices.filter { device ->
    val nameMatches = filter.nameContains.isEmpty() ||
        device.displayName?.contains(filter.nameContains, ignoreCase = true) == true
    val rssiMatches = filter.minRssi == null || device.rssi >= filter.minRssi
    val connectableMatches = !filter.connectableOnly || device.isConnectable
    val activeMatches = filter.showInactiveDevices || !device.isStale(nowMillis)
    nameMatches && rssiMatches && connectableMatches && activeMatches
}
