package kr.co.nucode.ble_status_checker.domain

/**
 * 스캔으로 발견한 기기. [id] 는 세션 한정 MAC, [displayName] 은 scanRecord.deviceName(nullable).
 *
 * [lastSeen] 는 마지막 광고 수신 시각(epoch millis). BLE 는 "더 이상 안 보임" 콜백이 없어
 * staleness 는 마지막 수신 후 경과 시간으로만 추정한다(iOS DiscoveredDevice 이식).
 *
 * [serviceUuids] 는 광고 패킷의 서비스 UUID(scanRecord.serviceUuids, 소문자 128-bit 문자열).
 * 연결/서비스 디스커버리 없이 스캔 시점에 얻는 값이라 광고에 안 실린 기기는 빈 목록이다.
 * 같은 기기의 ADV/SCAN_RSP 가 UUID 를 나눠 실을 수 있어 재관측 시 [upsertDevice] 가 union 병합한다.
 */
data class DiscoveredDevice(
    val id: String,
    val displayName: String?,
    val rssi: Int,
    val isConnectable: Boolean,
    val lastSeen: Long,
    val serviceUuids: List<String> = emptyList(),
) {
    /**
     * 마지막 수신 후 [STALE_THRESHOLD_MILLIS] 를 초과했으면 stale. 광고 간격 변동/패킷 유실로
     * 아직 존재하는 기기가 stale 로 보일 수 있어 hard fact 가 아닌 heuristic 이다 — "사라짐"이
     * 아니라 "불확실"로 다뤄야 한다(iOS isStale(asOf:) 이식).
     */
    fun isStale(nowMillis: Long): Boolean =
        nowMillis - lastSeen > STALE_THRESHOLD_MILLIS

    companion object {
        /** stale 판정 임계 시간(ms). iOS staleThreshold = 10s 그대로. */
        const val STALE_THRESHOLD_MILLIS: Long = 10_000
    }
}
