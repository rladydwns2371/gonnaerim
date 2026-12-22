package com.gonnaerim.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.ui.screens.HomeScreen
import com.gonnaerim.app.ui.screens.OnboardingScreen
import com.gonnaerim.app.ui.screens.PlanScreen
import com.gonnaerim.app.ui.screens.SettingsScreen
import com.gonnaerim.app.ui.screens.TripScreen
import kotlinx.coroutines.launch

fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

private enum class Screen { HOME, SETTINGS }

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    var screen by rememberSaveable { mutableStateOf(Screen.HOME) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var permissionProblem by remember { mutableStateOf<String?>(null) }

    // 출발 직전 권한 확인 → 없으면 요청 → 허용되면 시작
    var pendingStart by remember { mutableStateOf(false) }
    fun tryStart() {
        scope.launch {
            if (vm.startTrip(vm.currentAlerts())) screen = Screen.HOME
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!pendingStart) return@rememberLauncherForActivityResult
        pendingStart = false
        when {
            !context.hasLocationPermission() -> permissionProblem = "위치 권한이 있어야 내릴 곳까지의 진행 상황을 알 수 있어요. 위치는 이동 중에만, 이 기기 안에서만 쓰여요."
            else -> {
                if (!context.hasNotificationPermission()) permissionProblem = "알림 권한이 꺼져 있으면 내릴 때 알림이 오지 않아요. 설정에서 알림을 허용해 주세요."
                tryStart()
            }
        }
    }
    fun requestStart() {
        val needed = buildList {
            if (!context.hasLocationPermission()) { add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION) }
            if (Build.VERSION.SDK_INT >= 33 && !context.hasNotificationPermission()) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (needed.isEmpty()) tryStart() else { pendingStart = true; launcher.launch(needed.toTypedArray()) }
    }

    val s = settings
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        when {
            s == null -> Unit // DataStore 로딩(수 ms)
            !s.onboardingDone -> OnboardingScreen(onDone = { vm.finishOnboarding() })
            else -> {
                val target = when {
                    trip != null -> "trip"
                    screen == Screen.SETTINGS -> "settings"
                    draft != null -> "plan"
                    else -> "home"
                }
                AnimatedContent(target, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { t ->
                    when (t) {
                        "trip" -> trip?.let { st ->
                            val net by vm.network.collectAsStateWithLifecycle()
                            TripScreen(st, lineColorOf = { id -> lineColor(net?.lines?.get(id)?.color) }, onStop = { vm.stopTrip() }, onAnchor = vm::anchorAt,
                                onOpenMap = {
                                    com.gonnaerim.app.metrics.Telemetry.log(com.gonnaerim.app.domain.metrics.AppEvent.MapOpen(com.gonnaerim.app.domain.metrics.MapSource.TRIP_SCREEN))
                                    com.gonnaerim.app.MapLinkActivity.openMap(context, st.currentPoint, if (st.currentIsEstimate) "추정 위치" else "현재 위치") })
                        }
                        "settings" -> {
                            BackHandler { screen = Screen.HOME }
                            SettingsScreen(vm, s, onBack = { screen = Screen.HOME })
                        }
                        "plan" -> {
                            BackHandler { vm.clearDraft() }
                            PlanScreen(vm, s.alerts, onBack = vm::clearDraft, onStart = ::requestStart)
                        }
                        else -> HomeScreen(vm, onOpenSettings = { screen = Screen.SETTINGS }, onQuickStart = ::requestStart)
                    }
                }
            }
        }
    }

    permissionProblem?.let { msg ->
        AlertDialog(
            onDismissRequest = { permissionProblem = null },
            title = { Text("권한이 필요해요") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { permissionProblem = null; context.openAppSettings() }) { Text("설정 열기") } },
            dismissButton = { TextButton(onClick = { permissionProblem = null }) { Text("닫기") } },
        )
    }
}
