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
import androidx.compose.runtime.key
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
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.PaddingValues
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.AlarmStop
import com.gonnaerim.app.ui.AlarmDraft
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Segmented
import com.gonnaerim.app.ui.Slot
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.theme.colors

/** 매일 알림 하나를 정한다: 출발지(선택), 울릴 곳들과 타는 것, 요일. 시각은 묻지 않는다. */
@Composable
fun AlarmEditScreen(vm: AppViewModel, d: AlarmDraft, onSave: () -> Unit, onStartNow: () -> Unit) {
    var picking by rememberSaveable { mutableStateOf<Slot?>(null) }
    var index by rememberSaveable { mutableStateOf<Int?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    fun pick(slot: Slot, i: Int? = null) { index = i; picking = slot }

    picking?.let { slot ->
        key(slot) { PickScreen(
            vm, when (slot) { Slot.ORIGIN -> "어디서 출발하세요?"; Slot.VIA -> "어디서 갈아타세요?"; Slot.DEST -> "어디로 가세요?" },
            action = when (slot) { Slot.ORIGIN -> "여기서 출발"; Slot.VIA -> ALSO_HERE; Slot.DEST -> "여기서 울림" },
            current = when (slot) { Slot.ORIGIN -> d.origin?.let { AlarmStop(it) }; Slot.VIA -> index?.let(d.vias::getOrNull); Slot.DEST -> d.dest },
            fromHere = slot == Slot.ORIGIN,
            onBack = { picking = null; vm.clearSearch() },
            onPick = {
                vm.pick(slot, index, it.stop())
                // 출발지를 정했으면 이어서 도착지를 고른다
                picking = if (slot == Slot.ORIGIN && d.dest == null) Slot.DEST else null
            },
            // 도착지를 이미 정했으면, 바꾸지 않고 갈아타는 곳을 더할 수도 있다
            onAlso = if (slot == Slot.DEST && d.dest != null) { p -> picking = null; vm.pick(Slot.VIA, null, p.stop()) } else null,
        ) }
        return
    }
    BackHandler { vm.closeEdit() }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = vm::closeEdit) { AppIcon(R.drawable.ic_back, "뒤로") }
            Text(if (d.isNew) "새 알림" else "알림 고치기", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (!d.isNew) TextButton(onClick = { confirmDelete = true }) { Text("삭제", color = MaterialTheme.colors.error) }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            SectionLabel("출발지")
            PlaceBox(d.origin?.name, "어디서든", R.drawable.ic_my_location, onPick = { pick(Slot.ORIGIN) }, onRemove = if (d.origin == null) null else { { vm.updateEdit { it.copy(origin = null) } } })
            if (d.origin == null) Tip("비워 두면 어디서 출발하든 켜져요", Modifier.padding(top = 6.dp))

            d.vias.forEachIndexed { i, v ->
                SectionLabel(if (d.vias.size == 1) "갈아타는 곳" else "갈아타는 곳 ${i + 1}")
                StopEditor(v, onPick = { pick(Slot.VIA, i) }, onRemove = { vm.updateEdit { it.copy(vias = it.vias.filterIndexed { n, _ -> n != i }) } },
                    onChange = { s -> vm.updateEdit { it.copy(vias = it.vias.mapIndexed { n, o -> if (n == i) s else o }) } })
            }
            TextButton(onClick = { pick(Slot.VIA) }, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp), contentPadding = PaddingValues(end = 12.dp)) {
                AppIcon(R.drawable.ic_add, null, tint = MaterialTheme.colors.actionText, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text("갈아타는 곳 추가")
            }

            SectionLabel("도착지", Modifier.padding(top = 0.dp))
            StopEditor(d.dest, onPick = { pick(Slot.DEST) }, onRemove = null, onChange = { s -> vm.updateEdit { it.copy(dest = s) } })

            SectionLabel("울리는 요일")
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                WEEKDAYS.forEachIndexed { i, w -> Day(w, i + 1 in d.days, Modifier.weight(1f)) { on -> vm.updateEdit { it.copy(days = if (on) it.days + (i + 1) else it.days - (i + 1)) } } }
            }

            SectionLabel("이름")
            OutlinedTextField(d.name, { v -> vm.updateEdit { it.copy(name = v.take(AppViewModel.NAME_MAX)) } }, Modifier.fillMaxWidth(), placeholder = { Text("출근") }, singleLine = true, shape = MaterialTheme.shapes.large)

            Spacer(Modifier.height(16.dp))
            Tip("하루에 한 번 울리고, 밤 12시가 지나면 다시 준비돼요. 또 울리게 하려면 목록에서 복제해 주세요. 지하철 환승역은 넣지 않아도 알려드려요.", color = MaterialTheme.colors.muted)
            if (!d.isNew) TextButton(onClick = onStartNow, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp), contentPadding = PaddingValues(end = 12.dp)) { Text("이미 출발했어요 · 지금 켜기") }
            Spacer(Modifier.height(24.dp))
        }
        PrimaryButton(d.missing ?: "저장", onClick = onSave, enabled = d.missing == null, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 20.dp))
    }

    if (confirmDelete) AlertDialog(
        onDismissRequest = { confirmDelete = false },
        title = { Text("이 알림을 지울까요?") },
        confirmButton = { TextButton(onClick = { confirmDelete = false; vm.deleteEdit() }) { Text("지우기", color = MaterialTheme.colors.error) } },
        dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("취소") } },
    )
}

/** 울릴 곳 하나: 이름과, 거기까지 타고 가는 것. 갈아타는 곳과 도착지가 같은 크기다. */
@Composable
private fun StopEditor(stop: AlarmStop?, onPick: () -> Unit, onRemove: (() -> Unit)?, onChange: (AlarmStop) -> Unit) {
    PlaceBox(stop?.place?.name, "역, 정류장, 장소 찾기", if (stop == null) R.drawable.ic_search else if (stop.byBus) R.drawable.ic_bus else R.drawable.ic_subway, onPick, onRemove)
    if (stop == null) return
    Spacer(Modifier.height(8.dp))
    Segmented(listOf(false, true), stop.byBus, { if (it) "버스로" else "지하철로" }, { onChange(stop.copy(byBus = it)) })
}

@Composable
private fun PlaceBox(name: String?, empty: String, icon: Int, onPick: () -> Unit, onRemove: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(MaterialTheme.shapes.large).border(1.dp, MaterialTheme.colors.fieldBorder, MaterialTheme.shapes.large)
            .clickable(role = Role.Button, onClick = onPick).padding(start = 18.dp, end = if (onRemove == null) 18.dp else 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(icon, null, tint = MaterialTheme.colors.muted, size = 22.dp)
        Spacer(Modifier.width(10.dp))
        Text(name ?: empty, style = if (name == null) MaterialTheme.typography.bodyLarge else MaterialTheme.typography.titleLarge,
            color = if (name == null) MaterialTheme.colors.muted else MaterialTheme.colors.text,
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(vertical = 12.dp))
        Spacer(Modifier.width(8.dp))
        Text(if (name == null) "고르기" else "바꾸기", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colors.secondaryAction)
        if (onRemove != null) IconButton(onClick = onRemove) { AppIcon(R.drawable.ic_close, "$name 빼기", tint = MaterialTheme.colors.muted, size = 20.dp) }
    }
}

@Composable
private fun Day(label: String, on: Boolean, modifier: Modifier, onChange: (Boolean) -> Unit) {
    Box(
        modifier.heightIn(min = 44.dp).aspectRatio(1f, matchHeightConstraintsFirst = false).clip(CircleShape)
            .then(if (on) Modifier.background(MaterialTheme.colors.selection) else Modifier.border(1.dp, MaterialTheme.colors.fieldBorder, CircleShape))
            .toggleable(on, role = Role.Checkbox, onValueChange = onChange).semantics { contentDescription = "${label}요일" },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelLarge, color = if (on) MaterialTheme.colors.onSelection else MaterialTheme.colors.muted) }
}
