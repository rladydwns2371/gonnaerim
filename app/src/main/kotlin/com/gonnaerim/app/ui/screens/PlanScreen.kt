package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.JourneyOption
import com.gonnaerim.app.domain.RouteKind
import com.gonnaerim.app.domain.Spot
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.Draft
import com.gonnaerim.app.ui.LineBadge
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra

/** 길에서 한 덩어리로 보여줄 구간. */
private class LegView(val free: Boolean, val lineId: String?, val from: String, val to: String, val stops: Int, val meters: Double, val walk: Boolean, val next: String?)

private fun TripPlan.legViews(): List<LegView> {
    var start = 0
    return legEnds.map { end ->
        val free = segmentIsFree(end - 1)
        val m = stops[end].cumMeters - stops[start].cumMeters
        LegView(free, stops[end].lineId.takeIf { !free }, stops[start].name, stops[end].name, end - start, m,
            walk = free && stops[end].kind == StopKind.PASS, next = stops.getOrNull(start + 1)?.name).also { start = end }
    }
}

/** 출발 전 확인: 추천 길이 이미 골라져 있어 바로 "출발"을 누르면 된다. */
@Composable
fun PlanScreen(
    vm: AppViewModel, alerts: AlertSettings, locationGranted: Boolean,
    onBack: () -> Unit, onAskLocation: () -> Unit, onOpenSettings: () -> Unit, onStart: () -> Unit,
) {
    val draft by vm.draft.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    var pickOrigin by rememberSaveable { mutableStateOf(false) }
    var addVia by rememberSaveable { mutableStateOf(false) }
    val d = draft ?: return

    if (pickOrigin) {
        SearchScreen(vm, "어디서 타세요?", onBack = { pickOrigin = false; vm.clearSearch() }, onPlace = null, nearby = d.nearby.filter { it.first.id != d.dest.stationId },
            onStation = { pickOrigin = false; vm.clearSearch(); vm.pickOrigin(it) })
        return
    }
    if (addVia) {
        SearchScreen(vm, "어디서 갈아타세요?", onBack = { addVia = false; vm.clearSearch() },
            onStation = { addVia = false; vm.addVia(Spot(it.name, it.point, it.id)) }, onPlace = { addVia = false; vm.addVia(Spot(it.name, it.point)) })
        return
    }

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp)) {
            Text("${d.dest.name}까지", style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            if (d.address.isNotBlank()) Text(d.address, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Spacer(Modifier.height(16.dp))

            OriginRow(d) { pickOrigin = true }
            if (!locationGranted && !d.pickedOrigin) {
                Spacer(Modifier.height(12.dp))
                Tip("위치를 허용하면 타는 역을 자동으로 찾아요. 허용하지 않아도 타는 역을 직접 고르면 길을 볼 수 있어요. 위치는 이 휴대폰 안에서만 쓰여요.")
                TextButton(onClick = onAskLocation) { Text("위치 허용하기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            }
            d.error?.let { Spacer(Modifier.height(12.dp)); Tip(it) }

            if (d.options.isNotEmpty()) {
                SectionLabel(if (d.options.size > 1) "이렇게 갈까요?" else "가는 길")
                d.options.forEachIndexed { i, o ->
                    OptionCard(o, d, network, first = i == 0, selected = i == d.selected, onSelect = { vm.select(i) })
                    Spacer(Modifier.height(8.dp))
                }
                d.vias.forEachIndexed { i, v ->
                    Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${v.name}에서 갈아타기", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
                        IconButton(onClick = { vm.removeVia(i) }) { AppIcon(R.drawable.ic_close, "${v.name} 빼기", tint = MaterialTheme.extra.muted, size = 20.dp) }
                    }
                }
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button) { addVia = true }.padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    AppIcon(R.drawable.ic_add, null, tint = MaterialTheme.extra.muted, size = 20.dp)
                    Spacer(Modifier.width(10.dp))
                    Text("다른 곳에서 갈아타기", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.extra.muted)
                }
            }
            Spacer(Modifier.height(16.dp))
        }
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onOpenSettings).padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically) {
                Text(alertSummary(alerts, d.option), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, modifier = Modifier.weight(1f))
                Text("바꾸기", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.extra.muted)
            }
            PrimaryButton(
                when { d.option != null -> "출발"; d.locating -> "가는 길 찾는 중…"; else -> "타는 역 고르기" },
                onClick = { if (d.option != null) onStart() else pickOrigin = true }, enabled = !d.locating || d.option != null,
            )
        }
    }
}

private fun alertSummary(a: AlertSettings, o: JourneyOption?): String {
    val early = when {
        a.earlyStops == 0 -> ""
        o?.usesRail == false -> "${TripFormat.distance(a.earlyMeters)} 전에 살짝, "
        else -> "${a.earlyStops}역 전에 살짝, "
    }
    return early + "내리기 직전엔 끌 때까지 " + if (a.alarmSound) "울려요" else "진동해요"
}

@Composable
private fun OriginRow(d: Draft, onClick: () -> Unit) {
    val board = d.option?.takeIf { it.usesRail && !it.plan.segmentIsFree(0) }?.plan?.stops?.first()
    val text = when {
        d.pickedOrigin -> d.origin!!.name
        board != null -> board.name
        d.origin != null -> "현재 위치"
        d.locating -> "현재 위치 찾는 중…"
        else -> "타는 역 고르기"
    }
    Card(onClick = onClick) {
        Row(Modifier.heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                val far = if (!d.pickedOrigin && board != null && d.origin != null) " · 여기서 ${TripFormat.distance(distanceMeters(d.origin.point, board.point))}" else ""
                Text((if (board != null || d.pickedOrigin) "타는 역" else "출발하는 곳") + far, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted)
                Text(text, style = MaterialTheme.typography.titleLarge)
            }
            if (d.locating) CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp)
            else if (d.origin != null) Text("바꾸기", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.extra.muted)
        }
    }
}

@Composable
private fun OptionCard(o: JourneyOption, d: Draft, network: SubwayNetwork?, first: Boolean, selected: Boolean, onSelect: () -> Unit) {
    val accent = MaterialTheme.colorScheme.primary
    Card(Modifier.semantics { this.selected = selected }.then(if (selected) Modifier.border(2.dp, accent, MaterialTheme.shapes.large) else Modifier), onClick = onSelect) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AppIcon(if (o.usesRail) R.drawable.ic_subway else R.drawable.ic_bus, null, tint = if (selected) accent else MaterialTheme.extra.muted, size = 22.dp)
                Spacer(Modifier.width(10.dp))
                val name = when {
                    o.kind == RouteKind.DIRECT -> "버스·택시로 바로"
                    o.kind == RouteKind.FEWEST_TRANSFERS && !first -> "환승 적은 지하철"
                    else -> "지하철"
                }
                Text(name + if (o.usesRail) (if (o.transfers == 0) " · 환승 없음" else " · 환승 ${o.transfers}번") else "", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                // 버스는 노선을 모르므로 시간을 말하지 않는다
                Text(if (o.kind == RouteKind.DIRECT) TripFormat.distance(o.plan.totalMeters) else "약 ${TripFormat.minutes(o.totalSeconds)}", style = MaterialTheme.typography.titleMedium)
            }
            if (!selected) return@Column
            Spacer(Modifier.height(12.dp))
            if (o.kind == RouteKind.DIRECT) {
                Text("타는 버스와 상관없이, ${d.dest.name}까지 남은 직선거리로 알려드려요.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                return@Column
            }
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                o.plan.legViews().forEach { leg ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val line = leg.lineId?.let { network?.lines?.get(it) }
                        if (line != null) LineBadge(line.name, lineColor(line.color)) else LineBadge(if (leg.walk) "걷기" else "버스", MaterialTheme.colorScheme.secondary)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(if (leg.free) "${leg.to}까지" else "${leg.from} → ${leg.to}", style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(if (leg.free) TripFormat.distance(leg.meters) else "${leg.stops}역" + (leg.next?.takeIf { leg.stops > 1 }?.let { " · $it 방향" } ?: ""),
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
                        }
                    }
                }
                val walkMin = ((o.totalSeconds - o.plan.totalSeconds) / 60).toInt()
                if (walkMin >= 3) Text("역까지 오가는 약 ${walkMin}분을 더한 시간이에요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
                if (o.walkToDestMeters > 150) Text("${o.plan.destination.name}에서 내려 ${TripFormat.distance(o.walkToDestMeters)} 걸어요", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
