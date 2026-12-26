package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.Color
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
import com.gonnaerim.app.domain.JourneyPlanner
import com.gonnaerim.app.domain.RouteKind
import com.gonnaerim.app.domain.Spot
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Draft
import com.gonnaerim.app.ui.LineMark
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.TRACK_TEXT
import com.gonnaerim.app.ui.TRACK_X
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.TrackLine
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra
import com.gonnaerim.app.ui.track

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
            onStation = { addVia = false; vm.addVia(Spot(it.name, it.point, it.id)) }, onPlace = { addVia = false; vm.addVia(Spot(it.name, it.point)) }, mapAction = "여기서 갈아타기")
        return
    }

    val scroll = rememberScrollState()
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
        }
        Column(Modifier.weight(1f).verticalScroll(scroll)) {
            Text("${d.dest.name}까지", style = MaterialTheme.typography.displaySmall, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(horizontal = 20.dp).semantics { heading() })
            Text(summary(d), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 4.dp))
            Spacer(Modifier.height(20.dp))

            RouteDiagram(d, network, onPickOrigin = { pickOrigin = true }, onRemoveVia = vm::removeVia)

            Column(Modifier.padding(horizontal = 20.dp)) {
                if (!locationGranted && !d.pickedOrigin) {
                    Spacer(Modifier.height(16.dp))
                    Tip("위치를 허용하면 타는 역도 알아서 찾아요. 위치는 이 휴대폰 안에서만 쓰여요.")
                    TextButton(onClick = onAskLocation, contentPadding = PaddingValues(vertical = 12.dp)) { Text("위치 허용하기") }
                }
                d.error?.let { Spacer(Modifier.height(16.dp)); Tip(it, color = MaterialTheme.extra.estimate) }
            }

            if (d.options.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button) { addVia = true }.padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.width(TRACK_X * 2), contentAlignment = Alignment.Center) { AppIcon(R.drawable.ic_add, null, tint = MaterialTheme.extra.muted, size = 20.dp) }
                    Spacer(Modifier.width(TRACK_TEXT - TRACK_X * 2))
                    Text("다른 곳에서 갈아타기", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (d.options.size > 1) {
                SectionLabel("다른 방법", Modifier.padding(horizontal = 20.dp))
                d.options.forEachIndexed { i, o -> if (i != d.selected) OtherOption(o, d) { vm.select(i) } }
            }
            Spacer(Modifier.height(16.dp))
        }
        // 아래로 더 있을 때만 경계를 보여준다
        if (scroll.canScrollForward) HorizontalDivider(color = MaterialTheme.extra.hairline)
        Column(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 20.dp)) {
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onOpenSettings),
                verticalAlignment = Alignment.CenterVertically) {
                Text(alertSummary(alerts, d.option), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.weight(1f))
                Text("바꾸기", style = MaterialTheme.typography.labelMedium, modifier = Modifier.padding(start = 12.dp))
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

/** 제목 아래 한 줄: 얼마나 걸리고 몇 번 갈아타는지. */
private fun summary(d: Draft): String {
    val o = d.option ?: return d.address.ifBlank { if (d.locating) "가는 길을 찾고 있어요" else "어디서 타는지 알려주세요" }
    // 버스는 노선을 모르므로 시간을 말하지 않는다
    if (o.kind == RouteKind.DIRECT) return "버스·택시 · ${TripFormat.distance(o.plan.totalMeters)}"
    // 역까지 오가는 시간이 섞여 있으면 밝힌다
    val walk = ((o.totalSeconds - o.plan.totalSeconds) / 60).toInt()
    return "약 ${TripFormat.minutes(o.totalSeconds)} · " + (if (o.transfers == 0) "환승 없음" else "환승 ${o.transfers}번") + if (walk >= 3) " · 걷기 ${walk}분 포함" else ""
}

/** 타는 곳부터 내리는 곳까지를 한 줄기로. 길을 찾기 전에도 같은 모양이라 화면이 튀지 않는다. */
@Composable
private fun RouteDiagram(d: Draft, network: SubwayNetwork?, onPickOrigin: () -> Unit, onRemoveVia: (Int) -> Unit) {
    val o = d.option
    val ink = MaterialTheme.colorScheme.onSurface
    val quiet = MaterialTheme.colorScheme.outline
    val legs = o?.plan?.legViews().orEmpty()
    fun lineOf(l: LegView) = if (l.free) TrackLine(quiet, dashed = true) else TrackLine(lineColor(network?.lines?.get(l.lineId)?.color))
    val board = o?.takeIf { it.usesRail && !it.plan.segmentIsFree(0) }?.plan?.stops?.first()
    val first = legs.firstOrNull()?.let(::lineOf) ?: TrackLine(quiet, dashed = true)

    // 타는 곳
    val origin = when {
        d.pickedOrigin -> d.origin!!.name
        board != null -> board.name
        d.origin != null -> "현재 위치"
        d.locating -> "현재 위치 찾는 중…"
        else -> "타는 역"
    }
    val far = if (!d.pickedOrigin && board != null && d.origin != null) "여기서 ${TripFormat.distance(distanceMeters(d.origin.point, board.point))}" else null
    TrackNode(origin, far, null, first, first.color, Modifier.clickable(role = Role.Button, onClickLabel = "타는 역 바꾸기", onClick = onPickOrigin)) {
        Text(if (d.origin == null && !d.locating) "고르기" else "바꾸기", style = MaterialTheme.typography.labelMedium)
    }
    if (legs.isEmpty()) TrackNode(d.dest.name, null, first, null, ink)

    val shownVias = mutableSetOf<Int>()
    legs.forEachIndexed { i, leg ->
        val line = lineOf(leg)
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(horizontal = 20.dp).track(line, line, null, false, Color.Transparent).padding(start = TRACK_TEXT), verticalAlignment = Alignment.CenterVertically) {
            val rail = leg.lineId?.let { network?.lines?.get(it) }
            if (rail != null) LineMark(rail.name, line.color)
            else if (!leg.walk) AppIcon(R.drawable.ic_bus, null, tint = MaterialTheme.colorScheme.onSurfaceVariant, size = 20.dp)
            if (!leg.walk) Spacer(Modifier.width(8.dp))
            Text(when {
                leg.walk -> "걸어서 ${TripFormat.distance(leg.meters)}"
                leg.free -> "버스·택시로 ${TripFormat.distance(leg.meters)}"
                else -> (leg.next?.takeIf { leg.stops > 1 }?.let { "$it 방향 · " } ?: "") + "${leg.stops}역"
            }, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        val last = i == legs.lastIndex
        val below = legs.getOrNull(i + 1)?.let(::lineOf)
        val via = if (last) -1 else d.vias.indices.firstOrNull { it !in shownVias && d.vias[it].name == leg.to } ?: -1
        if (via >= 0) shownVias += via
        val note = when {
            !last -> if (leg.free || legs[i + 1].free) "내려서 이동" else "환승"
            o!!.kind == RouteKind.DIRECT || o.kind == RouteKind.RAIL_BUS -> "남은 거리로 알려드려요"
            o.walkToDestMeters > 150 -> "내려서 ${TripFormat.distance(o.walkToDestMeters)} 걸어요"
            else -> null
        }
        TrackNode(leg.to, note, line, below, if (last) ink else below?.color ?: line.color) {
            if (via >= 0) IconButton(onClick = { onRemoveVia(via) }) { AppIcon(R.drawable.ic_close, "${leg.to} 빼기", tint = MaterialTheme.extra.muted, size = 20.dp) }
        }
    }
    // 노선도에 드러나지 않은 갈아탈 곳(길을 못 찾았을 때 포함)도 뺄 수 있어야 한다
    d.vias.forEachIndexed { i, v ->
        if (i !in shownVias) Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 20.dp + TRACK_TEXT, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("${v.name}에서 갈아타기", style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
            IconButton(onClick = { onRemoveVia(i) }) { AppIcon(R.drawable.ic_close, "${v.name} 빼기", tint = MaterialTheme.extra.muted, size = 20.dp) }
        }
    }
}

@Composable
private fun TrackNode(name: String, note: String?, above: TrackLine?, below: TrackLine?, color: Color, modifier: Modifier = Modifier, trailing: @Composable () -> Unit = {}) {
    Row(modifier.fillMaxWidth().heightIn(min = 52.dp).padding(horizontal = 20.dp).track(above, below, color, true, MaterialTheme.colorScheme.background).padding(start = TRACK_TEXT),
        verticalAlignment = Alignment.CenterVertically) {
        Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
            Text(name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
            note?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, maxLines = 1, modifier = Modifier.padding(start = 8.dp)) }
        }
        trailing()
    }
}

/** 고르지 않은 방법은 한 줄로만. 누르면 위 노선도가 그 길로 바뀐다. */
@Composable
private fun OtherOption(o: JourneyOption, d: Draft, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min = 56.dp).clickable(role = Role.Button, onClickLabel = "이 길로 바꾸기", onClick = onSelect).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
        val hasBus = d.options.any { it.kind == RouteKind.RAIL_BUS }
        val name = when {
            o.kind == RouteKind.DIRECT -> "버스·택시로 바로"
            o.kind == RouteKind.RAIL_BUS -> "지하철에서 내려 버스로"
            hasBus && o.kind == RouteKind.FASTEST && o.walkToDestMeters >= JourneyPlanner.BUS_INSTEAD_OF_WALK_M -> "지하철에서 내려 걷기"
            o.transfers == 0 -> "지하철, 환승 없음"
            o.transfers < (d.option?.transfers ?: 0) -> "환승이 적은 지하철, ${o.transfers}번"
            else -> "지하철, 환승 ${o.transfers}번"
        }
        Text(name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
        Text(if (o.kind == RouteKind.DIRECT) TripFormat.distance(o.plan.totalMeters) else "약 ${TripFormat.minutes(o.totalSeconds)}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}
