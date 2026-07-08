package kr.co.nucode.ble_status_checker.domain

import android.Manifest

/**
 * SDK 분기 단일 소스(D2). 런타임 권한 요청 대상 목록.
 *  - sdkInt >= 31 : BLUETOOTH_SCAN + BLUETOOTH_CONNECT
 *  - sdkInt <= 30 : ACCESS_FINE_LOCATION (BLE 스캔 게이트 전용)
 *
 * Context 가 필요한 hasBlePermissions 는 core/app unit 에서 제공한다.
 */
fun requiredBlePermissions(sdkInt: Int): List<String> =
    if (sdkInt >= 31) {
        listOf(
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_CONNECT,
        )
    } else {
        listOf(Manifest.permission.ACCESS_FINE_LOCATION)
    }
