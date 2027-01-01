package com.gonnaerim.app.ui.screens

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.domain.SetupState
import com.gonnaerim.app.domain.SetupStep
import com.gonnaerim.app.ui.Board
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.boardColors
import com.gonnaerim.app.ui.theme.colors

/** 항목 이름, 켜면 좋은 점, 아래 버튼 문구. */
private fun SetupStep.copy(): Triple<String, String, String> = when (this) {
    SetupStep.LOCATION -> Triple("위치", "내릴 곳에 가까워졌는지 알아채요", "위치 허용하기")
    SetupStep.ALWAYS -> Triple("저절로 켜기", "앱을 열지 않아도 출발하면 켜져요", "저절로 켜지게 하기")
    SetupStep.NOTIFICATIONS -> Triple("알림", "남은 역을 알림창에서 바로 봐요", "알림 허용하기")
    SetupStep.OVER_APPS -> Triple("다른 앱 위에 알람 띄우기", "폰을 쓰는 중에도 알람 화면이 떠요", "다른 앱 위에 띄우기")
    SetupStep.LOCK_SCREEN -> Triple("잠긴 화면에 알람 띄우기", "화면이 꺼져 있어도 알람 화면이 떠요", "잠긴 화면에 띄우기")
}

/** 꺼져 있을 때 생기는 일. 홈의 안내 줄에서 쓴다. */
internal fun SetupStep.whenOff(): String = when (this) {
    SetupStep.LOCATION -> "위치가 꺼져 있어 내릴 때를 알 수 없어요"
    SetupStep.ALWAYS -> "위치를 '항상 허용'으로 바꾸면 매일 알아서 켜져요"
    SetupStep.NOTIFICATIONS -> "알림이 꺼져 있어 남은 역이 보이지 않아요"
    SetupStep.OVER_APPS -> "폰을 쓰는 중에는 알람 화면이 뜨지 않아요"
    SetupStep.LOCK_SCREEN -> "화면이 꺼져 있으면 알람 화면이 뜨지 않아요"
}

/**
 * 첫 알림을 저장한 뒤 한 번 나오는 준비 화면(D-052). 설정을 찾아다니지 않게, 아래 버튼 하나가 다음에 켤 것을 차례로 연다.
 * 거절해도 막지 않는다: 남은 것은 홈에서 다시 켤 수 있다.
 */
@Composable
fun SetupScreen(state: SetupState, next: SetupStep?, onStep: (SetupStep) -> Unit, onPreview: () -> Unit, onDone: () -> Unit) {
    val board = boardColors()
    val ready = state.missing.isEmpty()
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Board(board) {
            Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 24.dp, bottom = 24.dp)) {
                Text(if (ready) "준비가 끝났어요" else "제때 울리려면\n이것만 켜 주세요", style = MaterialTheme.typography.displaySmall, color = board.text, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(8.dp))
                Text(if (ready) "이제 평소처럼 출발하면 돼요" else "처음 한 번만 하면 돼요", style = MaterialTheme.typography.bodyLarge, color = board.quiet)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp)) {
            state.needed.forEachIndexed { i, s ->
                if (i > 0) HorizontalDivider(color = MaterialTheme.colors.border)
                StepRow(s, done = s in state.done) { onStep(s) }
            }
            if (next == null) {
                HorizontalDivider(color = MaterialTheme.colors.border)
                TextRow("어떻게 울리는지 미리 보기", onPreview)
            }
        }
        // Android 11부터는 곧내림 화면으로 바로 못 가고 앱 목록이 열린다
        if (next == SetupStep.OVER_APPS && Build.VERSION.SDK_INT >= 30) Tip("다음 화면의 목록에서 '곧내림'을 찾아 켜고 돌아와 주세요.", Modifier.padding(horizontal = 20.dp, vertical = 4.dp), MaterialTheme.colors.text)
        if (next != null) Box(Modifier.padding(horizontal = 20.dp)) { TextRow("나중에 할게요", onDone) }
        PrimaryButton(next?.copy()?.third ?: if (ready) "시작하기" else "이대로 시작하기", onClick = { if (next != null) onStep(next) else onDone() },
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 20.dp))
    }
}

@Composable
private fun StepRow(step: SetupStep, done: Boolean, onClick: () -> Unit) {
    val (title, why) = step.copy()
    Row(Modifier.fillMaxWidth().heightIn(min = 64.dp).clickable(enabled = !done, role = Role.Button, onClick = onClick).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(why, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted)
        }
        Spacer(Modifier.width(12.dp))
        Text(if (done) "켜짐" else "켜기", style = MaterialTheme.typography.labelLarge, color = if (done) MaterialTheme.colors.success else MaterialTheme.colors.actionText)
    }
}

@Composable
private fun TextRow(text: String, onClick: () -> Unit) =
    Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colors.actionText)
    }
