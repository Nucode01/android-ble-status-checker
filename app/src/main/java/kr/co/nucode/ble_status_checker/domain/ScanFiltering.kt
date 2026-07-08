package kr.co.nucode.ble_status_checker.domain

/**
 * 발견 기기 목록에 필터를 적용한다(D2). ViewModel 이 filteredDevices 파생에 사용.
 *
 * - nameContains: 대소문자 무시 부분일치. 빈 문자열이면 전체 통과.
 *   displayName 이 null 이고 nameContains 가 비어있지 않으면 이름 필터에서 제외.
 * - minRssi: null 이면 통과, 아니면 rssi >= minRssi.
 * - connectableOnly: true 면 isConnectable == true 만 통과.
 */
fun applyScanFilter(
    devices: List<DiscoveredDevice>,
    filter: ScanFilter,
): List<DiscoveredDevice> = devices.filter { device ->
    val nameMatches = filter.nameContains.isEmpty() ||
        device.displayName?.contains(filter.nameContains, ignoreCase = true) == true
    val rssiMatches = filter.minRssi == null || device.rssi >= filter.minRssi
    val connectableMatches = !filter.connectableOnly || device.isConnectable
    nameMatches && rssiMatches && connectableMatches
}
