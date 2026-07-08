package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice

/**
 * 스캔 리듀서가 유발하는 부수효과(D3). ViewModel 이 실제 Core 호출로 실행한다.
 */
sealed interface ScanEffect {
    data object StartScan : ScanEffect
    data object StopScan : ScanEffect
}

/**
 * 순수 리듀서(D3). when 만으로 (state, action) 전이. 미정의/무효 조합은 상태 그대로 반환(자동 무시).
 *
 * 스캔 유지 조건 = `isForeground && adapterState == on`. 이 게이트로 off/미승인에서 스캔 시작을 막는다.
 *  - ViewAppeared(on)  → isScanning=true
 *  - ViewAppeared(off) → isScanning 유지 false (스캔 안 함)
 *  - ViewStopped       → isScanning=false
 *  - AdapterStateChanged: 포그라운드이면 on→재개 / off→중지
 *  - DeviceDiscovered  : 스캔 중일 때만 반영(늦게 온 콜백 무시), 같은 id 교체
 */
fun reduceScan(state: ScanState, action: ScanAction): ScanState = when (action) {
    ScanAction.ViewAppeared -> state.copy(
        isForeground = true,
        isScanning = state.adapterState == BluetoothAdapterState.on,
        error = null,
    )

    ScanAction.ViewStopped -> state.copy(
        isForeground = false,
        isScanning = false,
    )

    is ScanAction.AdapterStateChanged -> state.copy(
        adapterState = action.state,
        isScanning = state.isForeground && action.state == BluetoothAdapterState.on,
    )

    is ScanAction.DeviceDiscovered ->
        if (!state.isScanning) state // 스캔 중이 아니면 늦게 온 콜백 → 무시
        else state.copy(devices = upsertDevice(state.devices, action.device))

    is ScanAction.FilterChanged -> state.copy(filter = action.filter)

    is ScanAction.ScanFailed -> state.copy(isScanning = false, error = action.message)
}

/**
 * 전이 기반 효과 계산(D3). isScanning 이 false→true 로 바뀌면 StartScan, true→false 면 StopScan.
 * 나머지(목록/필터/에러 변경)는 효과 없음.
 */
fun scanEffect(action: ScanAction, prev: ScanState, result: ScanState): ScanEffect? = when {
    !prev.isScanning && result.isScanning -> ScanEffect.StartScan
    prev.isScanning && !result.isScanning -> ScanEffect.StopScan
    else -> null
}

/** 같은 id 면 제자리 교체(순서 유지, 실시간 RSSI 갱신), 없으면 말미 추가. */
private fun upsertDevice(
    devices: List<DiscoveredDevice>,
    device: DiscoveredDevice,
): List<DiscoveredDevice> {
    val index = devices.indexOfFirst { it.id == device.id }
    return if (index >= 0) {
        devices.toMutableList().also { it[index] = device }
    } else {
        devices + device
    }
}
