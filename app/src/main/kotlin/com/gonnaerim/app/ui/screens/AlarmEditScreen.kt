package com.gonnaerim.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.Direction
import com.gonnaerim.app.ui.AlarmDraft
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.LegDraft
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Segmented
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.theme.extra

/** 무엇을 고르는 중인지: 내릴 곳 또는 갈아타는 곳. */
private enum class Picking { GO, BACK, GO_VIA, BACK_VIA }

/** 매일 알림 하나를 정한다: 횟수, 내릴 곳, 요일. 시각은 묻지 않는다. */
@Composable
fun AlarmEditScreen(vm: AppViewModel, d: AlarmDraft, onSave: () -> Unit, onStartNow: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf<Picking?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    picking?.let { p ->
        val via = p == Picking.GO_VIA || p == Picking.BACK_VIA
        val dir = if (p == Picking.GO || p == Picking.GO_VIA) Direction.GO else Direction.BACK
        SearchScreen(
            vm, if (via) "또 어디서 울릴까요?" else if (dir == Direction.GO) "갈 때 어디서 내리세요?" else "올 때 어디서 내리세요?",
            onBack = { picking = null; vm.clearSearch() },
            onStation = { picking = null; vm.pickStation(dir, it, via) }, onPlace = { picking = null; vm.pickPlace(dir, it, via) },
            mapAction = if (via) ALSO_HERE else "여기서 울림",
            // 내릴 곳을 이미 정했으면, 바꾸지 않고 울릴 곳을 더할 수도 있다
            onAlso = if (!via && (if (dir == Direction.GO) d.go else d.back).dest != null) { p2 -> picking = null; vm.pickPlace(dir, p2, via = true) } else null,
        )
        return
    }
    BackHandler { vm.closeEdit() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::closeEdit) { AppIcon(R.drawable.ic_back, "뒤로") }
            Text(if (d.isNew) "새 알림" else "알림 고치기", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (!d.isNew) TextButton(onClick = { confirmDelete = true }) { Text("삭제") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SectionLabel("하루에 몇 번 울릴까요?")
            Segmented(listOf(false, true), d.twice, { if (it) "2번 · 갈 때, 올 때" else "1번 · 갈 때만" }, { v -> vm.updateEdit { it.copy(twice = v) } })

            LegEditor(if (d.twice) "갈 때 내릴 곳" else "내릴 곳", d.go, onPick = { picking = Picking.GO }, onVia = { picking = Picking.GO_VIA }) { l -> vm.updateEdit { it.copy(go = l) } }
            if (d.twice) LegEditor("올 때 내릴 곳", d.back, onPick = { picking = Picking.BACK }, onVia = { picking = Picking.BACK_VIA }) { l -> vm.updateEdit { it.copy(back = l) } }

            SectionLabel("울리는 요일")
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WEEKDAYS.forEachIndexed { i, w -> Day(w, i + 1 in d.days, Modifier.weight(1f)) { on -> vm.updateEdit { it.copy(days = if (on) it.days + (i + 1) else it.days - (i + 1)) } } }
            }

            SectionLabel("이름")
            OutlinedTextField(d.name, { v -> vm.updateEdit { it.copy(name = v.take(12)) } }, Modifier.fillMaxWidth(), placeholder = { Text("출근") }, singleLine = true, shape = MaterialTheme.shapes.medium)

            Spacer(Modifier.height(16.dp))
            Tip("집이나 회사를 나서면 저절로 켜지고, 내릴 때 울리면 그날 그 방향은 끝나요. 지하철 환승역에서도 알려드려요.", color = MaterialTheme.extra.muted)
            if (!d.isNew) TextButton(onClick = onStartNow, modifier = Modifier.padding(top = 8.dp)) { Text("이미 나섰어요 · 지금 켜기") }
            Spacer(Modifier.height(24.dp))
        }
        PrimaryButton(d.missing ?: "저장", onClick = onSave, enabled = d.missing == null, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp))
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("이 알림을 지울까요?") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteEdit() }) { Text("지우기") } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
    )
}

@Composable
private fun LegEditor(title: String, leg: LegDraft, onPick: () -> Unit, onVia: () -> Unit, onChange: (LegDraft) -> Unit) {
    SectionLabel(title)
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceVariant)
            .clickable(role = Role.Button, onClick = onPick).padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(if (leg.dest == null) R.drawable.ic_search else if (leg.byBus) R.drawable.ic_bus else R.drawable.ic_subway, null, tint = MaterialTheme.extra.muted, size = 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(leg.dest?.name ?: "역, 정류장, 장소 찾기", style = if (leg.dest == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
            color = if (leg.dest == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
        if (leg.dest != null) Text("바꾸기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.muted)
    }
    if (leg.dest == null) return
    Spacer(Modifier.height(8.dp))
    Segmented(listOf(false, true), leg.byBus, { if (it) "버스로" else "지하철로" }, { onChange(leg.copy(byBus = it)) })
    leg.vias.forEachIndexed { i, v ->
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${v.name}에서도 울려요", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { onChange(leg.copy(vias = leg.vias.filterIndexed { n, _ -> n != i })) }) { AppIcon(R.drawable.ic_close, "${v.name} 빼기", tint = MaterialTheme.extra.muted, size = 20.dp) }
        }
    }
    TextButton(onClick = onVia) { Text("다른 곳에도 울림 추가") }
}

@Composable
private fun Day(label: String, on: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Box(
        modifier.heightIn(min = 44.dp).aspectRatio(1f, matchHeightConstraintsFirst = false).clip(CircleShape)
            .background(if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant)
            .toggleable(on, role = Role.Checkbox, onValueChange = onChange).semantics { contentDescription = "${label}요일" },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant) }
}
