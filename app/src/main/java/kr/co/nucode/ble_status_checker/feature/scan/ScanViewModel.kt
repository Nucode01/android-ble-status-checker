package kr.co.nucode.ble_status_checker.feature.scan

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kr.co.nucode.ble_status_checker.core.BleCentral
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.applyScanFilter

/**
 * 스캔 화면 ViewModel(D1, D2, D4). [BleCentral] 을 **생성자 주입**받아 fake 로 테스트 가능하게 한다.
 * (viewModel() 팩토리 배선은 app wave.)
 *
 * - [send] 가 순수 [reduceScan] 로 상태를 갱신하고 [scanEffect] 를 실제 Core 호출로 실행한다.
 * - [filteredDevices] 는 상태 필드가 아니라 [applyScanFilter] 파생 노출(D2).
 * - [onCleared] 에서 stopScan + 콜백 null(D4). central.dispose() 는 하지 않는다 — 공유 소유물(B1).
 */
class ScanViewModel(
    private val central: BleCentral,
) : ViewModel() {

    private val _state = MutableStateFlow(ScanState(adapterState = central.currentAdapterState()))
    val state: StateFlow<ScanState> = _state.asStateFlow()

    /** state.devices 에 현재 filter 를 적용한 파생 스트림(D2). */
    val filteredDevices: StateFlow<List<DiscoveredDevice>> = _state
        .map { applyScanFilter(it.devices, it.filter) }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    init {
        // 바인더-스레드 콜백은 Core 가 dispatcher 로 마샬링한 뒤 여기로 온다(D5) → send 로 리듀서 배선.
        central.onDeviceDiscovered = { device -> send(ScanAction.DeviceDiscovered(device)) }
        central.onAdapterStateChanged = { state -> send(ScanAction.AdapterStateChanged(state)) }
        central.start()
    }

    fun send(action: ScanAction) {
        val prev = _state.value
        val next = reduceScan(prev, action)
        _state.value = next
        when (scanEffect(action, prev, next)) {
            ScanEffect.StartScan -> central.startScan()
            ScanEffect.StopScan -> central.stopScan()
            null -> Unit
        }
    }

    override fun onCleared() {
        // central 은 Activity 스코프 BleAppContainer 소유물 — nav 스코프인 이 VM 이 dispose 하면
        // scope.cancel() 로 공유 central 이 비가역 파괴된다(B1). dispose 는 소유자(container)가 한다.
        // 여기서는 스캔만 멈추고 자기 콜백만 떼어낸다.
        central.stopScan()
        central.onDeviceDiscovered = null
        central.onAdapterStateChanged = null
    }
}
