package kr.co.nucode.ble_status_checker.domain

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * [DiscoveredDevice.isStale] 순수 로직 검증(iOS DiscoveredDevice.isStale(asOf:) 이식).
 * 임계값은 [DiscoveredDevice.STALE_THRESHOLD_MILLIS](iOS staleThreshold 10s 대응).
 */
class DiscoveredDeviceTest {

    private fun device(lastSeen: Long) =
        DiscoveredDevice(id = "AA", displayName = "d", rssi = -50, isConnectable = true, lastSeen = lastSeen)

    @Test
    fun just_seen_is_not_stale() {
        assertFalse(device(lastSeen = 1_000L).isStale(nowMillis = 1_000L))
    }

    @Test
    fun within_threshold_is_not_stale() {
        val d = device(lastSeen = 1_000L)
        assertFalse(d.isStale(nowMillis = 1_000L + DiscoveredDevice.STALE_THRESHOLD_MILLIS - 1))
    }

    @Test
    fun exactly_at_threshold_is_not_stale() {
        // iOS: now - lastSeen > threshold (엄격 초과). 정확히 임계값이면 아직 아님.
        val d = device(lastSeen = 1_000L)
        assertFalse(d.isStale(nowMillis = 1_000L + DiscoveredDevice.STALE_THRESHOLD_MILLIS))
    }

    @Test
    fun beyond_threshold_is_stale() {
        val d = device(lastSeen = 1_000L)
        assertTrue(d.isStale(nowMillis = 1_000L + DiscoveredDevice.STALE_THRESHOLD_MILLIS + 1))
    }
}
