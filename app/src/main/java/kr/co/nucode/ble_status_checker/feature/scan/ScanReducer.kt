package kr.co.nucode.ble_status_checker.feature.scan

import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice

/**
 * 스캔 리듀서가 유발하는 부수효과. ViewModel 이 실제 Core 호출로 실행한다.
 */
sealed interface ScanEffect {
    data object StartScan : ScanEffect
    data object StopScan : ScanEffect
}

/**
 * 순수 리듀서. when 만으로 (state, action) 전이. 미정의/무효 조합은 상태 그대로 반환(자동 무시).
 *
 * 스캔 유지 조건 = `userScanEnabled && isForeground && adapterState == on`([shouldScan]).
 * 이 3조건 게이트로 미시작/백그라운드/off·미승인에서 스캔 시작을 막는다.
 *  - ScanToggled       : userScanEnabled 반전 + 이전 실패 클리어 → 게이트 재계산(on·foreground 면 시작/정지)
 *  - ViewAppeared      : isForeground=true, 이전 실패 클리어, userScanEnabled 유지 → 재계산(켜져 있던 스캔 재개)
 *  - ViewStopped       : isForeground=false → isScanning=false (userScanEnabled 는 유지)
 *  - AdapterStateChanged: adapterState 갱신 → 재계산(on→재개 / off→중지)
 *  - DeviceDiscovered  : 스캔 중일 때만 반영(늦게 온 콜백 무시), 같은 id 교체
 *  - ScanFailed        : 스캔 중지 + **userScanEnabled 도 해제** — 유지하면 이후 게이트 재계산
 *                        (AdapterStateChanged 등)이 자동 재시작해 스로틀에 다시 걸린다. 재시작은 사용자 몫.
 */
fun reduceScan(state: ScanState, action: ScanAction): ScanState = when (action) {
    ScanAction.ScanToggled -> state.copy(userScanEnabled = !state.userScanEnabled, scanFailureCode = null)
        .let { it.copy(isScanning = shouldScan(it)) }

    ScanAction.ViewAppeared -> state.copy(isForeground = true, scanFailureCode = null)
        .let { it.copy(isScanning = shouldScan(it)) }

    ScanAction.ViewStopped -> state.copy(
        isForeground = false,
        isScanning = false,
    )

    is ScanAction.AdapterStateChanged -> state.copy(adapterState = action.state)
        .let { it.copy(isScanning = shouldScan(it)) }

    is ScanAction.DeviceDiscovered ->
        if (!state.isScanning) state // 스캔 중이 아니면 늦게 온 콜백 → 무시
        else state.copy(devices = upsertDevice(state.devices, action.device))

    is ScanAction.FilterChanged -> state.copy(filter = action.filter)

    is ScanAction.ScanFailed -> state.copy(
        isScanning = false,
        userScanEnabled = false,
        scanFailureCode = action.errorCode,
    )
}

/**
 * 스캔 게이트. 사용자 의도 + 포그라운드 + 어댑터 on 3조건을 모두 만족해야 스캔한다.
 * off/미승인/백그라운드/미시작에서는 false → 절대 스캔으로 전이하지 않는다.
 */
private fun shouldScan(state: ScanState): Boolean =
    state.userScanEnabled &&
        state.isForeground &&
        state.adapterState == BluetoothAdapterState.on

/**
 * 전이 기반 효과 계산. isScanning 이 false→true 로 바뀌면 StartScan, true→false 면 StopScan.
 * 나머지(목록/필터/에러 변경)는 효과 없음.
 */
fun scanEffect(action: ScanAction, prev: ScanState, result: ScanState): ScanEffect? = when {
    !prev.isScanning && result.isScanning -> ScanEffect.StartScan
    prev.isScanning && !result.isScanning -> ScanEffect.StopScan
    else -> null
}

/**
 * 같은 id 면 제자리 교체(순서 유지, 실시간 RSSI 갱신), 없으면 말미 추가.
 * serviceUuids 만은 교체가 아니라 union 병합한다 — 같은 기기의 ADV/SCAN_RSP 패킷이 UUID 를
 * 나눠 실어 새 패킷에 UUID 가 없을 수 있는데, 덮으면 서비스 UUID 필터가 깜빡인다. 한 번 관측한
 * UUID 는 세션 동안 유지(기기가 stale 로 목록에서 빠지면 함께 사라짐).
 */
private fun upsertDevice(
    devices: List<DiscoveredDevice>,
    device: DiscoveredDevice,
): List<DiscoveredDevice> {
    val index = devices.indexOfFirst { it.id == device.id }
    return if (index >= 0) {
        val merged = device.copy(
            serviceUuids = (devices[index].serviceUuids + device.serviceUuids).distinct(),
        )
        devices.toMutableList().also { it[index] = merged }
    } else {
        devices + device
    }
}
