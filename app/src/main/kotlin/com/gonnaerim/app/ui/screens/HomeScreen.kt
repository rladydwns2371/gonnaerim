package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.LineMark
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.RouteCard
import com.gonnaerim.app.ui.RouteLeg
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra

/** 홈 = 저장된 길을 한 번에 출발하는 곳. 새 목적지 검색은 엄지가 닿는 아래쪽에 둔다. */
@Composable
fun HomeScreen(vm: AppViewModel, onOpenSettings: () -> Unit, onStart: (RouteCard) -> Unit, onAddShortcut: (RouteCard) -> Unit) {
    val home by vm.home.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RouteCard?>(null) }

    // 밖에서 검색어를 들고 들어온 경우에도, 검색어를 지웠다고 검색 화면이 닫히지 않게
    LaunchedEffect(search.query.isNotBlank()) { if (search.query.isNotBlank()) searching = true }
    if (searching || search.query.isNotBlank()) {
        SearchScreen(vm, "어디서 내리세요?", onBack = { searching = false; vm.clearSearch() },
            onStation = { searching = false; vm.chooseStation(it) }, onPlace = { searching = false; vm.choosePlace(it) })
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("곧내림", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Black, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, "설정", tint = MaterialTheme.extra.muted) }
        }
        val h = home
        val best = h?.best
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState())) {
            when {
                h == null -> Unit // 저장 데이터·노선 읽는 중(수백 ms)
                best == null -> EmptyHome()
                else -> {
                    BestRoute(best) { RouteMenu(vm, best, onRename = { renaming = best }, onAddShortcut, onStart) }
                    if (h.others.isNotEmpty()) {
                        SectionLabel("다른 길", Modifier.padding(horizontal = 20.dp))
                        h.others.forEachIndexed { i, c ->
                            if (i > 0) HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.extra.hairline)
                            RouteRow(c, onStart = { onStart(c) }) { RouteMenu(vm, c, onRename = { renaming = c }, onAddShortcut, onStart) }
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
        // 누르는 것은 모두 엄지가 닿는 아래쪽에. 가장 자주 누를 것이 맨 아래.
        if (h != null) Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp)) {
            if (best == null) PrimaryButton("내릴 곳 찾기", onClick = { searching = true })
            else {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceVariant)
                        .clickable(role = Role.Button) { searching = true }.padding(horizontal = 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppIcon(R.drawable.ic_search, null, tint = MaterialTheme.extra.muted, size = 22.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("다른 곳에서 내리기", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(10.dp))
                PrimaryButton("${best.goal} 출발", onClick = { onStart(best) })
            }
        }
    }

    renaming?.let { c -> RenameDialog(c, onDismiss = { renaming = null }) { vm.rename(c.route, it); renaming = null } }
}

/** 버튼에 쓸 이름: 붙인 이름(출근길), 없으면 "잠실까지". */
private val RouteCard.goal: String get() = if (route.name != null && !reversed) title else "${legs.lastOrNull()?.to ?: title.substringAfter(" · ")}까지"

/** 지금 갈 만한 길 하나. 어떤 길인지 노선 그림으로 확인하고, 화면 맨 아래 버튼으로 출발한다. */
@Composable
private fun BestRoute(c: RouteCard, menu: @Composable () -> Unit) {
    Column(Modifier.padding(top = 20.dp)) {
        Row(Modifier.padding(start = 20.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                if (c.reversed) Text("돌아가는 길", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(c.goal, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            }
            menu()
        }
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (c.legs.isNotEmpty() && c.from != null) {
                Spacer(Modifier.height(4.dp))
                Text("${c.from}에서 타요" + (c.seconds?.let { " · 약 ${TripFormat.minutes(it)}" } ?: ""), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Spacer(Modifier.height(24.dp))
                RouteStrip(c.from, c.legs)
            } else Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                AppIcon(if (c.rail) R.drawable.ic_subway else R.drawable.ic_bus, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 20.dp)
                Spacer(Modifier.width(8.dp))
                Text(if (c.rail) c.subtitle else "버스·택시 · 남은 거리로 알려드려요", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

/** 가로 노선 그림: 타는 역 ━ 갈아타는 역 ━ 내리는 역. */
@Composable
private fun RouteStrip(from: String, legs: List<RouteLeg>) {
    val n = legs.size
    val bg = MaterialTheme.colorScheme.background
    val ink = MaterialTheme.colorScheme.onSurface
    val free = MaterialTheme.colorScheme.onSurfaceVariant
    val colors = legs.map { if (it.line == null) free else lineColor(it.color) }
    // 폭이 정해진 그림이라, 갈아타는 길은 글자를 1.3배까지만 키운다(목적지는 위 제목에 큰 글자로 있다)
    val density = LocalDensity.current
    val scale = if (n > 1) density.fontScale.coerceAtMost(1.3f) else density.fontScale
    CompositionLocalProvider(LocalDensity provides Density(density.density, scale)) { Column(Modifier.fillMaxWidth().semantics(mergeDescendants = true) {}) {
        Row(Modifier.fillMaxWidth()) {
            legs.forEachIndexed { i, l ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    if (l.line != null) LineMark(l.line, colors[i]) else AppIcon(R.drawable.ic_bus, "버스·도보", tint = free, size = 20.dp)
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        Canvas(Modifier.fillMaxWidth().height(18.dp)) {
            val r = 9.dp.toPx(); val y = size.height / 2; val w = size.width - 2 * r
            fun x(i: Int) = r + w * i / n
            colors.forEachIndexed { i, c ->
                drawLine(c, Offset(x(i), y), Offset(x(i + 1), y), 6.dp.toPx(),
                    pathEffect = if (legs[i].line == null) PathEffect.dashPathEffect(floatArrayOf(5.dp.toPx(), 5.dp.toPx())) else null)
            }
            for (i in 0..n) {
                drawCircle(if (i == n) ink else colors[i], r, Offset(x(i), y))
                drawCircle(bg, 5.dp.toPx(), Offset(x(i), y))
            }
        }
        Spacer(Modifier.height(6.dp))
        // 양 끝 이름은 선 끝에, 가운데 이름은 점 아래 가운데에 맞춘다
        Layout(content = {
            Text(from, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            legs.forEach { Text(it.to, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis) }
        }) { ms, c ->
            val gap = 8.dp.roundToPx()
            val items = ms.map { it.measure(Constraints(maxWidth = (c.maxWidth / (n + 1) - gap).coerceAtLeast(0))) }
            layout(c.maxWidth, items.maxOf { it.height }) { items.forEachIndexed { i, p -> p.place((c.maxWidth - p.width) * i / n, 0) } }
        }
    } }
}

@Composable
private fun RouteRow(c: RouteCard, onStart: () -> Unit, menu: @Composable () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 68.dp).clickable(role = Role.Button, onClickLabel = "출발", onClick = onStart).padding(start = 20.dp, end = 8.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                c.legs.take(4).forEach { l -> l.line?.let { LineMark(it, lineColor(l.color)) } }
                Text(c.from?.let { "${it}에서" } ?: c.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(start = if (c.legs.isEmpty()) 0.dp else 4.dp))
            }
        }
        Text("출발", style = MaterialTheme.typography.labelLarge, modifier = Modifier.padding(start = 12.dp))
        menu()
    }
}

@Composable
private fun RouteMenu(vm: AppViewModel, c: RouteCard, onRename: () -> Unit, onAddShortcut: (RouteCard) -> Unit, onStart: (RouteCard) -> Unit) {
    // 거꾸로 가는 제안은 아직 저장된 길이 아니다(한 번 이용하면 저장된다)
    if (c.reversed) return
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = true }) { AppIcon(R.drawable.ic_more, "${c.title} 더보기", tint = MaterialTheme.extra.muted, size = 20.dp) }
        DropdownMenu(open, onDismissRequest = { open = false }) {
            @Composable fun entry(text: String, action: () -> Unit) = DropdownMenuItem(text = { Text(text, style = MaterialTheme.typography.bodyLarge) }, onClick = { open = false; action() })
            entry(if (c.route.name == null) "이름 붙이기" else "이름 바꾸기", onRename)
            vm.reverseOf(c.route)?.let { r -> entry("반대로 출발") { onStart(c.copy(route = r, reversed = true)) } }
            entry(if (c.route.pinned) "고정 풀기" else "위에 고정") { vm.setPinned(c.route, !c.route.pinned) }
            entry("홈 화면에 바로가기 추가") { onAddShortcut(c) }
            entry("지우기") { vm.removeRoute(c.route) }
        }
    }
}

@Composable
private fun RenameDialog(c: RouteCard, onDismiss: () -> Unit, onSave: (String) -> Unit) {
    var text by remember { mutableStateOf(c.route.name.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("이 길의 이름") },
        text = {
            Column {
                Text(c.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
                Spacer(Modifier.height(12.dp))
                // 고르면 바로 저장된다
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf("출근길", "퇴근길", "집", "학교", "본가").forEach { n ->
                        Box(Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant)
                            .clickable(role = Role.Button) { onSave(n) }.padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
                            Text(n, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                OutlinedTextField(text, { text = it.take(20) }, Modifier.fillMaxWidth(), placeholder = { Text("직접 입력") }, singleLine = true, shape = RoundedCornerShape(14.dp))
            }
        },
        confirmButton = { TextButton(onClick = { onSave(text) }) { Text("저장") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("취소") } },
    )
}

@Composable
private fun EmptyHome() {
    Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 40.dp)) {
        Text("어디서 내리세요?", style = MaterialTheme.typography.displaySmall, modifier = Modifier.semantics { heading() })
        Spacer(Modifier.height(12.dp))
        Text("내릴 곳만 고르면 타는 역과 환승은 알아서 찾고, 내릴 때 울려서 알려드려요.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
