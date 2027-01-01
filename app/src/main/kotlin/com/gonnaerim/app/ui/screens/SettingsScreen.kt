package com.gonnaerim.app.ui.screens

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.gonnaerim.app.ui.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.AppLinks
import com.gonnaerim.app.BuildConfig
import com.gonnaerim.app.R
import com.gonnaerim.app.data.UserSettings
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.service.TripLog
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Segmented
import com.gonnaerim.app.ui.SystemChecks
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.theme.colors

@Composable
fun SettingsScreen(vm: AppViewModel, settings: UserSettings, auto: Boolean, onFixAuto: () -> Unit, onBack: () -> Unit, onAskLocation: () -> Unit, onAskNotifications: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val checks = remember(refresh) { SystemChecks.read(context) }
    val network by vm.network.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val a = settings.alerts
    var showPrivacy by remember { mutableStateOf(false) }
    var confirmClear by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
            Text("설정", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
            SectionLabel("미리 알림 (짧은 진동)")
            Segmented(listOf(0, 1, 2, 3), a.earlyStops, { if (it == 0) "끄기" else "${it}역 전" }, { vm.updateAlerts(a.copy(earlyStops = it)) })
            Text(if (a.earlyStops == 0) "내릴 때 한 번만 알려드려요" else "버스는 ${TripFormat.distance(a.earlyMeters)} 전에 알려드려요",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted, modifier = Modifier.padding(top = 8.dp))

            SectionLabel("내릴 때 알림 (끌 때까지)")
            SwitchRow("알람 소리", "무음 모드에서도 울려요. 끄면 진동만 와요", a.alarmSound) { vm.updateAlerts(a.copy(alarmSound = it)) }
            HorizontalDivider(color = MaterialTheme.colors.border)
            SwitchRow("더 일찍 울리기", "짐이 많거나 천천히 내릴 때. 지하철은 앞 역에 들어설 때부터 울려요", a.roomy) { vm.updateAlerts(a.copy(roomy = it)) }
            HorizontalDivider(color = MaterialTheme.colors.border)
            SwitchRow("이어폰 음성 안내", "이어폰을 끼고 있으면 내릴 역을 말해 드려요", a.speak) { vm.updateAlerts(a.copy(speak = it)) }
            HorizontalDivider(color = MaterialTheme.colors.border)
            LinkRow("어떻게 울리는지 미리 보기") { SystemChecks.startTestAlert(context, a.alarmSound) }

            SectionLabel("알림이 제대로 오나요?")
            CheckRow("위치", checks.location && !checks.approximateOnly, when {
                !checks.location -> "꺼짐 · 내릴 때를 알 수 없어요"
                checks.approximateOnly -> "대략적인 위치만 허용됨 · 정확한 위치가 필요해요"
                else -> "허용됨"
            }, onAskLocation)
            HorizontalDivider(color = MaterialTheme.colors.border)
            CheckRow("저절로 켜기", auto, if (auto) "출발하면 켜져요" else "꺼짐 · 위치를 '항상 허용'으로 바꿔 주세요", onFixAuto)
            HorizontalDivider(color = MaterialTheme.colors.border)
            CheckRow("알림", checks.notifications, if (checks.notifications) "켜짐" else "꺼짐 · 소리와 진동만 와요", onAskNotifications)
            checks.fullScreen?.let { full ->
                HorizontalDivider(color = MaterialTheme.colors.border)
                CheckRow("잠긴 화면에 알람 띄우기", full, if (full) "화면이 꺼져 있어도 끄는 화면이 떠요" else "꺼짐 · 울릴 때 화면이 저절로 뜨지 않아요") { SystemChecks.openFullScreenSettings(context) }
            }
            HorizontalDivider(color = MaterialTheme.colors.border)
            CheckRow("다른 앱 위에 알람 띄우기", checks.overApps, if (checks.overApps) "폰을 쓰는 중에도 끄는 화면이 떠요" else "꺼짐 · 폰을 쓰는 중에는 위쪽 알림으로만 와요") { SystemChecks.openOverAppsSettings(context) }
            if (checks.alarmMuted && a.alarmSound) {
                HorizontalDivider(color = MaterialTheme.colors.border)
                CheckRow("알람 볼륨", false, "0이에요 · 소리가 나지 않아요") { openSafely(context, Intent(android.provider.Settings.ACTION_SOUND_SETTINGS)) }
            }
            checks.liveUpdates?.let { live ->
                HorizontalDivider(color = MaterialTheme.colors.border)
                CheckRow("상단 표시줄 실시간 정보", live, if (live) "상태 표시줄에 남은 역이 보여요" else "꺼짐 · 알림 창에서만 보여요") { SystemChecks.openLiveUpdateSettings(context) }
            }
            HorizontalDivider(color = MaterialTheme.colors.border)
            CheckRow("배터리 최적화 예외", checks.batteryUnrestricted, if (checks.batteryUnrestricted) "화면이 꺼져도 안정적" else "알림이 늦거나 끊겼다면 켜 주세요") { SystemChecks.openBatterySettings(context) }
            if (!checks.batteryUnrestricted) { Spacer(Modifier.height(8.dp)); Tip(SystemChecks.manufacturerTip) }

            SectionLabel("개인정보와 데이터")
            LinkRow("개인정보 처리방침") { showPrivacy = !showPrivacy }
            if (showPrivacy) {
                Tip(PRIVACY_SUMMARY)
                LinkRow("웹에서 전체 보기") { openSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.PRIVACY_URL))) }
            }
            HorizontalDivider(color = MaterialTheme.colors.border)
            LinkRow("예전 길과 정확도 기록 지우기") { confirmClear = true }
            HorizontalDivider(color = MaterialTheme.colors.border)
            SwitchRow("알림 정확도 기록", "언제 저절로 켜지고 왜 울렸는지 이 휴대폰에만 남겨요", settings.diagnostics) { vm.setDiagnostics(it) }
            if (settings.diagnostics) {
                HorizontalDivider(color = MaterialTheme.colors.border)
                LinkRow("기록 공유하기") { shareLog(context) }
            }
            SectionLabel("의견과 소식")
            if (AppLinks.FEEDBACK_EMAIL.isNotEmpty()) {
                LinkRow("의견 보내기") {
                    Telemetry.log(AppEvent.FeedbackOpen)
                    openSafely(context, feedbackIntent())
                }
                HorizontalDivider(color = MaterialTheme.colors.border)
            }
            LinkRow("곧내림 홈페이지") { openSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.HOMEPAGE_URL))) }
            if (AppLinks.IOS_WAITLIST_URL.isNotEmpty()) {
                HorizontalDivider(color = MaterialTheme.colors.border)
                LinkRow("아이폰 버전 소식 받기") {
                    Telemetry.log(AppEvent.IosInterestOpen)
                    openSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.IOS_WAITLIST_URL)))
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("지하철 노선·역 데이터 ${network?.attribution ?: "© OpenStreetMap contributors (ODbL 1.0)"} · 기준일 ${network?.version ?: "-"}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
            Text("버스정류장 데이터 국토교통부 전국 버스정류장 위치정보(공공데이터포털)${stops?.version?.let { " · 기준일 $it" }.orEmpty()}\n지도 © OpenFreeMap © OpenMapTiles © OpenStreetMap contributors · MapLibre",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
            Text("곧내림 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
            Spacer(Modifier.height(32.dp))
        }
    }
    if (confirmClear) AlertDialog(
        onDismissRequest = { confirmClear = false },
        title = { Text("길과 기록을 지울까요?") },
        text = { Text("이전 버전에서 저장한 길과 알림 정확도 기록이 지워져요. 매일 알림은 그대로 남아요. 되돌릴 수 없어요.") },
        confirmButton = { TextButton(onClick = { confirmClear = false; vm.clearRecents() }) { Text("지우기", color = MaterialTheme.colors.error) } },
        dismissButton = { TextButton(onClick = { confirmClear = false }) { Text("취소") } },
    )
}

const val PRIVACY_SUMMARY = "곧내림은 매일 알림을 켜 두면 앱을 닫았거나 사용하지 않을 때도 위치를 사용합니다. 집이나 회사를 나섰는지 알아채고 내릴 때까지 남은 거리를 계산하는 데만 쓰이고, 이 기기 안에서 처리됩니다. " +
    "내 위치·이동 기록을 서버로 보내지 않으며 계정도 없습니다. 출발지나 내릴 곳을 고르는 지도를 열면 보고 있는 지역의 지도를 OpenFreeMap 서버에서 받아 오므로 그 지역과 인터넷 주소(IP)가 전달됩니다(이동 중에는 쓰지 않습니다). 장소·주소 검색은 기기의 기본 지오코딩 서비스(Google)를 통해 처리됩니다. " +
    "알림에 정한 장소와 요일은 이 기기에만 저장되며 앱을 지우면 함께 삭제됩니다. " +
    "알림 정확도 기록을 켜면 역 이름과 알림 시각이 이 기기에 남고, 직접 공유할 때만 밖으로 나갑니다."

@Composable
private fun CheckRow(title: String, ok: Boolean, sub: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onFix).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
        }
        if (!ok) Text("켜기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colors.actionText)
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).toggleable(checked, role = Role.Switch, onValueChange = onChange).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
        }
        Spacer(Modifier.width(12.dp))
        AppSwitch(checked, null)
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** 기록은 사용자가 직접 고른 앱으로만 나간다. 역·장소 이름과 시각이 들어 있다. */
private fun shareLog(context: Context) {
    val text = TripLog.read(context)
    if (text.isBlank()) { Toast.makeText(context, "아직 기록이 없어요", Toast.LENGTH_SHORT).show(); return }
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, "곧내림 ${BuildConfig.VERSION_NAME} · ${Build.MODEL}\n$text")
    openSafely(context, Intent.createChooser(send, "기록 공유하기"))
}

/** 메일 앱으로 의견 보내기. 위치·이동 기록은 넣지 않고 앱·기기 정보만 미리 채운다. */
private fun feedbackIntent(): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
    putExtra(Intent.EXTRA_EMAIL, arrayOf(AppLinks.FEEDBACK_EMAIL))
    putExtra(Intent.EXTRA_SUBJECT, "[곧내림] 의견")
    putExtra(Intent.EXTRA_TEXT, "\n\n---\n곧내림 ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")
}

internal fun openSafely(context: Context, intent: Intent) {
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "열 수 있는 앱이 없어요", Toast.LENGTH_SHORT).show()
    }
}
