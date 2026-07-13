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
    fun mac_partial_match_when_displayName_null() {
        // CC 는 displayName=null 이지만 id(MAC) 부분일치로 통과("filter by name or UUID").
        val result = applyScanFilter(devices, ScanFilter(nameContains = "CC"), now)
        assertEquals(listOf("CC"), result.map { it.id })
    }

    @Test
    fun mac_match_is_case_insensitive() {
        // 소문자 질의로도 id(MAC) 매칭.
        val result = applyScanFilter(devices, ScanFilter(nameContains = "cc"), now)
        assertEquals(listOf("CC"), result.map { it.id })
    }

    @Test
    fun excludes_when_neither_name_nor_mac_contains_query() {
        // 이름·MAC 어느 쪽에도 없으면 제외.
        val result = applyScanFilter(devices, ScanFilter(nameContains = "ZZ"), now)
        assertEquals(emptyList<String>(), result.map { it.id })
    }

    @Test
    fun mac_match_intersects_rssi_and_connectable() {
        // "AA" 는 id 로만 매칭(이름 "Sensor A" 에는 "AA" 없음). RSSI/connectable 통과 → 유지.
        val pass = applyScanFilter(
            devices,
            ScanFilter(nameContains = "AA", minRssi = -70, connectableOnly = true),
            now,
        )
        assertEquals(listOf("AA"), pass.map { it.id })

        // 같은 MAC 매칭이라도 minRssi 로 탈락하면 제외(CC=-85 < -80).
        val fail = applyScanFilter(
            devices,
            ScanFilter(nameContains = "CC", minRssi = -80),
            now,
        )
        assertEquals(emptyList<String>(), fail.map { it.id })
    }

    @Test
    fun mac_match_still_hidden_when_stale_and_inactive_off() {
        val staleNow = now + DiscoveredDevice.STALE_THRESHOLD_MILLIS + 1
        // MAC 로 매칭되어도 stale + showInactiveDevices=false 면 숨긴다.
        val hidden = applyScanFilter(
            devices, // 전부 lastSeen=now → staleNow 기준 stale
            ScanFilter(nameContains = "CC"),
            staleNow,
        )
        assertEquals(emptyList<String>(), hidden.map { it.id })

        // 켜면 MAC 매칭 + stale 이어도 목록에 남는다(디밍은 UI 담당).
        val shown = applyScanFilter(
            devices,
            ScanFilter(nameContains = "CC", showInactiveDevices = true),
            staleNow,
        )
        assertEquals(listOf("CC"), shown.map { it.id })
    }

    // region 서비스 UUID 필터

    private val heartRate = "0000180d-0000-1000-8000-00805f9b34fb"
    private val battery = "0000180f-0000-1000-8000-00805f9b34fb"
    private val uuidDevices = listOf(
        DiscoveredDevice(id = "AA", displayName = "HR", rssi = -40, isConnectable = true, lastSeen = now, serviceUuids = listOf(heartRate)),
        DiscoveredDevice(id = "BB", displayName = "Batt", rssi = -50, isConnectable = true, lastSeen = now, serviceUuids = listOf(battery)),
        DiscoveredDevice(id = "CC", displayName = "None", rssi = -55, isConnectable = true, lastSeen = now, serviceUuids = emptyList()),
    )

    @Test
    fun empty_serviceUuid_passes_all_including_devices_without_uuids() {
        val result = applyScanFilter(uuidDevices, ScanFilter(serviceUuidContains = ""), now)
        assertEquals(listOf("AA", "BB", "CC"), result.map { it.id })
    }

    @Test
    fun serviceUuid_partial_16bit_shorthand_matches() {
        // 128-bit 문자열의 일부("180d")로 매칭.
        val result = applyScanFilter(uuidDevices, ScanFilter(serviceUuidContains = "180d"), now)
        assertEquals(listOf("AA"), result.map { it.id })
    }

    @Test
    fun serviceUuid_match_is_case_insensitive() {
        val result = applyScanFilter(uuidDevices, ScanFilter(serviceUuidContains = "180D"), now)
        assertEquals(listOf("AA"), result.map { it.id })
    }

    @Test
    fun serviceUuid_query_excludes_devices_without_advertised_uuids() {
        // 질의가 있으면 UUID 안 실은 기기(CC)는 탈락.
        val result = applyScanFilter(uuidDevices, ScanFilter(serviceUuidContains = "1800"), now)
        assertEquals(emptyList<String>(), result.map { it.id })
    }

    @Test
    fun serviceUuid_intersects_other_filters() {
        // battery UUID + minRssi -45 → BB(-50) 는 RSSI 로 탈락.
        val result = applyScanFilter(
            uuidDevices,
            ScanFilter(serviceUuidContains = "180f", minRssi = -45),
            now,
        )
        assertEquals(emptyList<String>(), result.map { it.id })
    }

    // endregion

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
