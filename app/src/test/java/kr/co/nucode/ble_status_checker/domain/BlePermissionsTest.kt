package kr.co.nucode.ble_status_checker.domain

import android.Manifest
import org.junit.Assert.assertEquals
import org.junit.Test

class BlePermissionsTest {

    @Test
    fun sdk24_requires_fine_location() {
        assertEquals(
            listOf(Manifest.permission.ACCESS_FINE_LOCATION),
            requiredBlePermissions(24),
        )
    }

    @Test
    fun sdk30_requires_fine_location() {
        assertEquals(
            listOf(Manifest.permission.ACCESS_FINE_LOCATION),
            requiredBlePermissions(30),
        )
    }

    @Test
    fun sdk31_requires_scan_and_connect() {
        assertEquals(
            listOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
            ),
            requiredBlePermissions(31),
        )
    }
}
