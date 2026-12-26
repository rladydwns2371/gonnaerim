package com.gonnaerim.app.ui

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.MapLinkActivity
import com.gonnaerim.app.Shortcuts
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.MapSource
import com.gonnaerim.app.location.LocationSettings
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.location.hasPreciseLocation
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.ui.screens.HomeScreen
import com.gonnaerim.app.ui.screens.PlanScreen
import com.gonnaerim.app.ui.screens.RingScreen
import com.gonnaerim.app.ui.screens.SettingsScreen
import com.gonnaerim.app.ui.screens.TripScreen
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

private val LOCATION_PERMISSIONS = arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)

/** 권한 팝업의 결과를 받아 이어서 할 일 */
private enum class Ask { NONE, ORIGIN, START, SETTINGS }

/** 바로가기 등으로 들어온 "이 길로 출발" 요청(저장된 길 ID). */
val startRequests = MutableStateFlow<String?>(null)

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val ringing by vm.ringing.collectAsStateWithLifecycle()
    val startRequest by startRequests.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    // ---- 권한: 필요한 순간에 시스템 팝업으로. 설정 화면은 팝업이 더 이상 뜨지 않을 때만 안내한다. ----
    var ask by remember { mutableStateOf(Ask.NONE) }
    var start by remember { mutableStateOf<(suspend () -> Boolean)?>(null) }
    var locationDenied by remember { mutableStateOf(false) }
    var permissionTick by remember { mutableIntStateOf(0) }
    var askedForOrigin by rememberSaveable { mutableStateOf(false) }
    val locationGranted = remember(permissionTick) { context.hasLocationPermission() }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissionTick++; vm.refreshHere() }

    fun go() {
        val s = start ?: return
        start = null
        scope.launch { if (s()) showSettings = false }
    }
    val locationSwitch = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { go() }
    /** 휴대폰의 위치 기능이 꺼져 있으면 앱을 나가지 않고 켤 수 있는 시스템 팝업을 띄운다. */
    fun ensureLocationOn() {
        LocationSettings.check(context) { sender -> if (sender == null) go() else locationSwitch.launch(IntentSenderRequest.Builder(sender).build()) }
    }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        permissionTick++
        // 거부해도 출발한다: 소리·진동은 그대로 난다
        if (ask == Ask.START) { ask = Ask.NONE; ensureLocationOn() }
    }
    fun askNotificationsThenGo() {
        if (Build.VERSION.SDK_INT >= 33 && !context.hasNotificationPermission()) { ask = Ask.START; notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
        else ensureLocationOn()
    }
    val locationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        permissionTick++
        val why = ask
        ask = Ask.NONE
        val granted = context.hasLocationPermission()
        when (why) {
            Ask.ORIGIN -> if (granted) vm.locateOrigin()
            Ask.START -> if (granted) askNotificationsThenGo() else locationDenied = true
            Ask.SETTINGS -> if (!context.hasPreciseLocation() && !canAskAgain(activity)) context.openAppSettings()
            Ask.NONE -> Unit
        }
    }
    fun askLocation(why: Ask) { ask = why; locationLauncher.launch(LOCATION_PERMISSIONS) }
    fun requestStart(action: suspend () -> Boolean) {
        start = action
        // 대략적인 위치만 허용했다면 시스템이 '정확한 위치로 바꾸기' 팝업을 보여준다. 바꾸지 않아도 출발은 된다.
        if (!context.hasPreciseLocation()) askLocation(Ask.START) else askNotificationsThenGo()
    }

    // 목적지를 고른 순간이 위치가 처음 필요한 때다
    LaunchedEffect(draft != null) {
        if (draft != null && !context.hasLocationPermission() && !askedForOrigin) { askedForOrigin = true; askLocation(Ask.ORIGIN) }
    }
    LaunchedEffect(startRequest) {
        val id = startRequest ?: return@LaunchedEffect
        startRequests.value = null
        if (vm.trip.value != null) return@LaunchedEffect
        vm.findRoute(id)?.let { r -> requestStart { vm.startSaved(r) } }
    }

    val s = settings
    Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
        if (s != null) { // DataStore 로딩(수 ms)
            val target = when {
                showSettings -> "settings"
                trip != null -> "trip"
                draft != null -> "plan"
                else -> "home"
            }
            AnimatedContent(target, transitionSpec = { fadeIn() togetherWith fadeOut() }, label = "screen") { t ->
                when (t) {
                    "trip" -> trip?.let { st ->
                        val net by vm.network.collectAsStateWithLifecycle()
                        val notice = remember(permissionTick, st.plan) { tripNotice(context, st.plan) }
                        TripScreen(st, notice, lineColorOf = { id -> lineColor(net?.lines?.get(id)?.color) }, onStop = { vm.stopTrip() },
                            onAnchor = vm::anchorAt, onDeparted = vm::departed,
                            onOpenMap = {
                                Telemetry.log(AppEvent.MapOpen(MapSource.TRIP_SCREEN))
                                MapLinkActivity.openMap(context, st.currentPoint, if (st.currentIsEstimate) "추정 위치" else "현재 위치")
                            })
                    }
                    "settings" -> {
                        BackHandler { showSettings = false }
                        SettingsScreen(vm, s, onBack = { showSettings = false },
                            onAskLocation = { if (context.hasPreciseLocation()) context.openAppSettings() else askLocation(Ask.SETTINGS) },
                            onAskNotifications = { SystemChecks.openNotificationSettings(context) })
                    }
                    "plan" -> {
                        BackHandler { vm.clearDraft() }
                        PlanScreen(vm, s.alerts, locationGranted, onBack = vm::clearDraft,
                            onAskLocation = { if (canAskAgain(activity) || !askedForOrigin) askLocation(Ask.ORIGIN) else context.openAppSettings() },
                            onOpenSettings = { showSettings = true }, onStart = { requestStart { vm.startDraft() } })
                    }
                    else -> HomeScreen(vm, onOpenSettings = { showSettings = true },
                        onStart = { c -> requestStart { vm.startSaved(c.route) } },
                        onAddShortcut = { c -> Shortcuts.pin(context, c) })
                }
            }
        }
        ringing?.let { r -> RingScreen(r, trip?.plan?.stops?.getOrNull(r.stopIndex)?.name, onSilence = vm::silence, onNotYet = { vm.notYet(r.stopIndex) }) }
    }

    if (locationDenied) {
        val again = canAskAgain(activity)
        val plan = draft?.option?.plan?.takeIf { p -> (0 until p.stops.lastIndex).none { p.segmentIsFree(it) } }
        AlertDialog(
            onDismissRequest = { locationDenied = false },
            title = { Text("위치 없이는 내릴 때를 알 수 없어요") },
            text = {
                Text("위치는 이동 중에만, 이 휴대폰 안에서만 쓰여요." +
                    if (plan != null) "\n\n허용하지 않으려면 예상 시간으로 시계 앱 타이머를 맞출 수 있어요. 열차가 늦거나 빠르면 맞지 않을 수 있어요." else "")
            },
            confirmButton = {
                TextButton(onClick = { locationDenied = false; if (again) askLocation(Ask.START) else context.openAppSettings() }) { Text(if (again) "위치 허용하기" else "설정에서 허용하기") }
            },
            dismissButton = {
                if (plan != null) TextButton(onClick = { locationDenied = false; setTimer(context, plan) }) { Text("타이머로 받기") }
                else TextButton(onClick = { locationDenied = false }) { Text("닫기") }
            },
        )
    }
}

/** 거부한 뒤에도 시스템 팝업을 다시 띄울 수 있는지. */
private fun canAskAgain(activity: Activity?): Boolean =
    activity != null && ActivityCompat.shouldShowRequestPermissionRationale(activity, Manifest.permission.ACCESS_FINE_LOCATION)

/** 알림이 제 몫을 못 하게 만드는 상태를 이동 화면에서 한 줄로 알린다(가장 중요한 것 하나만). */
private fun tripNotice(context: Context, plan: TripPlan): String? {
    val c = SystemChecks.read(context)
    return when {
        c.approximateOnly -> "정확한 위치가 꺼져 있어 내릴 때를 잘 못 맞출 수 있어요. 설정에서 바꿀 수 있어요."
        c.alarmMuted && plan.alerts.alarmSound -> "휴대폰 알람 볼륨이 0이라 소리가 나지 않아요. 볼륨을 올려 주세요."
        !c.notifications -> "알림이 꺼져 있어 소리와 진동으로만 알려드려요."
        else -> null
    }
}

private fun setTimer(context: Context, plan: TripPlan) {
    // 추정이라 2분 일찍
    val seconds = (plan.totalSeconds - 120).toInt().coerceAtLeast(60)
    val i = Intent(AlarmClock.ACTION_SET_TIMER).putExtra(AlarmClock.EXTRA_LENGTH, seconds)
        .putExtra(AlarmClock.EXTRA_MESSAGE, "${plan.destination.name}에서 내리기").putExtra(AlarmClock.EXTRA_SKIP_UI, false)
    try { context.startActivity(i) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "시계 앱을 찾지 못했어요", Toast.LENGTH_SHORT).show()
    }
}
