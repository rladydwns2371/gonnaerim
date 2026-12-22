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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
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
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Segmented
import com.gonnaerim.app.ui.SystemChecks
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.openAppSettings
import com.gonnaerim.app.ui.theme.extra

@Composable
fun SettingsScreen(vm: AppViewModel, settings: UserSettings, onBack: () -> Unit) {
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { refresh++ }
    val checks = remember(refresh) { SystemChecks.read(context) }
    val network by vm.network.collectAsStateWithLifecycle()
    val a = settings.alerts
    var showPrivacy by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
            Text("설정", style = MaterialTheme.typography.titleLarge)
        }
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 4.dp)) {
            SectionLabel("알림이 제대로 오나요?")
            Card {
                Column {
                    CheckRow("위치 권한", checks.location, if (checks.location) "이동 중에만 사용" else "꺼짐 — 진행 상황을 알 수 없어요") { context.openAppSettings() }
                    HorizontalDivider(color = MaterialTheme.extra.hairline)
                    CheckRow("알림 권한", checks.notifications, if (checks.notifications) "켜짐" else "꺼짐 — 하차 알림이 오지 않아요") { SystemChecks.openNotificationSettings(context) }
                    checks.liveUpdates?.let { live ->
                        HorizontalDivider(color = MaterialTheme.extra.hairline)
                        CheckRow("상단 표시줄 실시간 정보", live, if (live) "상태 표시줄에 남은 역이 보여요" else "꺼짐 — 알림 창에서만 보여요") { SystemChecks.openLiveUpdateSettings(context) }
                    }
                    HorizontalDivider(color = MaterialTheme.extra.hairline)
                    CheckRow("배터리 최적화 예외", checks.batteryUnrestricted, if (checks.batteryUnrestricted) "화면이 꺼져도 안정적" else "권장 — 일부 기기에서 알림이 늦을 수 있어요") { SystemChecks.openBatterySettings(context) }
                }
            }
            Spacer(Modifier.height(8.dp))
            Tip(SystemChecks.manufacturerTip)
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = { SystemChecks.sendTestAlert(context, a.alarmSound) }) {
                Text("테스트 알림 보내기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            }

            SectionLabel("지하철 알림 시점")
            Segmented(listOf(1, 2, 3), a.stopsBefore, { "${it}역 전" }, { vm.updateAlerts(a.copy(stopsBefore = it)) })
            SectionLabel("버스·장소 알림 시점")
            Segmented(listOf(2, 3, 5), a.minutesBefore, { "${it}분 전" }, { vm.updateAlerts(a.copy(minutesBefore = it)) })

            SectionLabel("소리와 음성")
            Card {
                Column {
                    SwitchRow("도착 알람음", "무음·진동 모드에서도 알람 소리로 깨워요", a.alarmSound) { vm.updateAlerts(a.copy(alarmSound = it)) }
                    HorizontalDivider(color = MaterialTheme.extra.hairline)
                    SwitchRow("이어폰 음성 안내", "이어폰이 연결돼 있으면 \"다음 역에서 내려요\"라고 말해 드려요", a.speak) { vm.updateAlerts(a.copy(speak = it)) }
                }
            }

            SectionLabel("개인정보와 데이터")
            Card {
                Column {
                    LinkRow("개인정보 처리방침") { showPrivacy = !showPrivacy }
                    HorizontalDivider(color = MaterialTheme.extra.hairline)
                    LinkRow("최근 기록 지우기") { vm.clearRecents() }
                }
            }
            if (showPrivacy) { Spacer(Modifier.height(8.dp)); Tip(PRIVACY_SUMMARY) }
            if (AppLinks.FEEDBACK_EMAIL.isNotEmpty() || AppLinks.IOS_WAITLIST_URL.isNotEmpty()) {
                SectionLabel("의견과 소식")
                Card {
                    Column {
                        if (AppLinks.FEEDBACK_EMAIL.isNotEmpty()) LinkRow("의견 보내기") {
                            Telemetry.log(AppEvent.FeedbackOpen)
                            openSafely(context, feedbackIntent())
                        }
                        if (AppLinks.FEEDBACK_EMAIL.isNotEmpty() && AppLinks.IOS_WAITLIST_URL.isNotEmpty())
                            HorizontalDivider(color = MaterialTheme.extra.hairline)
                        if (AppLinks.IOS_WAITLIST_URL.isNotEmpty()) LinkRow("아이폰 버전 소식 받기") {
                            Telemetry.log(AppEvent.IosInterestOpen)
                            openSafely(context, Intent(Intent.ACTION_VIEW, Uri.parse(AppLinks.IOS_WAITLIST_URL)))
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
            Text("지하철 노선·역 데이터 ${network?.attribution ?: "© OpenStreetMap contributors (ODbL 1.0)"} · 기준일 ${network?.version ?: "-"}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            Text("곧내림 ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            Spacer(Modifier.height(32.dp))
        }
    }
}

const val PRIVACY_SUMMARY = "곧내림은 사용자가 이동을 시작한 동안에만 위치를 사용하고, 위치는 이 기기 안에서 남은 거리 계산에만 쓰입니다. " +
    "위치·검색어·이동 기록을 서버로 보내지 않으며 계정도 없습니다. 장소·주소 검색은 기기의 기본 지오코딩 서비스(Google)를 통해 처리됩니다. " +
    "즐겨찾기와 최근 기록은 이 기기에만 저장되고 앱을 지우면 함께 삭제됩니다."

@Composable
private fun CheckRow(title: String, ok: Boolean, sub: String, onFix: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Button, onClick = onFix).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(if (ok) "✓" else "!", style = MaterialTheme.typography.titleLarge, color = if (ok) MaterialTheme.extra.ok else MaterialTheme.colorScheme.primary, modifier = Modifier.padding(end = 14.dp))
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
        }
        if (!ok) Text("설정", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SwitchRow(title: String, sub: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(role = Role.Switch) { onChange(!checked) }.padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
        }
        Switch(checked = checked, onCheckedChange = null)
    }
}

@Composable
private fun LinkRow(title: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, style = MaterialTheme.typography.titleMedium)
    }
}

/** 메일 앱으로 의견 보내기. 위치·이동 기록은 넣지 않고 앱·기기 정보만 미리 채운다. */
private fun feedbackIntent(): Intent = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
    putExtra(Intent.EXTRA_EMAIL, arrayOf(AppLinks.FEEDBACK_EMAIL))
    putExtra(Intent.EXTRA_SUBJECT, "[곧내림] 의견")
    putExtra(Intent.EXTRA_TEXT, "\n\n---\n곧내림 ${BuildConfig.VERSION_NAME} · Android ${Build.VERSION.RELEASE} · ${Build.MANUFACTURER} ${Build.MODEL}")
}

private fun openSafely(context: Context, intent: Intent) {
    try { context.startActivity(intent) } catch (_: ActivityNotFoundException) {
        Toast.makeText(context, "열 수 있는 앱이 없어요", Toast.LENGTH_SHORT).show()
    }
}
