package kr.co.nucode.ble_status_checker.domain

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * BlePhy 표시 라벨/엔트리 게이트(순수 도메인). Android 마스크 매핑은 core 소관이라 여기서 검증하지 않는다.
 */
class BlePhyTest {

    @Test
    fun displayLabels_map_correctly() {
        assertEquals("1M", BlePhy.LE_1M.displayLabel)
        assertEquals("2M", BlePhy.LE_2M.displayLabel)
        assertEquals("Coded", BlePhy.LE_CODED.displayLabel)
    }

    @Test
    fun entries_are_three_phys_in_declaration_order() {
        assertEquals(
            listOf(BlePhy.LE_1M, BlePhy.LE_2M, BlePhy.LE_CODED),
            BlePhy.entries.toList(),
        )
    }
}
