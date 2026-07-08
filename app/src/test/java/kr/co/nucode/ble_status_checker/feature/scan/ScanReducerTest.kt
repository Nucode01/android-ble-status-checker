package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.ScanFilter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ScanReducerTest {

    private fun device(id: String, rssi: Int = -50) =
        DiscoveredDevice(id = id, displayName = "d-$id", rssi = rssi, isConnectable = true)

    private fun on(state: ScanState = ScanState()) =
        state.copy(adapterState = BluetoothAdapterState.on)

    // region ViewAppeared

    @Test
    fun viewAppeared_when_on_starts_scanning_and_emits_startScan() {
        val prev = on()
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertTrue(next.isForeground)
        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    @Test
    fun viewAppeared_when_off_does_not_scan_and_emits_no_effect() {
        val prev = ScanState(adapterState = BluetoothAdapterState.off)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertTrue(next.isForeground)
        assertFalse(next.isScanning)
        // 게이트 검증: off 상태에서 ViewAppeared 는 StartScan effect 를 내지 않는다.
        assertNull(scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    @Test
    fun viewAppeared_when_unauthorized_does_not_scan() {
        val prev = ScanState(adapterState = BluetoothAdapterState.unauthorized)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertFalse(next.isScanning)
        assertNull(scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    // endregion

    // region ViewStopped

    @Test
    fun viewStopped_stops_scanning_and_emits_stopScan() {
        val prev = on().copy(isForeground = true, isScanning = true)
        val next = reduceScan(prev, ScanAction.ViewStopped)

        assertFalse(next.isForeground)
        assertFalse(next.isScanning)
        assertEquals(ScanEffect.StopScan, scanEffect(ScanAction.ViewStopped, prev, next))
    }

    // endregion

    // region AdapterStateChanged

    @Test
    fun adapterOff_while_scanning_stops_and_emits_stopScan() {
        val prev = on().copy(isForeground = true, isScanning = true)
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.off)
        val next = reduceScan(prev, action)

        assertEquals(BluetoothAdapterState.off, next.adapterState)
        assertFalse(next.isScanning)
        assertEquals(ScanEffect.StopScan, scanEffect(action, prev, next))
    }

    @Test
    fun adapterOn_while_foreground_resumes_and_emits_startScan() {
        val prev = ScanState(adapterState = BluetoothAdapterState.off, isForeground = true)
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(prev, action)

        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(action, prev, next))
    }

    @Test
    fun adapterOn_while_backgrounded_does_not_scan() {
        val prev = ScanState(adapterState = BluetoothAdapterState.off, isForeground = false)
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(prev, action)

        // 포그라운드가 아니면 어댑터가 켜져도 스캔 시작 안 함(포그라운드 전용).
        assertFalse(next.isScanning)
        assertNull(scanEffect(action, prev, next))
    }

    // endregion

    // region DeviceDiscovered

    @Test
    fun deviceDiscovered_appends_new_device_while_scanning() {
        val prev = on().copy(isForeground = true, isScanning = true, devices = listOf(device("AA")))
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("BB")))

        assertEquals(listOf("AA", "BB"), next.devices.map { it.id })
    }

    @Test
    fun deviceDiscovered_same_id_replaces_in_place_with_new_rssi() {
        val prev = on().copy(
            isForeground = true,
            isScanning = true,
            devices = listOf(device("AA", rssi = -80), device("BB", rssi = -50)),
        )
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("AA", rssi = -40)))

        assertEquals(listOf("AA", "BB"), next.devices.map { it.id }) // 순서 유지
        assertEquals(-40, next.devices.first { it.id == "AA" }.rssi) // 실시간 RSSI 교체
        assertEquals(2, next.devices.size)
    }

    @Test
    fun deviceDiscovered_ignored_when_not_scanning() {
        // 늦게 온 콜백: 스캔 중이 아니면 목록에 반영하지 않는다.
        val prev = ScanState(isScanning = false)
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("AA")))

        assertTrue(next.devices.isEmpty())
        assertNull(scanEffect(ScanAction.DeviceDiscovered(device("AA")), prev, next))
    }

    // endregion

    // region FilterChanged / ScanFailed

    @Test
    fun filterChanged_updates_filter_only() {
        val prev = on().copy(isScanning = true)
        val filter = ScanFilter(nameContains = "abc", minRssi = -70, connectableOnly = true)
        val next = reduceScan(prev, ScanAction.FilterChanged(filter))

        assertEquals(filter, next.filter)
        assertTrue(next.isScanning) // 필터는 스캔에 영향 없음
        assertNull(scanEffect(ScanAction.FilterChanged(filter), prev, next))
    }

    @Test
    fun scanFailed_stops_scanning_and_sets_error() {
        val prev = on().copy(isForeground = true, isScanning = true)
        val action = ScanAction.ScanFailed("too frequent")
        val next = reduceScan(prev, action)

        assertFalse(next.isScanning)
        assertEquals("too frequent", next.error)
        assertEquals(ScanEffect.StopScan, scanEffect(action, prev, next))
    }

    // endregion
}
