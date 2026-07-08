package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.ScanFilter

/**
 * 스캔 화면 인텐트(D3). Screen 생명주기 / Core 콜백 / 필터 UI 가 발생시킨다.
 * (state, action) 미정의 조합은 [reduceScan] 에서 자동 무시된다.
 */
sealed interface ScanAction {
    /** 화면이 포그라운드로 진입(ON_START). adapter on 이면 스캔 시작. */
    data object ViewAppeared : ScanAction

    /** 화면이 백그라운드로 이탈(ON_STOP). 스캔 중지. */
    data object ViewStopped : ScanAction

    /** Core onDeviceDiscovered 콜백. 같은 id 면 교체(실시간 RSSI). */
    data class DeviceDiscovered(val device: DiscoveredDevice) : ScanAction

    /** Core onAdapterStateChanged 콜백 또는 스캔 실패 시 재통지. */
    data class AdapterStateChanged(val state: BluetoothAdapterState) : ScanAction

    /** 필터 UI 변경. */
    data class FilterChanged(val filter: ScanFilter) : ScanAction

    /** 스캔 실패(스로틀 등) 표면화(D6). */
    data class ScanFailed(val message: String) : ScanAction
}
