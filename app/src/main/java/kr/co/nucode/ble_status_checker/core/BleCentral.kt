package kr.co.nucode.ble_status_checker.core

import android.bluetooth.BluetoothDevice
import kr.co.nucode.ble_status_checker.domain.BluetoothAdapterState
import kr.co.nucode.ble_status_checker.domain.DiscoveredDevice

/**
 * BLE 스캔 + 어댑터/위치 서비스 상태 소스. UI 비의존.
 * ViewModel 은 이 인터페이스에만 의존하고 [AndroidBleCentral] 구현을 주입받는다.
 *
 * 연결 진입점은 여기 없음 — 연결은 [BleDeviceConnection] 로 단일화.
 * 콜백은 구현에서 주입된 dispatcher(기본 메인 스레드)로 넘겨진 뒤 호출된다.
 */
interface BleCentral {
    var onAdapterStateChanged: ((BluetoothAdapterState) -> Unit)?
    var onDeviceDiscovered: ((DiscoveredDevice) -> Unit)?

    /** 스캔 실패 콜백. ScanCallback.SCAN_FAILED_* 코드 전달 — 스로틀 등 실패를 침묵시키지 않는다. */
    var onScanFailed: ((Int) -> Unit)?

    fun startScan()
    fun stopScan()
    fun currentAdapterState(): BluetoothAdapterState

    /** nav 조회용: MAC -> device. 스캔 캐시 우선, 없으면 adapter.getRemoteDevice fallback. */
    fun deviceFor(mac: String): BluetoothDevice?

    /** 어댑터/위치 브로드캐스트 등록. */
    fun start()

    /** 언레지스터 + 콜백 정리. */
    fun dispose()
}
