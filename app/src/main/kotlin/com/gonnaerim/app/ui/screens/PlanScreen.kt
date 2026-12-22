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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.ChainLeg
import com.gonnaerim.app.ui.Draft
import com.gonnaerim.app.ui.KeyValue
import com.gonnaerim.app.ui.LineBadge
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Segmented
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra

@Composable
fun PlanScreen(vm: AppViewModel, savedAlerts: AlertSettings, onBack: () -> Unit, onStart: () -> Unit) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    var alerts by remember { mutableStateOf(vm.draftAlerts ?: savedAlerts) }
    var pickOrigin by remember { mutableStateOf(false) }
    var addLeg by remember { mutableStateOf(false) }
    val chain by vm.chain.collectAsStateWithLifecycle()
    fun setAlerts(a: AlertSettings) { alerts = a; vm.draftAlerts = a; vm.updateAlerts(a) }
    val d = draft ?: return
    val saved = vm.draftAsSaved()
    val isFav = saved != null && favorites.any { it.routeKey == saved.routeKey }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
            Text("경로 확인", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
            if (saved != null) IconButton(onClick = vm::toggleFavorite) {
                AppIcon(if (isFav) R.drawable.ic_star else R.drawable.ic_star_outline, if (isFav) "자주 가는 길에서 빼기" else "자주 가는 길로 저장",
                    tint = if (isFav) MaterialTheme.colorScheme.primary else MaterialTheme.extra.muted)
            }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            when (d) {
                is Draft.Subway -> SubwayPlan(d, network, onPickOrigin = { pickOrigin = true }, onSwap = vm::swapStations)
                is Draft.Point -> PointPlan(d)
            }
            ChainSection(d, chain, network, onAdd = { addLeg = true }, onRemoveLast = vm::removeLastLeg)
            val hasRail = d is Draft.Subway || chain.any { it is ChainLeg.Rail }
            val hasFree = d is Draft.Point || chain.any { it is ChainLeg.Free }
            if (hasRail) {
                SectionLabel(if (hasFree) "지하철은 몇 역 전에 알려드릴까요?" else "몇 역 전에 알려드릴까요?")
                Segmented(listOf(1, 2, 3), alerts.stopsBefore, { "${it}역 전" }, { setAlerts(alerts.copy(stopsBefore = it)) })
            }
            if (hasFree) {
                SectionLabel(if (hasRail) "버스·도보는 몇 분 전에 알려드릴까요?" else "몇 분 전에 알려드릴까요?")
                Segmented(listOf(2, 3, 5), alerts.minutesBefore, { "${it}분 전" }, { setAlerts(alerts.copy(minutesBefore = it)) })
            }
            Spacer(Modifier.height(8.dp))
            Text("도착할 때는 무음 모드에서도 알람이 울려요${if (alerts.speak) " · 이어폰을 끼면 음성으로도 알려드려요" else ""}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            Spacer(Modifier.height(24.dp))
        }
        val ready = when (d) { is Draft.Subway -> d.route != null; is Draft.Point -> d.origin != null }
        Box(Modifier.padding(20.dp)) {
            PrimaryButton(if (ready) "출발 · 알림 켜기" else "준비 중…", onClick = onStart, enabled = ready)
        }
    }

    if (addLeg) AddLegSheet(vm, network, onDone = { addLeg = false })

    if (pickOrigin && d is Draft.Subway) {
        OriginPicker(vm, network, d, onPick = { vm.setOrigin(it); pickOrigin = false }, onDismiss = { pickOrigin = false })
    }
}

@Composable
private fun SubwayPlan(d: Draft.Subway, network: SubwayNetwork?, onPickOrigin: () -> Unit, onSwap: () -> Unit) {
    Card {
        Column(Modifier.padding(vertical = 6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    EndpointRow("타는 역", d.from?.name ?: if (d.locating) "가까운 역 찾는 중…" else "탑승역 고르기", highlight = d.from == null && !d.locating, onClick = onPickOrigin)
                    HorizontalDivider(Modifier.padding(start = 16.dp), color = MaterialTheme.extra.hairline)
                    EndpointRow("내리는 역", d.to.name, highlight = false, onClick = null)
                }
                if (d.from != null) IconButton(onClick = onSwap, modifier = Modifier.padding(end = 4.dp)) {
                    AppIcon(R.drawable.ic_swap, "출발역과 도착역 바꾸기", tint = MaterialTheme.extra.muted)
                }
            }
        }
    }
    d.error?.let { Spacer(Modifier.height(12.dp)); Tip(it) }
    val route = d.route ?: return
    Spacer(Modifier.height(20.dp))
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        KeyValue("정차", "${route.stationCount}역")
        KeyValue("환승", if (route.transferCount == 0) "없음" else "${route.transferCount}회")
        KeyValue("예상 소요", "약 ${TripFormat.minutes(route.totalSeconds)}")
    }
    SectionLabel("경로")
    Card {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            route.legs.forEachIndexed { i, leg ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    LineBadge(leg.line.name, lineColor(leg.line.color))
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text("${leg.stations.first().name} → ${leg.stations.last().name}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val dir = leg.stations.getOrNull(1)?.name
                        Text("${leg.stations.size - 1}역 이동${dir?.let { " · 다음 역 $it 방향" } ?: ""}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
                    }
                }
                if (i < route.legs.lastIndex) Text("${leg.stations.last().name}에서 환승", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
            }
        }
    }
    Spacer(Modifier.height(12.dp))
    Tip("완행 기준이에요. 지하 구간에서 위치가 안 잡히면 시간으로 추정하고, 그때는 알림을 조금 일찍 울려요. 실제 위치와 다르면 이동 화면에서 지금 역을 눌러 바로잡을 수 있어요.")
}

@Composable
private fun EndpointRow(label: String, value: String, highlight: Boolean, onClick: (() -> Unit)?) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(if (onClick != null) MaterialTheme.extra.muted else MaterialTheme.colorScheme.primary))
        Spacer(Modifier.width(14.dp))
        Column {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted)
            Text(value, style = MaterialTheme.typography.titleLarge, color = if (highlight) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
        }
    }
}

@Composable
private fun PointPlan(d: Draft.Point) {
    Card {
        Column(Modifier.padding(18.dp)) {
            Text("내릴 곳", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted)
            Text(d.place.name, style = MaterialTheme.typography.headlineSmall)
            if (d.place.address.isNotBlank()) Text(d.place.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted)
            Spacer(Modifier.height(16.dp))
            when {
                d.locating -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp); Spacer(Modifier.width(8.dp))
                    Text("현재 위치 확인 중…", style = MaterialTheme.typography.bodyMedium)
                }
                d.straightMeters != null -> Text("지금 여기서 직선거리 ${TripFormat.distance(d.straightMeters!!)}", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
        }
    }
    d.error?.let { Spacer(Modifier.height(12.dp)); Tip(it) }
    Spacer(Modifier.height(12.dp))
    Tip("버스 노선 정보 없이 목적지까지 남은 거리와 이동 속도로 알려드려요. 정류장 바로 앞이 아니라 300m쯤 전에 '내리세요' 알림이 와요.")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun OriginPicker(vm: AppViewModel, network: SubwayNetwork?, d: Draft.Subway, onPick: (Station) -> Unit, onDismiss: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var q by remember { mutableStateOf("") }
    val results = remember(q, network) { network?.search(q, 30).orEmpty().filter { it.id != d.to.id } }
    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = state, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 20.dp).fillMaxHeightFraction()) {
            Text("어디서 타세요?", style = MaterialTheme.typography.headlineSmall)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), placeholder = { Text("역 이름 또는 초성") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            LazyColumn {
                if (q.isBlank() && d.nearby.isNotEmpty()) {
                    item { SectionLabel("내 주변 역") }
                    items(d.nearby, key = { it.first.id }) { (st, m) -> StationRow(st, network, trailing = TripFormat.distance(m)) { onPick(st) } }
                }
                items(results, key = { "q" + it.id }) { st -> StationRow(st, network) { onPick(st) } }
            }
        }
    }
}

private fun Modifier.fillMaxHeightFraction() = this.heightIn(min = 420.dp)

/** 갈아타고 이어 가는 구간 목록과 추가 버튼. */
@Composable
private fun ChainSection(d: Draft, chain: List<ChainLeg>, network: SubwayNetwork?, onAdd: () -> Unit, onRemoveLast: () -> Unit) {
    SectionLabel("이어서 가기")
    if (chain.isNotEmpty()) {
        Card {
            Column(Modifier.padding(vertical = 4.dp)) {
                chain.forEachIndexed { i, leg ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 52.dp), color = MaterialTheme.extra.hairline)
                    Row(Modifier.fillMaxWidth().heightIn(min = 60.dp).padding(start = 16.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(if (leg is ChainLeg.Rail) R.drawable.ic_subway else R.drawable.ic_bus, null, tint = MaterialTheme.extra.muted, size = 22.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f).padding(vertical = 8.dp)) {
                            Text("${leg.endName}에서 내리기", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            val sub = when (leg) {
                                is ChainLeg.Rail -> "지하철 · ${leg.from.name}에서 타요 · ${leg.route.stationCount}역" +
                                    if (leg.route.transferCount > 0) " · 환승 ${leg.route.transferCount}회" else ""
                                is ChainLeg.Free -> "버스·도보 · 직선거리 ${TripFormat.distance(leg.straightMeters)}"
                            }
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        if (i == chain.lastIndex) IconButton(onClick = onRemoveLast) {
                            AppIcon(R.drawable.ic_close, "이 구간 빼기", tint = MaterialTheme.extra.muted, size = 20.dp)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
    val from = chain.lastOrNull()?.endName ?: when (d) { is Draft.Subway -> d.to.name; is Draft.Point -> d.place.name }
    Card(onClick = onAdd) {
        Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(R.drawable.ic_add, null, tint = MaterialTheme.colorScheme.primary, size = 22.dp)
            Spacer(Modifier.width(14.dp))
            Column {
                Text("${from}에서 갈아타고 더 가기", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("지하철역이나 버스로 갈 장소를 골라요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            }
        }
    }
    if (chain.isNotEmpty()) {
        Spacer(Modifier.height(10.dp))
        Tip("갈아타는 곳마다 알려드려요. 지하철은 역 기준, 버스·도보는 내릴 곳까지 남은 직선거리 기준이에요.")
    }
}

/** 이어 갈 곳 검색: 역을 고르면 지하철, 장소를 고르면 버스·도보(좌표) 구간. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddLegSheet(vm: AppViewModel, network: SubwayNetwork?, onDone: () -> Unit) {
    val state = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val search by vm.legSearch.collectAsStateWithLifecycle()
    var error by remember { mutableStateOf<String?>(null) }
    fun close() { vm.clearLegSearch(); onDone() }
    ModalBottomSheet(onDismissRequest = ::close, sheetState = state, containerColor = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 20.dp).fillMaxHeightFraction()) {
            Text("어디서 내리세요?", style = MaterialTheme.typography.headlineSmall)
            Text("역을 고르면 지하철, 장소를 고르면 버스·도보로 이어요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            Spacer(Modifier.height(12.dp))
            OutlinedTextField(search.query, vm::setLegQuery, Modifier.fillMaxWidth(), placeholder = { Text("역 이름, 장소, 주소") }, singleLine = true, shape = RoundedCornerShape(16.dp))
            error?.let { Spacer(Modifier.height(8.dp)); Tip(it) }
            LazyColumn {
                if (search.stations.isNotEmpty()) item { SectionLabel("지하철역") }
                items(search.stations, key = { "s" + it.id }) { st ->
                    StationRow(st, network) { val e = vm.addLegStation(st); if (e == null) close() else error = e }
                }
                if (search.places.isNotEmpty() || search.placesLoading) item { SectionLabel("장소 · 버스·도보") }
                if (search.placesLoading && search.places.isEmpty()) item {
                    Text("찾는 중…", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(vertical = 12.dp))
                }
                items(search.places, key = { "p" + it.address + it.point }) { pl ->
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 56.dp)
                            .clickable(role = Role.Button) { val e = vm.addLegPlace(pl); if (e == null) close() else error = e }
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppIcon(R.drawable.ic_bus, null, tint = MaterialTheme.extra.muted, size = 20.dp)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            if (pl.address.isNotBlank()) Text(pl.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
                search.placesError?.let { item { Tip(it) } }
            }
        }
    }
}
