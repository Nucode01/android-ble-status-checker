package kr.co.nucode.ble_status_checker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class ScanFilteringTest {

    private val devices = listOf(
        DiscoveredDevice(id = "AA", displayName = "Sensor A", rssi = -40, isConnectable = true),
        DiscoveredDevice(id = "BB", displayName = "beacon b", rssi = -70, isConnectable = false),
        DiscoveredDevice(id = "CC", displayName = null, rssi = -85, isConnectable = true),
    )

    @Test
    fun empty_filter_passes_all() {
        assertEquals(devices, applyScanFilter(devices, ScanFilter()))
    }

    @Test
    fun nameContains_is_case_insensitive() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = "SENSOR"))
        assertEquals(listOf("AA"), result.map { it.id })
    }

    @Test
    fun nameContains_excludes_null_displayName() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = "b"))
        assertEquals(listOf("BB"), result.map { it.id })
    }

    @Test
    fun empty_nameContains_passes_null_displayName() {
        val result = applyScanFilter(devices, ScanFilter(nameContains = ""))
        assertEquals(listOf("AA", "BB", "CC"), result.map { it.id })
    }

    @Test
    fun minRssi_boundary_is_inclusive() {
        val result = applyScanFilter(devices, ScanFilter(minRssi = -70))
        assertEquals(listOf("AA", "BB"), result.map { it.id })
    }

    @Test
    fun minRssi_null_passes_all() {
        val result = applyScanFilter(devices, ScanFilter(minRssi = null))
        assertEquals(3, result.size)
    }

    @Test
    fun connectableOnly_keeps_only_connectable() {
        val result = applyScanFilter(devices, ScanFilter(connectableOnly = true))
        assertEquals(listOf("AA", "CC"), result.map { it.id })
    }

    @Test
    fun combined_filters_intersect() {
        val result = applyScanFilter(
            devices,
            ScanFilter(nameContains = "b", minRssi = -80, connectableOnly = true),
        )
        // "b" -> BB 만 통과, minRssi -80 통과, connectableOnly 에서 BB(false) 탈락 -> 빈 목록
        assertEquals(emptyList<String>(), result.map { it.id })
    }
}
