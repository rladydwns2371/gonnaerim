package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.RouteCard
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.theme.extra

/** 홈 = 저장된 길을 한 번에 출발하는 곳. 새 목적지 검색은 엄지가 닿는 아래쪽에 둔다. */
@Composable
fun HomeScreen(vm: AppViewModel, onOpenSettings: () -> Unit, onStart: (RouteCard) -> Unit, onAddShortcut: (RouteCard) -> Unit) {
    val home by vm.home.collectAsStateWithLifecycle()
    val search by vm.search.collectAsStateWithLifecycle()
    var searching by rememberSaveable { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<RouteCard?>(null) }

    if (searching || search.query.isNotBlank()) {
        SearchScreen(vm, "어디서 내리세요?", onBack = { searching = false; vm.clearSearch() },
            onStation = { searching = false; vm.chooseStation(it) }, onPlace = { searching = false; vm.choosePlace(it) })
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 12.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                AppIcon(R.drawable.ic_stat_gonnaerim, null, tint = MaterialTheme.colorScheme.onPrimary, size = 18.dp)
            }
            Spacer(Modifier.width(8.dp))
            Text("곧내림", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, "설정", tint = MaterialTheme.extra.muted) }
        }
        val h = home
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            when {
                h == null -> Unit // 저장 데이터·노선 읽는 중(수백 ms)
                h.best == null -> EmptyHome()
                else -> {
                    Spacer(Modifier.height(20.dp))
                    BestRoute(h.best, onStart = { onStart(h.best) }) { RouteMenu(vm, h.best, onRename = { renaming = h.best }, onAddShortcut, onStart) }
                    if (h.others.isNotEmpty()) {
                        SectionLabel("다른 길")
                        h.others.forEach { c ->
                            RouteRow(c, onStart = { onStart(c) }) { RouteMenu(vm, c, onRename = { renaming = c }, onAddShortcut, onStart) }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                }
            }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp).heightIn(min = 64.dp).clip(RoundedCornerShape(20.dp))
                .background(if (h?.best == null) MaterialTheme.colorScheme.primary else MaterialTheme.extra.card)
                .border(1.dp, MaterialTheme.extra.hairline, RoundedCornerShape(20.dp))
                .clickable(role = Role.Button) { searching = true }.padding(horizontal = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val on = if (h?.best == null) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface
            AppIcon(R.drawable.ic_search, null, tint = on)
            Spacer(Modifier.width(12.dp))
            Text("어디서 내리세요?", style = MaterialTheme.typography.titleMedium, color = on)
        }
    }

    renaming?.let { c -> RenameDialog(c, onDismiss = { renaming = null }) { vm.rename(c.route, it); renaming = null } }
}

/** 지금 갈 만한 길 하나. 카드 안의 큰 버튼 한 번으로 출발한다. */
@Composable
private fun BestRoute(c: RouteCard, onStart: () -> Unit, menu: @Composable () -> Unit) {
    Card {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp, top = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(if (c.rail) R.drawable.ic_subway else R.drawable.ic_bus, null, tint = MaterialTheme.colorScheme.primary, size = 22.dp)
                Spacer(Modifier.weight(1f))
                menu()
            }
            Text(c.title, style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(4.dp))
            Text(c.subtitle, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(20.dp))
            PrimaryButton("바로 출발", onClick = onStart)
        }
    }
}

@Composable
private fun RouteRow(c: RouteCard, onStart: () -> Unit, menu: @Composable () -> Unit) {
    Card(onClick = onStart) {
        Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 10.dp, bottom = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(if (c.rail) R.drawable.ic_subway else R.drawable.ic_bus, null, tint = if (c.route.pinned) MaterialTheme.colorScheme.primary else MaterialTheme.extra.muted, size = 22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(c.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(c.subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Text("출발", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(start = 8.dp))
            menu()
        }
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
    Column(Modifier.padding(top = 56.dp)) {
        Text("보던 건 계속 보세요.\n내릴 때 알려드릴게요.", style = MaterialTheme.typography.displaySmall)
        Spacer(Modifier.height(20.dp))
        Text("내릴 곳만 고르면 타는 역과 환승은 자동으로 찾아요. 한 번 간 길은 여기 남아서 다음부터는 한 번만 누르면 출발해요.",
            style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
