package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import com.gonnaerim.app.ui.AppSwitch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.unit.em
import com.gonnaerim.app.ui.Board
import com.gonnaerim.app.ui.boardColors
import com.gonnaerim.app.R
import com.gonnaerim.app.alarm.DailyAlarms
import com.gonnaerim.app.domain.DailyAlarm
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.theme.colors

internal val WEEKDAYS = listOf("월", "화", "수", "목", "금", "토", "일")

/** 홈 = 알람 시계의 알람 목록. 한 번 정해 두면 다시 열 일이 없다. [auto]가 아니면 저절로 켜지지 않는다고 알린다. */
@Composable
fun HomeScreen(vm: AppViewModel, auto: Boolean, accuracyOff: Boolean, overApps: Boolean, onOpenSettings: () -> Unit, onFixAuto: () -> Unit, onFixOverApps: () -> Unit, onToggle: (DailyAlarm, Boolean) -> Unit) {
    val alarms by vm.alarms.collectAsStateWithLifecycle()
    val left by vm.leftToday.collectAsStateWithLifecycle()
    val watching by vm.watching.collectAsStateWithLifecycle()

    val board = boardColors()
    val list = alarms
    val on = list.orEmpty().any { it.enabled }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Board(board) {
            Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Image(painterResource(R.drawable.wordmark), "곧내림", Modifier.height(24.dp))
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, "설정", tint = board.quiet) }
            }
            if (list != null) Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp)) {
                Text(
                    when {
                        list.isEmpty() -> "매일 내리는 곳을\n알려 주세요"
                        !on -> "켜진 알림이 없어요"
                        left.isEmpty() -> if (list.any(DailyAlarms::isToday)) "오늘은 다 울렸어요" else "오늘은 쉬는 날이에요"
                        else -> "오늘 ${left.size}번 울려요"
                    },
                    style = MaterialTheme.typography.displaySmall, color = board.text, modifier = Modifier.semantics { heading() },
                )
                val sub = when {
                    list.isEmpty() -> "한 번만 정해 두면, 매일 저절로 켜지고 내릴 때 울려요."
                    !on || left.isEmpty() -> null
                    auto -> "출발하면 저절로 켜져요"
                    watching -> "켜져 있어요 · 출발을 기다리는 중"
                    else -> "아침에 오는 알림을 누르면 켜져요"
                }
                if (sub != null) {
                    Spacer(Modifier.height(8.dp))
                    Text(sub, style = MaterialTheme.typography.bodyLarge, color = board.quiet)
                }
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            if (list == null) return@Column // 저장 데이터 읽는 중(수 ms)
            if (on && !auto) FixRow("아직 저절로 켜지지 않아요",
                if (accuracyOff) "휴대폰의 '위치 정확도'를 켜면 매일 알아서 켜져요" else "위치를 '항상 허용'으로 바꾸면 매일 알아서 켜져요",
                if (accuracyOff) "켜기" else "바꾸기", onFixAuto)
            // 한 번에 하나만 부탁한다
            else if (on && !overApps) FixRow("폰을 쓰는 중엔 알람 화면이 안 떠요", "'다른 앱 위에 표시'를 켜면 쓰던 앱 위로 바로 떠요", "켜기", onFixOverApps)
            list.forEachIndexed { i, a ->
                if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colors.border)
                AlarmRow(a, onOpen = { vm.edit(a) }, onToggle = { onToggle(a, it) }, onDuplicate = { vm.duplicate(a) })
            }
            Spacer(Modifier.height(16.dp))
        }
        PrimaryButton("알림 추가", onClick = { vm.edit(null) }, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp))
    }
}

@Composable
private fun FixRow(title: String, sub: String, action: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 16.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colors.surface)
            .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colors.estimated)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.text)
        }
        Spacer(Modifier.width(12.dp))
        Text(action, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colors.actionText)
    }
}

@Composable
private fun AlarmRow(a: DailyAlarm, onOpen: () -> Unit, onToggle: (Boolean) -> Unit, onDuplicate: () -> Unit) {
    val ink = if (a.enabled) MaterialTheme.colors.text else MaterialTheme.colors.muted
    Row(Modifier.fillMaxWidth().clickable(role = Role.Button, onClickLabel = "고치기", onClick = onOpen).padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(a.name + (a.origin?.let { " · ${it.name}에서 출발" } ?: ""), style = MaterialTheme.typography.bodyMedium, color = if (a.enabled) MaterialTheme.colors.muted else MaterialTheme.colors.muted)
            Text(route(a.stops.map { it.place.name }), inlineContent = mapOf(LINK to InlineTextContent(Placeholder(1.1.em, 0.5.em, PlaceholderVerticalAlign.TextCenter)) { RouteLink(ink) }), style = MaterialTheme.typography.headlineSmall, color = ink, maxLines = 3, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(vertical = 4.dp))
            DaysLine(a.days, a.enabled)
            Box(Modifier.heightIn(min = 48.dp).widthIn(min = 48.dp).clickable(role = Role.Button, onClick = onDuplicate).semantics { contentDescription = "${a.name} 알림 복제" }, contentAlignment = Alignment.CenterStart) {
                Text("복제", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colors.secondaryAction)
            }
        }
        Spacer(Modifier.width(12.dp))
        AppSwitch(a.enabled, onToggle, modifier = Modifier.semantics { contentDescription = "${a.name} 알림" })
    }
}

private const val LINK = "link"

/** 울릴 곳들을 노선 한 토막으로 잇는다. 화면 읽기 기능은 "→"로 읽는다. */
private fun route(names: List<String>) = buildAnnotatedString {
    names.forEachIndexed { i, n ->
        if (i > 0) { append(" "); appendInlineContent(LINK, "→"); append(" ") }
        append(n)
    }
}

/** 오른쪽 끝 점 = 다음에 내릴 곳. 마크의 "노선과 점"과 같은 그림. */
@Composable
private fun RouteLink(color: Color) = Canvas(Modifier.fillMaxSize()) {
    val y = size.height / 2
    val r = size.height * 0.36f
    drawLine(color, Offset(0f, y), Offset(size.width - r, y), size.height * 0.24f)
    drawCircle(color, r, Offset(size.width - r, y))
}

/** 안드로이드 알람처럼 일곱 요일을 늘어놓고 울리는 날만 진하게. */
@Composable
private fun DaysLine(days: Set<Int>, enabled: Boolean) {
    Row(Modifier.clearAndSetSemantics { contentDescription = WEEKDAYS.filterIndexed { i, _ -> i + 1 in days }.joinToString(", ") }, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        WEEKDAYS.forEachIndexed { i, d ->
            val on = i + 1 in days
            Text(d, style = MaterialTheme.typography.labelMedium, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal,
                color = if (on && enabled) MaterialTheme.colors.text else if (on) MaterialTheme.colors.muted else MaterialTheme.colors.fieldBorder)
        }
    }
}
