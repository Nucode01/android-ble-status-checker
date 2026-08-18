package kr.co.nucode.ble_status_checker

import android.bluetooth.BluetoothDevice
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import kr.co.nucode.ble_status_checker.core.AndroidBleCentral
import kr.co.nucode.ble_status_checker.core.AndroidBleDeviceConnection
import kr.co.nucode.ble_status_checker.core.BleCentral
import kr.co.nucode.ble_status_checker.core.BleDeviceConnection
import kr.co.nucode.ble_status_checker.domain.requiredBlePermissions
import kr.co.nucode.ble_status_checker.feature.devicedetail.DeviceDetailScreen
import kr.co.nucode.ble_status_checker.feature.devicedetail.DeviceDetailViewModel
import kr.co.nucode.ble_status_checker.feature.scan.ScanListScreen
import kr.co.nucode.ble_status_checker.feature.scan.ScanViewModel
import kr.co.nucode.ble_status_checker.ui.theme.Ble_status_checkerTheme

/**
 * 앱 진입점 + 최종 배선.
 * - [BleAppContainer] 로 단일 [BleCentral] + connectionFactory 를 Activity 스코프로 소유
 *   (구성 변경 생존, 종료 시 dispose).
 * - NavHost: scan → deviceDetail/{mac}?name={name}. MAC 캐시 조회 + 이름 캐시 전달.
 * - 런타임 권한 런처 + onResume 권한 재검증.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            Ble_status_checkerTheme {
                Surface(modifier = Modifier.fillMaxSize()) {
                    BleApp()
                }
            }
        }
    }
}

/**
 * 단일 공유 [BleCentral] + 연결 팩토리 소유자. Activity 스코프 ViewModel 로 두어 구성 변경에 생존하고
 * 앱 종료 시 [onCleared] 에서 dispose 된다. central 의 생명주기(dispose)는 이 컨테이너가 단독 소유 —
 * nav 스코프의 ScanViewModel 은 stopScan/콜백 해제만 하고 공유 central 을 dispose 하지 않는다.
 *
 * 스캔 시작/정지와 콜백 배선은 ScanViewModel 담당. MainActivity 는 권한 결과/onResume 에서
 * central.start() 를 다시 불러 어댑터 상태만 재통지한다(start 는 idempotent — 중복 호출 무해).
 */
class BleAppContainer(context: Context) : ViewModel() {
    private val appContext = context.applicationContext

    val central: BleCentral = AndroidBleCentral(appContext)

    val connectionFactory: (BluetoothDevice) -> BleDeviceConnection = { device ->
        AndroidBleDeviceConnection(device, appContext)
    }

    override fun onCleared() {
        central.dispose()
    }
}

private const val ROUTE_SCAN = "scan"
private const val ARG_MAC = "mac"
private const val ARG_NAME = "name"
private const val ROUTE_DETAIL = "deviceDetail/{$ARG_MAC}?$ARG_NAME={$ARG_NAME}"

@Composable
private fun BleApp() {
    val appContext = LocalContext.current.applicationContext
    // Activity 스코프(구성 변경 생존, 종료 시 clear) — LocalViewModelStoreOwner 가 Activity.
    val container: BleAppContainer = viewModel(
        factory = viewModelFactory { initializer { BleAppContainer(appContext) } },
    )

    // 런타임 권한 런처. 결과 후 central.start() 재호출 → currentAdapterState() 재통지로
    // 어댑터 상태(unauthorized→on) 재합성이 ScanViewModel 리듀서로 전파된다.
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        container.central.start()
    }

    // onResume 권한 재검증 — 세션 중 설정에서 권한 회수/부여를 반영.
    // start() 는 idempotent(수신자 등록 가드) + currentAdapterState() 재통지.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, container) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) container.central.start()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val navController = rememberNavController()

    NavHost(navController = navController, startDestination = ROUTE_SCAN) {
        composable(ROUTE_SCAN) {
            val scanVm: ScanViewModel = viewModel(
                factory = viewModelFactory { initializer { ScanViewModel(container.central) } },
            )
            ScanListScreen(
                viewModel = scanVm,
                onDeviceClick = { mac ->
                    // 스캔 state 의 displayName 캐시를 함께 전달(DeviceDetail 은 재조회 안 함).
                    val name = scanVm.state.value.devices.firstOrNull { it.id == mac }?.displayName
                    navController.navigate(
                        "deviceDetail/${Uri.encode(mac)}?$ARG_NAME=${Uri.encode(name ?: "")}",
                    )
                },
                onRequestPermissions = {
                    permissionLauncher.launch(
                        requiredBlePermissions(Build.VERSION.SDK_INT).toTypedArray(),
                    )
                },
            )
        }

        composable(
            route = ROUTE_DETAIL,
            arguments = listOf(
                navArgument(ARG_MAC) { type = NavType.StringType },
                navArgument(ARG_NAME) {
                    type = NavType.StringType
                    nullable = true
                    defaultValue = null
                },
            ),
        ) { entry ->
            val mac = entry.arguments?.getString(ARG_MAC).orEmpty()
            val deviceName = entry.arguments?.getString(ARG_NAME)?.takeIf { it.isNotEmpty() }

            // MAC → BluetoothDevice: 스캔 캐시 우선, 없으면 adapter.getRemoteDevice fallback.
            val device = remember(mac) { container.central.deviceFor(mac) }

            if (device == null) {
                // getRemoteDevice 폴백까지 실패하는 건 사실상 잘못된 MAC 형식(빈 문자열 등)뿐 → 뒤로.
                LaunchedEffect(mac) { navController.popBackStack() }
            } else {
                val detailVm: DeviceDetailViewModel = viewModel(
                    factory = viewModelFactory {
                        initializer { DeviceDetailViewModel(device, container.connectionFactory) }
                    },
                )
                DeviceDetailScreen(
                    viewModel = detailVm,
                    deviceName = deviceName,
                    mac = mac,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
