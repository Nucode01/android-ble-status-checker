package kr.co.nucode.ble_status_checker.domain

/**
 * 발견 기기 목록에 필터를 적용한다(D2). ViewModel/Composable 이 filteredDevices 파생에 사용.
 *
 * - nameContains: 이름(displayName) 또는 MAC(id) 부분일치(대소문자 무시). 빈 문자열이면 전체 통과.
 *   displayName 이 null 이어도 id(MAC) 로 매칭될 수 있다(design-scope "filter by name or UUID").
 * - serviceUuidContains: 광고 서비스 UUID 부분일치(대소문자 무시). 빈 문자열이면 전체 통과.
 *   UUID 를 안 실은 기기(serviceUuids 빈 목록)는 질의가 있으면 탈락한다.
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
    // 이름 또는 MAC(id) 부분일치(대소문자 무시). 이름이 null 이어도 id 로 통과 가능.
    val nameMatches = filter.nameContains.isEmpty() ||
        device.displayName?.contains(filter.nameContains, ignoreCase = true) == true ||
        device.id.contains(filter.nameContains, ignoreCase = true)
    // 광고 서비스 UUID 부분일치. 질의가 비면 통과, 있으면 UUID 안 실은 기기(빈 목록)는 탈락.
    val serviceUuidMatches = filter.serviceUuidContains.isEmpty() ||
        device.serviceUuids.any { it.contains(filter.serviceUuidContains, ignoreCase = true) }
    val rssiMatches = filter.minRssi == null || device.rssi >= filter.minRssi
    val connectableMatches = !filter.connectableOnly || device.isConnectable
    val activeMatches = filter.showInactiveDevices || !device.isStale(nowMillis)
    nameMatches && serviceUuidMatches && rssiMatches && connectableMatches && activeMatches
}
