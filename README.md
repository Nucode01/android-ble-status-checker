# BLE Status Checker

BLE 경험이 없는 안드로이드 개발자를 위한 학습용 데모. BLE 기기 스캔과 연결/해제를 구현할 때 필요한 것들을 동작하는 코드로 정리했다. 데이터 송수신은 하지 않는다. characteristic 선택, TX/RX, 백그라운드 스캔, 서비스 디스커버리는 범위 밖.

## 실행

Android 7.0(API 24) 이상 실기기가 필요하다. 에뮬레이터는 BLE 라디오가 없어서 스캔이 안 된다.

```bash
./gradlew assembleDebug
```

`app/build/outputs/apk/debug/app-debug.apk` 를 설치하고 실행한다. 권한이나 블루투스 설정이 부족하면 상단 배너가 안내한다. Scan → 기기 탭 → Connect 순서로 써보면 된다. 연결이 "GATT error 133"으로 실패할 수 있는데, Android BLE에서 제일 흔한 실패이고 앱이 1회 재시도한다. 아래 3번 항목 참고.

<p>
  <img src="screenshots/scan.png" width="300" alt="스캔 화면 — 기기 목록과 RSSI">
  <img src="screenshots/device-detail.png" width="300" alt="기기 상세 화면 — 연결됨, 실시간 RSSI 와 협상 PHY">
</p>

## BLE 용어

이 문서와 코드에 나오는 것만 정리했다. 이 정도면 아래 구현을 따라가는 데 충분하다.

- **central / peripheral** — BLE 의 두 역할. peripheral(센서, 비콘 등)이 자신을 알리고, central 이 찾아서 연결한다. 폰 앱은 보통 central 이고 이 앱도 그렇다.
- **광고(advertising)** — peripheral 이 연결 없이 주기적으로 뿌리는 짧은 패킷. 기기 이름, 서비스 UUID 같은 소량 정보가 실린다. 코드의 `scanRecord` 가 이 패킷의 내용이다.
- **스캔** — 광고 패킷을 수신하는 것. 연결이 아니다. 스캔만으로 이름·RSSI·서비스 UUID 를 얻는다.
- **GATT** — 연결한 뒤 데이터를 주고받는 프로토콜. `connectGatt()` 로 연결하면 `BluetoothGatt` 핸들을 얻고, 이후 읽기/쓰기 요청은 전부 이 핸들로 나간다. 이 앱은 `BluetoothGatt` 핸들로 RSSI 만 읽는다.
- **서비스 UUID** — 기기가 제공하는 기능의 식별자(예: `180D` = Heart Rate). 광고에 실리기도 한다. 이 앱의 UUID 필터는 광고에 실린 것만 본다.
- **RSSI** — 수신 신호 세기(dBm). 음수이고 0에 가까울수록 강하다. 대략적인 거리 감으로 쓴다.
- **MAC 주소** — 기기 주소. 많은 기기가 추적 방지를 위해 주기적으로 랜덤 변경하므로, 앱 세션을 넘겨 저장·재사용하면 안 된다.
- **PHY** — 전파를 실어 보내는 물리 계층 방식(1M/2M/Coded). 2M 은 고속, Coded 는 장거리. 심화 단계(4번)에서만 쓴다.

## 구현 순서

권한 → 스캔 → 연결 → 연결 후 읽기 → 정리 순서로 정리했다. 앞 단계가 안 되면 뒷 단계도 안 된다. 각 단계에서 부딪히는 문제와 해당 코드 링크를 같이 적었다. 아래 코드 조각은 실제 코드에서 핵심만 남기고 단순화한 발췌다. 경합 처리와 가드 전부는 링크한 파일에 있다.

### 0. 전제: 리듀서 구조

`ScanCallback`/`BluetoothGattCallback` 은 메인 스레드가 아닌 임의의 시스템 스레드(바인더 스레드)에서, 순서 보장 없이 온다. 중복으로 오기도 하고 아예 안 오기도 한다. 콜백에서 상태를 직접 고치면 레이스나 "이미 끊긴 연결에 늦게 도착한 콜백" 문제를 피하기 어렵다.

그래서 이 프로젝트는 화면마다 순수 리듀서를 두고 상태 변경을 `reduce(state, action)` 으로만 한다. `when` 에 없는 (상태, 액션) 조합은 무시된다.

```kotlin
// ScanReducer.kt — 스캔 정지 후 늦게 도착한 스캔 결과는 상태를 그대로 반환해서 버린다.
is ScanAction.DeviceDiscovered ->
    if (!state.isScanning) state // 늦게 온 콜백 → 무시
    else state.copy(devices = upsertDevice(state.devices, action.device))
```

Connecting 중에 온 RssiUpdated 를 버리는 규칙도 같은 방식으로 코드에 드러난다. [`ConnectionReducer.kt`][connreducer] 상단 주석에 상태×액션 전이표가 있다. 리듀서가 순수 함수라 실기기 없이 JVM 테스트로 검증할 수 있다([`ConnectionReducerTest.kt`][conntest], [`ScanReducerTest.kt`][scantest]).

```
core/     android.bluetooth 래핑. 함정 처리는 대부분 여기
domain/   순수 Kotlin 모델·정책. 전부 단위 테스트
feature/  화면 단위 State + Action + Reducer + ViewModel
```

### 1. 권한과 어댑터 상태

API 31 기준으로 권한 체계가 갈린다.

- 31 이상: `BLUETOOTH_SCAN`(`neverForLocation`) + `BLUETOOTH_CONNECT`
- 30 이하: `BLUETOOTH`/`BLUETOOTH_ADMIN`(`maxSdkVersion=30`) + `ACCESS_FINE_LOCATION`

매니페스트([`AndroidManifest.xml`][manifest])와 런타임 요청 둘 다 `SDK_INT` 분기가 필요하다. 분기는 [`BlePermissions.kt`][perms] 한 곳에 모아서 매니페스트, 요청, 배너가 어긋나지 않게 했다.

주의할 것: API 30 이하는 위치 권한이 있어도 위치 서비스(GPS)가 꺼져 있으면 스캔 결과가 0건이다. 에러도 안 난다.

결국 "지금 스캔 가능한가"는 어댑터 존재, 권한, 위치 서비스, on/off 브로드캐스트 네 가지를 합성해야 나온다([`AdapterStatePolicy.kt`][policy]). 어댑터 on/off 변화는 콜백이 아니라 브로드캐스트로 온다.

```kotlin
// 어댑터 on/off 감시 — iOS 의 didUpdateState 같은 단일 콜백이 없어서 직접 조립한다.
context.registerReceiver(
    object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) {
            if (i?.action == BluetoothAdapter.ACTION_STATE_CHANGED) { /* 상태 재합성 → 배너 갱신 */ }
        }
    },
    IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED),
)
```

상태별로 설정 화면을 안내하는 배너는 [`AdapterStatusBanner.kt`][banner], 런타임 요청 배선은 [`MainActivity.kt`][main].

### 2. 스캔

`startScan` 자체는 짧다. `SCAN_MODE_LOW_LATENCY` + `CALLBACK_TYPE_ALL_MATCHES` + `reportDelay(0)`. 나머지는 콜백 처리다([`AndroidBleCentral.kt`][central]).

등장 객체: `BluetoothManager` → `BluetoothAdapter` → `BluetoothLeScanner`, 그리고 결과를 받는 `ScanCallback`.

```kotlin
val manager = context.getSystemService(Context.BLUETOOTH_SERVICE) as BluetoothManager
val adapter = manager.adapter             // null 이면 BLE 미지원 기기
val scanner = adapter?.bluetoothLeScanner // 어댑터가 꺼져 있으면 null

val scanCallback = object : ScanCallback() {
    override fun onScanResult(callbackType: Int, result: ScanResult) {
        if (result.rssi == 127) return // "RSSI 없음" sentinel
        val discovered = DiscoveredDevice(
            id = result.device.address,
            displayName = result.scanRecord?.deviceName, // device.name 안 씀
            rssi = result.rssi,
            lastSeen = System.currentTimeMillis(),
        )
        scope.launch { onDeviceDiscovered?.invoke(discovered) } // 메인 스레드로 넘김
    }

    override fun onScanFailed(errorCode: Int) { /* 스로틀 등 — 침묵시키지 말고 화면에 표면화 */ }
}

val settings = ScanSettings.Builder()
    .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
    .setCallbackType(ScanSettings.CALLBACK_TYPE_ALL_MATCHES)
    .setReportDelay(0) // 배칭 없음 — 매 광고마다 즉시 콜백
    .build()
scanner.startScan(null, settings, scanCallback) // 필터 null = 모든 광고 수신
scanner.stopScan(scanCallback)                  // 정지는 시작 때 준 같은 콜백 인스턴스로
```

- 콜백은 시스템의 작업 스레드에서 온다. 상태에 반영하기 전에 메인 스레드로 넘겨서 처리한다(위의 `scope.launch`). UI 상태는 메인 스레드만 만지게 한다는 원칙이다.
- RSSI 127은 "값 없음" sentinel이다. 걸러야 한다.
- 이름은 `scanRecord.deviceName` 을 쓴다. `device.name` 은 CONNECT 권한과 바인더 왕복이 필요하고 연결 전엔 null인 경우가 많다.
- 스캔 스로틀링: 30초에 5회 넘게 `startScan` 하면 무시되거나 `SCAN_FAILED_SCANNING_TOO_FREQUENTLY`(6) 로 실패한다. 스캔은 켠 채 유지하고 화면 이탈 시 정지하는 패턴으로 간다. [`ScanReducer.kt`][scanreducer] 는 게이트가 false→true 로 바뀔 때만 StartScan effect 를 내기 때문에 재발사 자체가 안 나온다. 그래도 실패하면 `onScanFailed` 코드를 화면에 띄우고, 자동 재시작은 하지 않는다.

### 3. 연결

[`AndroidBleDeviceConnection.kt`][conn].

등장 객체: 스캔 결과의 `result.device`(`BluetoothDevice`)로 연결을 시작하고, `BluetoothGattCallback` 으로 결과를 받고, 반환된 `BluetoothGatt` 핸들로 이후 모든 요청을 보낸다.

```kotlin
val gattCallback = object : BluetoothGattCallback() {
    // 연결 성공·실패·해제가 전부 이 하나의 콜백으로 온다.
    override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
        if (status != BluetoothGatt.GATT_SUCCESS) { // 133(GATT_ERROR) 이 여기로 온다
            gatt?.close() // 실패한 GATT 도 반드시 close — 누락하면 클라이언트 인터페이스 누수
            onFailedToConnect?.invoke("GATT error $status")
            return
        }
        when (newState) {
            BluetoothProfile.STATE_CONNECTED -> { /* 성공 확정 */ }
            BluetoothProfile.STATE_DISCONNECTED -> { gatt?.close() /* + 끊김 통지 */ }
        }
    }
    // 연결 후 읽기 응답(onReadRemoteRssi, onPhyRead)도 이 콜백으로 온다 — 4번 참고.
}

// 반환된 핸들로 disconnect(), readRemoteRssi() 등 이후 요청을 보낸다.
val gatt: BluetoothGatt? = device.connectGatt( // null 반환 가능(어댑터 off 등) — 링크 파일의 실패 처리 참고
    context, /* autoConnect = */ false, gattCallback, BluetoothDevice.TRANSPORT_LE,
)
```

- `TRANSPORT_LE` 를 안 주면 듀얼모드 기기에서 클래식 블루투스로 붙으려다 실패할 수 있다. `autoConnect` 는 false.
- 타임아웃은 직접 건다(여기선 10초). 콜백이 안 오는 경우가 실제로 있다. 타임아웃과 콜백이 경합하므로 결과 확정은 CAS로 1회만 한다.
- Status 133: `status != GATT_SUCCESS` 면 `gatt.close()` 하고 실패를 통지한다. 재시도는 리듀서가 결정하고([`ConnectionReducer.kt`][connreducer], 2회 캡) 재시도할 땐 새 인스턴스를 만든다([`DeviceDetailViewModel.kt`][detailvm]). 실패한 GATT 객체는 재사용하지 않는다.
- `gatt.close()` 는 해제, 실패, 타임아웃 모든 경로에서 부른다. 누락이 쌓이면 GATT 클라이언트 인터페이스(개수 제한 있음)가 고갈돼 이후 연결이 계속 실패한다. STATE_DISCONNECTED 콜백 자체가 유실될 때를 대비한 10초 워치독도 있다.

### 4. 연결 후 읽기 (RSSI 폴링)

GATT 오퍼레이션에는 내부 큐가 없고 outstanding 슬롯이 1개다. `readRemoteRssi()` 와 `readPhy()` 를 동시에 보내면 콜백이 유실되거나 GATT_ERROR가 난다.

[`AndroidBleDeviceConnection.kt`][conn] 의 폴링 코루틴이 이걸 직렬화한다. 한 코루틴에서 `readPhy()` 1회, 이후 `readRemoteRssi()` 루프. 각 커맨드는 `CompletableDeferred` 로 콜백을 기다린 뒤 다음을 보낸다.

```kotlin
// 폴링 코루틴 — 커맨드 하나를 보내고, 그 콜백이 도착한 뒤에만 다음 커맨드를 보낸다.
while (isActive) {
    val deferred = CompletableDeferred<Pair<Int, Int>>()
    rssiDeferred = deferred
    if (!gatt.readRemoteRssi()) break
    val result = withTimeoutOrNull(5_000) { deferred.await() } // 콜백 대기
    if (result != null) { /* status == GATT_SUCCESS 이고 rssi != 127 이면 반영 */ }
    delay(100)
}

// GATT 콜백 — 대기 중인 deferred 를 완료시켜 루프를 깨운다.
override fun onReadRemoteRssi(g: BluetoothGatt, rssi: Int, status: Int) {
    rssiDeferred?.complete(rssi to status)
}
```

폴링 stop/restart 시 늦게 오는 콜백은 세대 토큰 비교로 버린다. 읽기/쓰기가 많은 앱이라면 이 패턴을 커맨드 큐로 일반화하면 된다.

스캔+연결 데모 범위에서는 벗어나지만 이 문제를 보여주려고 폴링을 남겨뒀다. PHY 선택(1M/2M/Coded, Android 8.0+)도 이 단계에 있다.

### 5. 정리

- 포그라운드 전용: 화면 이탈(ON_STOP) 시 스캔은 정지. 연결 화면은 연결을 유지하고 폴링만 멈췄다가 복귀 시 재개한다.
- 소유권: 스캔 자원은 Activity 스코프 컨테이너가 소유하고([`MainActivity.kt`][main]), 연결 인스턴스는 [`DeviceDetailViewModel.kt`][detailvm] 이 단독 소유한다. `onCleared` 순서는 폴링 정지 → disconnect → close(콜백에서).
- MAC 주소는 세션 한정이다(BLE 4.2+ 랜덤화). 저장해뒀다 재사용하면 안 된다. 이 앱은 MAC을 어디에도 영속하지 않는다.

## 참고

RSSI(dBm)는 0에 가까울수록 강하다. 화면 표시 기준은 아래와 같고, 색약 대응으로 색과 텍스트를 같이 쓴다.

| 구간 | 세기 | 표시 색 |
|------|------|---------|
| −30 ~ −60 dBm | 강함 | ok (초록) |
| −61 ~ −80 dBm | 중간 | warn (노랑) |
| −81 dBm 이하 | 약함 | error (빨강) |

```bash
./gradlew assembleDebug      # 디버그 APK
./gradlew testDebugUnitTest  # 리듀서 전이, 늦게 온 콜백 무시 등
```

스캔/연결/RSSI의 실제 동작 확인은 실기기에서만 가능하다. 리듀서와 domain은 순수 함수라 BLE 없이 로컬 테스트로 돈다.

## 이 구조의 한계

포그라운드 전용 화면 2개를 전제로 짠 코드다. 아래 두 가지는 다른 앱에 그대로 옮기면 틀린다.

**스캔 결과를 보는 곳이 하나라고 가정한다.** Core 가 결과를 콜백 프로퍼티(`onDeviceDiscovered`) 하나로 넘기기 때문에, 두 화면이 동시에 구독하면 나중에 대입한 쪽이 앞의 것을 조용히 덮는다. 여러 곳에서 봐야 하면 `SharedFlow` 나 `shareIn` 한 `callbackFlow` 로 바꿔야 한다.

**연결이 화면 수명에 묶여 있다.** 연결 인스턴스를 상세 화면 ViewModel 이 소유하므로 화면을 벗어나면 끊긴다. 이 앱은 그게 의도한 동작이다. 반대로 웨어러블이나 센서처럼 연결을 계속 유지해야 하는 앱이라면 프로세스 스코프 세션 홀더와 `connectedDevice` 타입 포그라운드 서비스가 필요하고, 이 구조를 그대로 쓰면 안 된다.

## 라이선스

MIT — [LICENSE](LICENSE) 참고.

Copyright (c) 2026 NUCODE. 작성: Jay Kim([@pdev-jay](https://github.com/pdev-jay)).

[scanreducer]: app/src/main/java/kr/co/nucode/ble_status_checker/feature/scan/ScanReducer.kt
[central]: app/src/main/java/kr/co/nucode/ble_status_checker/core/AndroidBleCentral.kt
[conn]: app/src/main/java/kr/co/nucode/ble_status_checker/core/AndroidBleDeviceConnection.kt
[connreducer]: app/src/main/java/kr/co/nucode/ble_status_checker/feature/devicedetail/ConnectionReducer.kt
[detailvm]: app/src/main/java/kr/co/nucode/ble_status_checker/feature/devicedetail/DeviceDetailViewModel.kt
[policy]: app/src/main/java/kr/co/nucode/ble_status_checker/domain/AdapterStatePolicy.kt
[perms]: app/src/main/java/kr/co/nucode/ble_status_checker/domain/BlePermissions.kt
[banner]: app/src/main/java/kr/co/nucode/ble_status_checker/feature/scan/AdapterStatusBanner.kt
[manifest]: app/src/main/AndroidManifest.xml
[main]: app/src/main/java/kr/co/nucode/ble_status_checker/MainActivity.kt
[conntest]: app/src/test/java/kr/co/nucode/ble_status_checker/feature/devicedetail/ConnectionReducerTest.kt
[scantest]: app/src/test/java/kr/co/nucode/ble_status_checker/feature/scan/ScanReducerTest.kt
