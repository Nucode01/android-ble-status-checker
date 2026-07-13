# BLE Status Checker

BLE 기기를 **스캔·필터·연결하고 실시간 RSSI를 모니터링**하는 Android 진단 도구. 데이터 송수신은 하지 않는다. 펌웨어·임베디드 개발자를 위한 계측 도구(instrument)이지 소비자 앱이 아니다.

## 기능

**있음**
- BLE 스캔 (포그라운드 전용 — 화면이 보일 때만 스캔, 이탈 시 즉시 정지)
- 필터: 이름 포함 / 최소 RSSI / connectable-only / 광고 서비스 UUID
- 이름·MAC 검색
- 연결 / 해제
- 실시간 RSSI 폴링
- 연결 PHY 선택 (1M / 2M / Coded, Android 8.0+) 및 협상된 PHY 표시

**없음** (의도적 제외)
- characteristic 선택, 데이터 송수신(TX/RX)
- 백그라운드 스캔
- 서비스 디스커버리 (RSSI만 필요하므로 수행하지 않음)

## 화면

**Scan → DeviceDetail** 2개 화면.

| Scan | DeviceDetail |
|------|--------------|
| 주변 BLE 기기 목록, 필터·검색, 실시간 RSSI | 연결 상태, 실시간 RSSI, PHY 선택/표시 |

<!-- TODO: 실기기 빌드 후 스크린샷 2장 추가 (docs/) -->

## RSSI 읽는 법

RSSI(dBm)는 신호 세기다. 값이 클수록(0에 가까울수록) 강하다.

| 구간 | 세기 | 표시 색 |
|------|------|---------|
| −30 ~ −60 dBm | 강함 | ok (초록) |
| −61 ~ −80 dBm | 중간 | warn (노랑) |
| −81 dBm 이하 | 약함 | error (빨강) |

색만으로 판단하지 않도록 상태는 색 + 텍스트를 함께 표시한다.

## 요구사항

- **Android 7.0 (API 24) 이상**
- **BLE 실기기 필요** — 에뮬레이터는 BLE 라디오가 없어 스캔·연결·RSSI를 확인할 수 없다.
- 권한: 블루투스 스캔/연결 권한. **Android 11 (API 30) 이하는 위치 권한 + 위치 서비스(GPS) ON이 있어야 스캔 결과가 나온다** — 앱이 배너로 안내한다.
- 다크 테마 전용.

## 빌드

```bash
./gradlew assembleDebug      # 디버그 APK 빌드
./gradlew testDebugUnitTest  # 단위 테스트 (리듀서 전이 등)
```

빌드된 APK를 실기기에 설치해 실행한다.

## 문서

- [`CLAUDE.md`](CLAUDE.md) — 아키텍처·구현 규약·Android BLE 함정 대응 (기여자용)
- [`docs/design-scope.md`](docs/design-scope.md) — 디자인 스펙 / RSSI 임계값
- [`docs/implementation-plan-draft-android.md`](docs/implementation-plan-draft-android.md) — 구현 계획 초안
