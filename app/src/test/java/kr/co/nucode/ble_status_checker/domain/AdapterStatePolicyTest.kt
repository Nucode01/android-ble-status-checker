package kr.co.nucode.ble_status_checker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class AdapterStatePolicyTest {

    @Test
    fun unsupported_when_adapter_absent() {
        assertEquals(
            BluetoothAdapterState.unsupported,
            composeAdapterState(exists = false, enabled = true, permitted = true, locationOn = true),
        )
    }

    @Test
    fun unsupported_takes_priority_over_all_others() {
        // !exists && !permitted && !locationOn && !enabled -> unsupported 우선
        assertEquals(
            BluetoothAdapterState.unsupported,
            composeAdapterState(exists = false, enabled = false, permitted = false, locationOn = false),
        )
    }

    @Test
    fun unauthorized_when_not_permitted() {
        assertEquals(
            BluetoothAdapterState.unauthorized,
            composeAdapterState(exists = true, enabled = true, permitted = false, locationOn = true),
        )
    }

    @Test
    fun unauthorized_takes_priority_over_location_and_off() {
        assertEquals(
            BluetoothAdapterState.unauthorized,
            composeAdapterState(exists = true, enabled = false, permitted = false, locationOn = false),
        )
    }

    @Test
    fun locationDisabled_when_location_off() {
        assertEquals(
            BluetoothAdapterState.locationDisabled,
            composeAdapterState(exists = true, enabled = true, permitted = true, locationOn = false),
        )
    }

    @Test
    fun locationDisabled_takes_priority_over_off() {
        assertEquals(
            BluetoothAdapterState.locationDisabled,
            composeAdapterState(exists = true, enabled = false, permitted = true, locationOn = false),
        )
    }

    @Test
    fun off_when_disabled() {
        assertEquals(
            BluetoothAdapterState.off,
            composeAdapterState(exists = true, enabled = false, permitted = true, locationOn = true),
        )
    }

    @Test
    fun on_when_all_good() {
        assertEquals(
            BluetoothAdapterState.on,
            composeAdapterState(exists = true, enabled = true, permitted = true, locationOn = true),
        )
    }
}
