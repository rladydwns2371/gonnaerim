package com.gonnaerim.app.ui

import com.gonnaerim.app.notify.TripFormat
import androidx.core.view.WindowCompat
import androidx.compose.runtime.DisposableEffect
import androidx.compose.foundation.isSystemInDarkTheme
import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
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
import com.gonnaerim.app.ui.theme.colors
import com.gonnaerim.app.MapLinkActivity
import com.gonnaerim.app.alarm.DailyAlarms
import com.gonnaerim.app.alarm.canStartByItself
import com.gonnaerim.app.alarm.hasBackgroundLocation
import com.gonnaerim.app.domain.SetupStep
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.MapSource
import com.gonnaerim.app.location.LOCATION_PERMISSIONS
import com.gonnaerim.app.location.LocationSettings
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.location.hasPreciseLocation
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.ui.screens.HomeScreen
import com.gonnaerim.app.ui.screens.AlarmEditScreen
import com.gonnaerim.app.ui.screens.RingScreen
import com.gonnaerim.app.ui.screens.SettingsScreen
import com.gonnaerim.app.ui.screens.SetupScreen
import com.gonnaerim.app.ui.screens.TripScreen
import kotlinx.coroutines.launch

fun Context.hasNotificationPermission(): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

fun Context.openAppSettings() = startActivity(
    Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
)

/** 권한 팝업의 결과를 받아 이어서 할 일 */
private enum class Ask { NONE, START, SETTINGS }

/** 시스템이 더는 팝업을 띄우지 않으면 요청이 이보다 빨리 거절로 돌아온다. */
private const val NO_POPUP_MS = 500L

@Composable
fun AppRoot(vm: AppViewModel) {
    val settings by vm.settings.collectAsStateWithLifecycle()
    val trip by vm.trip.collectAsStateWithLifecycle()
    val edit by vm.edit.collectAsStateWithLifecycle()
    val ringing by vm.ringing.collectAsStateWithLifecycle()
    var showSettings by rememberSaveable { mutableStateOf(false) }
    val context = LocalContext.current
    val activity = LocalActivity.current
    val scope = rememberCoroutineScope()

    // ---- 권한: 필요한 순간에 시스템 팝업으로. 설정 화면은 팝업이 더 이상 뜨지 않을 때만 안내한다. ----
    var ask by remember { mutableStateOf(Ask.NONE) }
    var start by remember { mutableStateOf<(suspend () -> Boolean)?>(null) }
    var locationDenied by remember { mutableStateOf(false) }
    var permissionTick by remember { mutableIntStateOf(0) }
    var explainAlways by rememberSaveable { mutableStateOf(false) }
    val fenceFailed by DailyAlarms.fenceFailed.collectAsStateWithLifecycle()
    val allowed = remember(permissionTick) { context.canStartByItself() }
    val setup = remember(permissionTick) { SystemChecks.setup(context) }
    var showSetup by rememberSaveable { mutableStateOf(false) }
    // 이번에 이미 물어본 것. 거절하고 돌아오면 아래 버튼이 다음 것으로 넘어간다
    var triedSteps by rememberSaveable { mutableStateOf(arrayListOf<SetupStep>()) }
    val auto = allowed && !fenceFailed
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { permissionTick++; vm.refreshHere() }

    fun go() {
        val s = start ?: return
        start = null
        scope.launch { if (s()) showSettings = false }
    }
    val locationSwitch = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { go() }
    /** 휴대폰의 위치 기능이 꺼져 있으면 앱을 나가지 않고 켤 수 있는 시스템 팝업을 띄운다. */
    fun ensureLocationOn() {
        LocationSettings.check(context, accuracy = DailyAlarms.fenceFailed.value) { sender -> if (sender == null) go() else locationSwitch.launch(IntentSenderRequest.Builder(sender).build()) }
    }
    var notificationAskedAt by remember { mutableStateOf(0L) }
    val notificationLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionTick++
        if (ask == Ask.SETTINGS) { ask = Ask.NONE; if (!granted && System.currentTimeMillis() - notificationAskedAt < NO_POPUP_MS) SystemChecks.openNotificationSettings(context) }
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

    // ---- "항상 허용": 왜 필요한지 먼저 알리고, 시스템 화면에서 고르게 한다(D-037) ----
    var alwaysAskedAt by remember { mutableStateOf(0L) }
    val alwaysLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        permissionTick++
        // 시스템이 더는 물어보지 않으면 바로 돌아온다 → 앱 설정에서 바꾸게 한다
        if (!granted && System.currentTimeMillis() - alwaysAskedAt < NO_POPUP_MS) context.openAppSettings()
    }
    /** 알림을 켠 뒤: 위치·알림 권한을 받고 시스템에 건다. */
    fun activate(explain: Boolean = true) = requestStart {
        permissionTick++
        vm.syncAlarms(now = true)
        if (explain && !context.hasBackgroundLocation()) explainAlways = true
        false
    }
    fun openSetup() { triedSteps = arrayListOf(); showSetup = true }
    /** 준비 화면의 한 단계. 팝업으로 물을 수 있으면 팝업, 아니면 그 설정 화면을 바로 연다. */
    fun doStep(step: SetupStep) {
        triedSteps = ArrayList(triedSteps + step)
        when (step) {
            SetupStep.LOCATION -> askLocation(Ask.SETTINGS)
            SetupStep.ALWAYS -> if (context.hasLocationPermission()) explainAlways = true else askLocation(Ask.SETTINGS)
            SetupStep.NOTIFICATIONS ->
                if (Build.VERSION.SDK_INT >= 33 && !context.hasNotificationPermission()) {
                    ask = Ask.SETTINGS; notificationAskedAt = System.currentTimeMillis(); notificationLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else SystemChecks.openNotificationSettings(context)
            SetupStep.OVER_APPS -> SystemChecks.openOverAppsSettings(context)
            SetupStep.LOCK_SCREEN -> SystemChecks.openFullScreenSettings(context)
        }
    }
    fun finishSetup() {
        showSetup = false
        vm.setSetupSeen()
        // 방금 거절한 것을 다시 묻지 않는다. 위치가 있으면 휴대폰의 위치 기능만 확인하고 건다
        if (context.hasPreciseLocation() && context.hasNotificationPermission()) activate(explain = false) else scope.launch { vm.syncAlarms(now = true) }
    }
    // 권한이 바뀌었거나 앱을 처음 열었을 때 다시 건다
    LaunchedEffect(allowed) { vm.syncAlarms() }

    val s = settings
    Box(Modifier.fillMaxSize().background(MaterialTheme.colors.background)) {
        if (s != null) { // DataStore 로딩(수 ms)
            val target = when {
                showSettings -> "settings"
                trip != null -> "trip"
                showSetup -> "setup"
                edit != null -> "edit"
                else -> "home"
            }
            // 안내판이 화면 위 끝까지 차므로, 시계·배터리 아이콘을 안내판 색에 맞춘다
            val near = trip?.let { !it.progress.arrived && TripFormat.hero(it.plan, it.progress).near } == true
            val darkIcons = when {
                ringing != null -> false
                target == "trip" -> near
                target == "home" || target == "setup" -> false
                else -> !isSystemInDarkTheme()
            }
            DisposableEffect(activity, darkIcons, ringing == null) {
                activity?.window?.let { WindowCompat.getInsetsController(it, it.decorView).isAppearanceLightStatusBars = darkIcons }
                onDispose {}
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
                        SettingsScreen(vm, s, auto, onFixAuto = { if (auto) context.openAppSettings() else if (allowed) activate() else explainAlways = true }, onBack = { showSettings = false },
                            onAskLocation = { if (context.hasPreciseLocation()) context.openAppSettings() else askLocation(Ask.SETTINGS) },
                            onAskNotifications = { SystemChecks.openNotificationSettings(context) })
                    }
                    "setup" -> {
                        BackHandler { finishSetup() }
                        SetupScreen(setup, setup.next(triedSteps.toSet()), onStep = ::doStep, onPreview = { SystemChecks.startTestAlert(context, s.alerts.alarmSound) }, onDone = ::finishSetup)
                    }
                    "edit" -> edit?.let { d ->
                        AlarmEditScreen(vm, d, onSave = {
                            scope.launch { if (vm.saveEdit() != null) { if (!s.setupSeen && setup.missing.isNotEmpty()) openSetup() else activate() } }
                        },
                            onStartNow = {
                                val id = d.id
                                if (id != null) requestStart { val why = vm.startNow(id); why?.let { Toast.makeText(context, it, Toast.LENGTH_SHORT).show() }; why == null }
                            })
                    }
                    else -> HomeScreen(vm, auto, accuracyOff = allowed && fenceFailed, missing = setup.missing, onOpenSettings = { showSettings = true },
                        onFixAuto = { activate() },
                        onOpenSetup = ::openSetup,
                        onToggle = { a, on -> scope.launch { vm.setEnabled(a, on); if (on) activate() } })
                }
            }
        }
        ringing?.let { r -> RingScreen(r, trip?.plan?.stops?.getOrNull(r.stopIndex)?.name, onSilence = vm::silence, onNotYet = { vm.notYet(r.stopIndex) }) }
    }

    if (locationDenied) {
        val again = canAskAgain(activity)
        AlertDialog(
            onDismissRequest = { locationDenied = false },
            title = { Text("위치 없이는 내릴 때를 알 수 없어요") },
            text = { Text("내릴 곳까지 남은 거리는 이 휴대폰 안에서만 계산해요.") },
            confirmButton = {
                TextButton(onClick = { locationDenied = false; if (again) askLocation(Ask.START) else context.openAppSettings() }) { Text(if (again) "위치 허용하기" else "설정에서 허용하기") }
            },
            dismissButton = { TextButton(onClick = { locationDenied = false }) { Text("닫기") } },
        )
    }
    if (explainAlways && !auto && Build.VERSION.SDK_INT >= 29) AlertDialog(
        onDismissRequest = { explainAlways = false },
        title = { Text("매일 저절로 켜려면") },
        text = {
            val label = if (Build.VERSION.SDK_INT >= 30) context.packageManager.backgroundPermissionOptionLabel.toString() else "항상 허용"
            Text("곧내림은 앱을 닫았거나 쓰지 않을 때도 위치를 확인해서, 출발할 때 알림을 켜고 내릴 때 울려요.\n\n다음 화면에서 '$label' 항목을 골라 주세요. 이때 확인한 위치는 이 휴대폰 안에서만 계산에 써요.")
        },
        confirmButton = { TextButton(onClick = { explainAlways = false; alwaysAskedAt = System.currentTimeMillis(); alwaysLauncher.launch(Manifest.permission.ACCESS_BACKGROUND_LOCATION) }) { Text("바꾸러 가기") } },
        dismissButton = { TextButton(onClick = { explainAlways = false }) { Text("매일 눌러서 켤게요") } },
    )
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
