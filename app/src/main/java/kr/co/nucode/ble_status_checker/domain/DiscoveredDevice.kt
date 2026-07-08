package kr.co.nucode.ble_status_checker.domain

/**
 * 스캔으로 발견한 기기. [id] 는 세션 한정 MAC, [displayName] 은 scanRecord.deviceName(nullable).
 * lastSeen 은 소비 로직이 없어 제거(D8).
 */
data class DiscoveredDevice(
    val id: String,
    val displayName: String?,
    val rssi: Int,
    val isConnectable: Boolean,
)
