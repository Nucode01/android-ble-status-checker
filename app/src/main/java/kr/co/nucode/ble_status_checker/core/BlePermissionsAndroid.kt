package kr.co.nucode.ble_status_checker.core

import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import kr.co.nucode.ble_status_checker.domain.requiredBlePermissions

/**
 * Context 가 필요한 권한 보유 검사. SDK 분기 단일 소스인 domain [requiredBlePermissions] 재사용.
 * MainActivity / AndroidBleCentral / Banner 가 전부 이 함수를 참조한다.
 *
 * 이 오버로드를 core 에 두는 이유: domain(BlePermissions.kt)의 Android Context 비의존을 유지하기 위해서다.
 */
fun hasBlePermissions(context: Context, sdkInt: Int): Boolean =
    requiredBlePermissions(sdkInt).all { permission ->
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED
    }
