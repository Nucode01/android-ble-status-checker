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

    private fun device(id: String, rssi: Int = -50, serviceUuids: List<String> = emptyList()) =
        DiscoveredDevice(
            id = id,
            displayName = "d-$id",
            rssi = rssi,
            isConnectable = true,
            lastSeen = 0L,
            serviceUuids = serviceUuids,
        )

    private fun on(state: ScanState = ScanState()) =
        state.copy(adapterState = BluetoothAdapterState.on)

    // region ViewAppeared

    @Test
    fun viewAppeared_when_enabled_and_on_resumes_and_emits_startScan() {
        // 사용자가 스캔을 켠 상태(userScanEnabled=true)로 재진입 → 재개.
        val prev = on().copy(userScanEnabled = true)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertTrue(next.isForeground)
        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    @Test
    fun viewAppeared_when_userScanDisabled_waits_and_emits_no_effect() {
        // 최초 진입 대기: adapter on 이라도 명시적 시작(userScanEnabled) 전엔 스캔 안 함.
        val prev = on() // userScanEnabled = false (기본)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertTrue(next.isForeground)
        assertFalse(next.isScanning)
        assertNull(scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    @Test
    fun viewAppeared_when_off_does_not_scan_and_emits_no_effect() {
        // 사용자가 켰어도(userScanEnabled=true) 어댑터 off 면 스캔 시작 막힘.
        val prev = ScanState(adapterState = BluetoothAdapterState.off, userScanEnabled = true)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertTrue(next.isForeground)
        assertFalse(next.isScanning)
        // 게이트 검증: off 상태에서 ViewAppeared 는 StartScan effect 를 내지 않는다.
        assertNull(scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    @Test
    fun viewAppeared_when_unauthorized_does_not_scan() {
        val prev = ScanState(adapterState = BluetoothAdapterState.unauthorized, userScanEnabled = true)
        val next = reduceScan(prev, ScanAction.ViewAppeared)

        assertFalse(next.isScanning)
        assertNull(scanEffect(ScanAction.ViewAppeared, prev, next))
    }

    // endregion

    // region ScanToggled

    @Test
    fun scanToggled_when_on_and_foreground_starts_and_emits_startScan() {
        val prev = on().copy(isForeground = true) // userScanEnabled = false
        val next = reduceScan(prev, ScanAction.ScanToggled)

        assertTrue(next.userScanEnabled)
        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(ScanAction.ScanToggled, prev, next))
    }

    @Test
    fun scanToggled_while_scanning_stops_and_emits_stopScan() {
        val prev = on().copy(userScanEnabled = true, isForeground = true, isScanning = true)
        val next = reduceScan(prev, ScanAction.ScanToggled)

        assertFalse(next.userScanEnabled)
        assertFalse(next.isScanning)
        assertEquals(ScanEffect.StopScan, scanEffect(ScanAction.ScanToggled, prev, next))
    }

    @Test
    fun scanToggled_when_adapter_off_sets_intent_but_does_not_scan() {
        // off 에서 토글: 의도는 켜지되(userScanEnabled=true) 실제 스캔은 게이트로 막힘.
        val prev = ScanState(adapterState = BluetoothAdapterState.off, isForeground = true)
        val next = reduceScan(prev, ScanAction.ScanToggled)

        assertTrue(next.userScanEnabled)
        assertFalse(next.isScanning)
        assertNull(scanEffect(ScanAction.ScanToggled, prev, next))
    }

    // endregion

    // region ViewStopped

    @Test
    fun viewStopped_stops_scanning_and_emits_stopScan() {
        val prev = on().copy(userScanEnabled = true, isForeground = true, isScanning = true)
        val next = reduceScan(prev, ScanAction.ViewStopped)

        assertFalse(next.isForeground)
        assertFalse(next.isScanning)
        assertTrue(next.userScanEnabled) // 의도는 유지(재개 대비)
        assertEquals(ScanEffect.StopScan, scanEffect(ScanAction.ViewStopped, prev, next))
    }

    @Test
    fun stopped_then_reappeared_resumes_previously_enabled_scan() {
        // 재개 시 켰던 스캔 유지: 스캔 중 백그라운드 이탈 후 재진입하면 스캔 재개.
        val scanning = on().copy(userScanEnabled = true, isForeground = true, isScanning = true)

        val stopped = reduceScan(scanning, ScanAction.ViewStopped)
        assertFalse(stopped.isScanning)
        assertTrue(stopped.userScanEnabled)

        val resumed = reduceScan(stopped, ScanAction.ViewAppeared)
        assertTrue(resumed.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(ScanAction.ViewAppeared, stopped, resumed))
    }

    // endregion

    // region AdapterStateChanged

    @Test
    fun adapterOff_while_scanning_stops_and_emits_stopScan() {
        val prev = on().copy(userScanEnabled = true, isForeground = true, isScanning = true)
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.off)
        val next = reduceScan(prev, action)

        assertEquals(BluetoothAdapterState.off, next.adapterState)
        assertFalse(next.isScanning)
        assertTrue(next.userScanEnabled) // 의도 유지 — 어댑터 복귀 시 자동 재개
        assertEquals(ScanEffect.StopScan, scanEffect(action, prev, next))
    }

    @Test
    fun adapterOn_while_foreground_and_enabled_resumes_and_emits_startScan() {
        val prev = ScanState(
            adapterState = BluetoothAdapterState.off,
            userScanEnabled = true,
            isForeground = true,
        )
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(prev, action)

        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(action, prev, next))
    }

    @Test
    fun adapterOn_while_enabled_but_backgrounded_does_not_scan() {
        val prev = ScanState(
            adapterState = BluetoothAdapterState.off,
            userScanEnabled = true,
            isForeground = false,
        )
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(prev, action)

        // 포그라운드가 아니면 어댑터가 켜져도 스캔 시작 안 함(포그라운드 전용).
        assertFalse(next.isScanning)
        assertNull(scanEffect(action, prev, next))
    }

    @Test
    fun adapterOn_while_userScanDisabled_does_not_scan() {
        val prev = ScanState(adapterState = BluetoothAdapterState.off, isForeground = true)
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(prev, action)

        // 명시적 시작 전엔 어댑터가 켜져도 스캔 안 함.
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
    fun deviceDiscovered_same_id_unions_serviceUuids_across_packets() {
        // ADV/SCAN_RSP 가 UUID 를 나눠 실어도 union 유지 — 새 패킷에 UUID 가 없어도 기존 것 보존.
        val prev = on().copy(
            isForeground = true,
            isScanning = true,
            devices = listOf(device("AA", serviceUuids = listOf("uuid-a"))),
        )
        // 재관측 패킷엔 다른 UUID 하나만(기존 uuid-a 는 이 패킷에 없음).
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("AA", serviceUuids = listOf("uuid-b"))))

        assertEquals(listOf("uuid-a", "uuid-b"), next.devices.single().serviceUuids)
    }

    @Test
    fun deviceDiscovered_same_id_empty_packet_keeps_prior_serviceUuids() {
        // UUID 없는 패킷이 와도 기존 UUID 를 덮지 않는다(필터 깜빡임 방지).
        val prev = on().copy(
            isForeground = true,
            isScanning = true,
            devices = listOf(device("AA", serviceUuids = listOf("uuid-a"))),
        )
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("AA", serviceUuids = emptyList())))

        assertEquals(listOf("uuid-a"), next.devices.single().serviceUuids)
    }

    @Test
    fun deviceDiscovered_union_dedupes_repeated_uuid() {
        val prev = on().copy(
            isForeground = true,
            isScanning = true,
            devices = listOf(device("AA", serviceUuids = listOf("uuid-a"))),
        )
        val next = reduceScan(prev, ScanAction.DeviceDiscovered(device("AA", serviceUuids = listOf("uuid-a"))))

        assertEquals(listOf("uuid-a"), next.devices.single().serviceUuids)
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
    fun scanFailed_stops_scanning_clears_intent_and_sets_code() {
        val prev = on().copy(userScanEnabled = true, isForeground = true, isScanning = true)
        // 6 = ScanCallback.SCAN_FAILED_SCANNING_TOO_FREQUENTLY (순수 JVM 테스트라 리터럴 사용)
        val action = ScanAction.ScanFailed(errorCode = 6)
        val next = reduceScan(prev, action)

        assertFalse(next.isScanning)
        assertFalse(next.userScanEnabled) // 의도도 해제 — 게이트 재계산이 자동 재시작하지 않게
        assertEquals(6, next.scanFailureCode)
        assertEquals(ScanEffect.StopScan, scanEffect(action, prev, next))
    }

    @Test
    fun scanFailed_then_adapterRenotified_does_not_restart_scan() {
        // 실패 직후 어댑터 재통지(on 그대로)가 와도 자동 재시작하면 안 된다(재스로틀 루프 방지).
        val failed = reduceScan(
            on().copy(userScanEnabled = true, isForeground = true, isScanning = true),
            ScanAction.ScanFailed(errorCode = 6),
        )
        val action = ScanAction.AdapterStateChanged(BluetoothAdapterState.on)
        val next = reduceScan(failed, action)

        assertFalse(next.isScanning)
        assertNull(scanEffect(action, failed, next))
    }

    @Test
    fun scanToggled_after_failure_clears_error_and_restarts() {
        val failed = reduceScan(
            on().copy(userScanEnabled = true, isForeground = true, isScanning = true),
            ScanAction.ScanFailed(errorCode = 6),
        )
        val next = reduceScan(failed, ScanAction.ScanToggled)

        assertNull(next.scanFailureCode) // 새 시작 시 이전 실패 표시 제거
        assertTrue(next.isScanning)
        assertEquals(ScanEffect.StartScan, scanEffect(ScanAction.ScanToggled, failed, next))
    }

    // endregion
}
