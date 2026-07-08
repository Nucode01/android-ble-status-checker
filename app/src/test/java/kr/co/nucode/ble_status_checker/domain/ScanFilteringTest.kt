package kr.co.nucode.ble_status_checker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanFilteringTest {

    // 고정 기준 시각. 모든 기본 기기는 now 에 방금 관측되어 stale 아님.
    private val now = 1_000_000L

    private val devices = listOf(
        DiscoveredDevice(id = "AA", displayName = "Sensor A", rssi = -40, isConnectable = true, lastSeen = now),
        DiscoveredDevice(id = "BB", displayName = "beacon b", rssi = -70, isConnectable = false, lastSeen = now),
        DiscoveredDevice(id = "CC", displayName = null, rssi = -85, isConnectable = true, lastSeen = now),
    )

    @Test
    fun empty_filter_passes_all() {
        assertEquals(devices, applyScanFilter(devices, ScanFilter(), now))
    }

    @Test
    fun nameContains_is_case_insensitive() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = "SENSOR"), now)
        assertEquals(listOf("AA"), result.map { it.id })
    }

    @Test
    fun nameContains_excludes_null_displayName() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = "b"), now)
        assertEquals(listOf("BB"), result.map { it.id })
    }

    @Test
    fun empty_nameContains_passes_null_displayName() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = ""), now)
        assertEquals(listOf("AA", "BB", "CC"), result.map { it.id })
    }

    @Test
    fun minRssi_boundary_is_inclusive() {
        val result = applyScanFilter(devices, ScanFilter(minRssi = -70), now)
        assertEquals(listOf("AA", "BB"), result.map { it.id })
    }

    @Test
    fun minRssi_null_passes_all() {
        val result = applyScanFilter(devices, ScanFilter(minRssi = null), now)
        assertEquals(3, result.size)
    }

    @Test
    fun connectableOnly_keeps_only_connectable() {
        val result = applyScanFilter(devices, ScanFilter(connectableOnly = true), now)
        assertEquals(listOf("AA", "CC"), result.map { it.id })
    }

    @Test
    fun combined_filters_intersect() {
        val result = applyScanFilter(
            devices,
            ScanFilter(nameContains = "b", minRssi = -80, connectableOnly = true),
            now,
        )
        // "b" -> BB 만 통과, minRssi -80 통과, connectableOnly 에서 BB(false) 탈락 -> 빈 목록
        assertEquals(emptyList<String>(), result.map { it.id })
    }

    // region staleness (iOS ScanFilter.showInactiveDevices 정합)

    @Test
    fun stale_device_hidden_by_default() {
        // BB 는 임계 시간 초과로 관측 → 기본(showInactiveDevices=false)이면 숨김.
        val staleNow = now + DiscoveredDevice.STALE_THRESHOLD_MILLIS + 1
        val result = applyScanFilter(
            devices.map { if (it.id == "BB") it.copy(lastSeen = now) else it.copy(lastSeen = staleNow) },
            ScanFilter(),
            staleNow,
        )
        // AA/CC 는 방금(staleNow) 관측 → 통과, BB 만 stale → 숨김.
        assertEquals(listOf("AA", "CC"), result.map { it.id })
    }

    @Test
    fun stale_device_shown_when_showInactiveDevices_on() {
        val staleNow = now + DiscoveredDevice.STALE_THRESHOLD_MILLIS + 1
        val result = applyScanFilter(
            devices, // 전부 lastSeen=now → staleNow 기준 전부 stale
            ScanFilter(showInactiveDevices = true),
            staleNow,
        )
        // 켜면 stale 이어도 목록에 남는다(디밍은 UI 담당).
        assertEquals(listOf("AA", "BB", "CC"), result.map { it.id })
    }

    @Test
    fun exactly_at_threshold_is_not_stale() {
        // 경계: 초과(>)여야 stale. 정확히 임계값이면 아직 아님.
        val atThreshold = now + DiscoveredDevice.STALE_THRESHOLD_MILLIS
        val result = applyScanFilter(devices, ScanFilter(), atThreshold)
        assertEquals(listOf("AA", "BB", "CC"), result.map { it.id })
    }

    // endregion
}
