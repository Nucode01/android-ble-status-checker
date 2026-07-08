package kr.co.nucode.ble_status_checker.domain

/**
 * BLE 연결 PHY(물리 계층). 연결 시 선호 PHY 를 지정하고 협상 결과를 표시하는 데 쓴다.
 *
 * 순수 도메인 — android import 금지. Android PHY 마스크/상수(PHY_LE_*_MASK, PHY_LE_*)
 * 매핑은 core(AndroidBleDeviceConnection)에 둔다(도메인 순수 유지).
 *
 * @property displayLabel UI 표시용 짧은 라벨("1M"/"2M"/"Coded").
 */
enum class BlePhy(val displayLabel: String) {
    LE_1M("1M"),
    LE_2M("2M"),
    LE_CODED("Coded"),
}
