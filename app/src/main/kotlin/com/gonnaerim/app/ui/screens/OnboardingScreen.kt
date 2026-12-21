package com.gonnaerim.app.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.R
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SystemChecks
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.hasNotificationPermission
import com.gonnaerim.app.ui.theme.extra

/** 3단계: 가치 → 권한(이유 먼저) → 신뢰성 점검. 권한을 거부해도 진행할 수 있다(출발 시 다시 안내). */
@Composable
fun OnboardingScreen(onDone: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    var refresh by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh++ }
    val locOk = remember(refresh) { context.hasLocationPermission() }
    val notiOk = remember(refresh) { context.hasNotificationPermission() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(20.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(3) { i ->
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (i <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant))
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 40.dp)) {
            when (step) {
                0 -> {
                    Box(Modifier.size(64.dp).clip(RoundedCornerShape(18.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                        AppIcon(R.drawable.ic_stat_gonnaerim, null, tint = MaterialTheme.colorScheme.onPrimary, size = 36.dp)
                    }
                    Spacer(Modifier.height(28.dp))
                    Text("보던 건 계속 보세요.\n내릴 때 알려드릴게요.", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(20.dp))
                    Bullet("내릴 역만 고르면 끝. 지금 있는 역은 자동으로 찾아요.")
                    Bullet("남은 역과 시간이 상단 표시줄·잠금 화면에 계속 떠 있어요. 지도 앱을 다시 열 필요가 없어요.")
                    Bullet("지하에서 위치가 끊기면 시간으로 추정하고, 추정 중이라고 솔직하게 알려드려요.")
                    Bullet("무음 모드에서도 도착 알람이 울려요. 잠들어도 괜찮아요.")
                }
                1 -> {
                    Text("두 가지만 허용해 주세요", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(20.dp))
                    PermissionCard("위치", "이동을 시작했을 때만 사용해요. 위치는 이 기기 안에서 남은 거리 계산에만 쓰이고 어디에도 보내지 않아요.", locOk)
                    Spacer(Modifier.height(12.dp))
                    PermissionCard("알림", "내릴 역이 다가오면 알리고, 이동 중에는 진행 상황을 알림 창에 보여줘요.", notiOk)
                    Spacer(Modifier.height(16.dp))
                    if (!locOk || !notiOk) TextButton(onClick = {
                        launcher.launch(buildList {
                            add(Manifest.permission.ACCESS_FINE_LOCATION); add(Manifest.permission.ACCESS_COARSE_LOCATION)
                            if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                        }.toTypedArray())
                    }) { Text("허용하기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
                    Tip("항상 허용(백그라운드 위치)은 필요 없어요. '앱 사용 중에만 허용'을 골라 주세요.")
                }
                else -> {
                    Text("알림이 꼭 오도록", style = MaterialTheme.typography.displaySmall)
                    Spacer(Modifier.height(16.dp))
                    Text("일부 휴대폰은 배터리를 아끼려고 앱을 멈춰요. 아래 설정을 해 두면 화면이 꺼져 있어도 알림이 제때 와요.",
                        style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.height(16.dp))
                    Tip(SystemChecks.manufacturerTip)
                    TextButton(onClick = { SystemChecks.openBatterySettings(context) }) {
                        Text("배터리 설정 열기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                    TextButton(onClick = { SystemChecks.sendTestAlert(context, sound = false) }) {
                        Text("테스트 알림 받아보기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }
        PrimaryButton(if (step < 2) "다음" else "시작하기", onClick = { if (step < 2) step++ else onDone() })
    }
}

@Composable
private fun Bullet(text: String) {
    Row(Modifier.padding(vertical = 6.dp)) {
        Box(Modifier.padding(top = 8.dp).size(6.dp).clip(RoundedCornerShape(3.dp)).background(MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(12.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun PermissionCard(title: String, body: String, granted: Boolean) {
    Card {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                Text(if (granted) "허용됨" else "필요", style = MaterialTheme.typography.labelMedium,
                    color = if (granted) MaterialTheme.extra.ok else MaterialTheme.colorScheme.primary)
            }
            Spacer(Modifier.height(6.dp))
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
