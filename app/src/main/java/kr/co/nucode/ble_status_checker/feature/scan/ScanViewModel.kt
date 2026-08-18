package kr.co.nucode.ble_status_checker.feature.scan

import androidx.lifecycle.ViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kr.co.nucode.ble_status_checker.core.BleCentral
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice
import kr.co.nucode.ble_status_checker.domain.applyScanFilter

/**
 * 스캔 화면 ViewModel. [BleCentral] 을 **생성자 주입**받아 fake 로 테스트 가능하게 한다.
 * (viewModel() 팩토리 배선은 app wave.)
 *
 * - [send] 가 순수 [reduceScan] 로 상태를 갱신하고 [scanEffect] 를 실제 Core 호출로 실행한다.
 * - [filteredDevices] 는 상태 필드가 아니라 [applyScanFilter] 파생. staleness 는 시간 함수라
 *   상태만으로는 갱신되지 않으므로 `nowMillis` 를 인자로 받고, 호출부(Composable)가 주기적으로
 *   재평가한다(iOS ScanViewModel.filteredDevices(now:) 이식).
 * - [onCleared] 에서 stopScan + 콜백 null. central.dispose() 는 하지 않는다 — 공유 소유물.
 */
class ScanViewModel(
    private val central: BleCentral,
) : ViewModel() {

    private val _state = MutableStateFlow(ScanState(adapterState = central.currentAdapterState()))
    val state: StateFlow<ScanState> = _state.asStateFlow()

    /**
     * state.devices 에 현재 filter + staleness 를 적용한 파생 목록.
     * [nowMillis] 기준으로 stale 을 재평가한다 — 시간이 흐르면 결과가 바뀌므로 호출부가 틱으로 갱신.
     */
    fun filteredDevices(nowMillis: Long): List<DiscoveredDevice> =
        applyScanFilter(_state.value.devices, _state.value.filter, nowMillis)

    init {
        // 바인더-스레드 콜백은 Core 가 dispatcher(메인)로 넘긴 뒤 여기로 온다 → send 로 리듀서 배선.
        central.onDeviceDiscovered = { device -> send(ScanAction.DeviceDiscovered(device)) }
        central.onAdapterStateChanged = { state -> send(ScanAction.AdapterStateChanged(state)) }
        central.onScanFailed = { errorCode -> send(ScanAction.ScanFailed(errorCode)) }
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
        // scope.cancel() 로 공유 central 이 비가역 파괴된다. dispose 는 소유자(container)가 한다.
        // 여기서는 스캔만 멈추고 자기 콜백만 떼어낸다.
        central.stopScan()
        central.onDeviceDiscovered = null
        central.onAdapterStateChanged = null
        central.onScanFailed = null
    }
}
