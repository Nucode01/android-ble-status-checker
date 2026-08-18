package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.ScanFilter

/**
 * 스캔 화면 인텐트. Screen 생명주기 / Core 콜백 / 필터 UI 가 발생시킨다.
 * (state, action) 미정의 조합은 [reduceScan] 에서 자동 무시된다.
 */
sealed interface ScanAction {
    /** 화면이 포그라운드로 진입(ON_START). userScanEnabled 유지 — 켜져 있으면 재개, 아니면 대기. */
    data object ViewAppeared : ScanAction

    /** 화면이 백그라운드로 이탈(ON_STOP). 스캔 중지(userScanEnabled 는 유지). */
    data object ViewStopped : ScanAction

    /** Start/Stop 버튼 탭. 사용자 스캔 의도(userScanEnabled) 반전 → 게이트 재계산. */
    data object ScanToggled : ScanAction

    /** Core onDeviceDiscovered 콜백. 같은 id 면 교체(실시간 RSSI). */
    data class DeviceDiscovered(val device: DiscoveredDevice) : ScanAction

    /** Core onAdapterStateChanged 콜백. */
    data class AdapterStateChanged(val state: BluetoothAdapterState) : ScanAction

    /** 필터 UI 변경. */
    data class FilterChanged(val filter: ScanFilter) : ScanAction

    /**
     * Core onScanFailed 콜백. [errorCode] 는 ScanCallback.SCAN_FAILED_* — 리듀서는 코드만
     * 보관하고 문구 변환은 View 가 한다(문자열 리소스 규약).
     */
    data class ScanFailed(val errorCode: Int) : ScanAction
}
