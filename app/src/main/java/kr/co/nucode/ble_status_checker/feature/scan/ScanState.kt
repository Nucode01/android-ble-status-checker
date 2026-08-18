package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.ScanFilter

/**
 * 스캔 화면 상태. 순수 [reduceScan] 로만 갱신된다.
 *
 * - [devices] 는 발견 원본 목록. **filteredDevices 는 상태 필드가 아니다** — ViewModel 이
 *   [applyScanFilter] 로 파생 노출한다.
 * - [userScanEnabled] 는 사용자의 명시적 스캔 의도(Start/Stop 토글). 초기값 false — 진입해도
 *   자동 스캔하지 않고 명시적 시작을 대기한다. ScanToggled 로 반전되고, 스캔 실패 시엔 자동
 *   재시작을 막기 위해 해제된다.
 * - [isForeground] 는 화면 포그라운드 여부. 스캔은 `userScanEnabled && isForeground && adapterState == on`
 *   일 때만 유지된다("명시적 시작 + 포그라운드 전용"). ViewAppeared/ViewStopped 로만 바뀐다.
 * - [isScanning] 은 실제 스캔 중 여부. 미시작/off/미승인에서는 절대 true 로 전이하지 않는다(리듀서 게이트).
 * - [scanFailureCode] 는 마지막 스캔 실패 코드(ScanCallback.SCAN_FAILED_*), null = 실패 없음.
 *   순수 계층이라 코드만 보관 — 사용자 문구 변환은 View 가 한다(문자열 리소스 규약).
 */
data class ScanState(
    val devices: List<DiscoveredDevice> = emptyList(),
    val filter: ScanFilter = ScanFilter(),
    val adapterState: BluetoothAdapterState = BluetoothAdapterState.off,
    val userScanEnabled: Boolean = false,
    val isForeground: Boolean = false,
    val isScanning: Boolean = false,
    val scanFailureCode: Int? = null,
)
