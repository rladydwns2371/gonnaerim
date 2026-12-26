package com.gonnaerim.app.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.service.TripStatus
import com.gonnaerim.app.ui.ConfidenceLabel
import com.gonnaerim.app.ui.MiniMap
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.RouteProgressBar
import com.gonnaerim.app.ui.TRACK_TEXT
import com.gonnaerim.app.ui.TRACK_X
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.TrackLine
import com.gonnaerim.app.ui.VehicleBadge
import com.gonnaerim.app.ui.VehicleTrack
import com.gonnaerim.app.ui.theme.extra
import com.gonnaerim.app.ui.track
import kotlin.math.roundToInt

/**
 * 이동 중. 위쪽 한 덩어리만 보면 되게 한다: 멀 때는 남은 역·거리, 다 와 가면 바탕색이 바뀌고 내릴 곳 이름이 커진다.
 * 아래 노선도는 어디쯤인지 궁금하거나 위치를 바로잡을 때만 본다.
 */
@Composable
fun TripScreen(
    status: TripStatus, notice: String?, lineColorOf: (String?) -> Color,
    onStop: () -> Unit, onAnchor: (Int) -> Unit, onDeparted: () -> Unit, onOpenMap: () -> Unit,
) {
    val plan = status.plan
    val p = status.progress
    if (p.arrived) { Arrived(plan.destination.name, onStop); return }
    var confirmStop by remember { mutableStateOf(false) }
    var anchorCandidate by remember { mutableStateOf<Int?>(null) }
    val hasStops = plan.mode != TripMode.POINT

    Column(Modifier.fillMaxSize()) {
        HeroBlock(status, lineColorOf)
        Column(Modifier.padding(horizontal = 20.dp)) {
            if (p.beforeDeparture) {
                Spacer(Modifier.height(16.dp))
                Box(
                    Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.large).border(1.5.dp, MaterialTheme.colorScheme.onSurface, MaterialTheme.shapes.large)
                        .clickable(role = Role.Button, onClick = onDeparted),
                    contentAlignment = Alignment.Center,
                ) { Text("방금 탔어요", style = MaterialTheme.typography.labelLarge) }
                Text("지하에서 탔다면 눌러 주세요. 더 정확해져요.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, modifier = Modifier.padding(top = 8.dp))
            }
            notice?.let { Spacer(Modifier.height(12.dp)); Tip(it, color = MaterialTheme.extra.estimate) }
        }

        if (hasStops) {
            StopList(status, lineColorOf, Modifier.weight(1f)) { anchorCandidate = it }
        } else {
            Column(Modifier.weight(1f).padding(horizontal = 20.dp)) {
                Spacer(Modifier.height(20.dp))
                VehicleTrack(plan, p, status.moving, lineColorOf)
                Spacer(Modifier.height(20.dp))
                MiniMap(
                    plan = plan, current = status.currentPoint, isEstimate = status.currentIsEstimate, accuracyM = status.fixAccuracyM,
                    passedIndex = p.segment, lineColorOf = lineColorOf,
                    modifier = Modifier.fillMaxWidth().weight(1f, fill = false).heightIn(min = 160.dp, max = 300.dp).fillMaxSize(),
                    description = "경로 약도. ${if (status.currentIsEstimate) "추정 위치" else "현재 위치"}가 표시돼 있어요",
                )
            }
        }

        Column(Modifier.navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 8.dp)) {
            Text("앱을 닫아도 계속 알려드려요", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                val flush = PaddingValues(vertical = 12.dp)
                TextButton(onClick = onOpenMap, modifier = Modifier.heightIn(min = 48.dp), contentPadding = flush) { Text("지도 앱에서 보기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurface) }
                TextButton(onClick = { confirmStop = true }, modifier = Modifier.heightIn(min = 48.dp), contentPadding = flush) { Text("이동 종료", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.muted) }
            }
        }
    }

    if (confirmStop) AlertDialog(
        onDismissRequest = { confirmStop = false },
        title = { Text("이동을 끝낼까요?") },
        text = { Text("위치 추적과 하차 알림이 꺼져요.") },
        confirmButton = { TextButton(onClick = { confirmStop = false; onStop() }) { Text("끝내기") } },
        dismissButton = { TextButton(onClick = { confirmStop = false }) { Text("계속 이동") } },
    )
    anchorCandidate?.let { idx ->
        AlertDialog(
            onDismissRequest = { anchorCandidate = null },
            title = { Text("지금 ${plan.stops[idx].name}에 있나요?") },
            text = { Text("이곳을 기준으로 남은 역과 알림 시점을 다시 계산해요.") },
            confirmButton = { TextButton(onClick = { anchorCandidate = null; onAnchor(idx) }) { Text("네, 여기예요") } },
            dismissButton = { TextButton(onClick = { anchorCandidate = null }) { Text("아니요") } },
        )
    }
}

@Composable
private fun HeroBlock(status: TripStatus, lineColorOf: (String?) -> Color) {
    val plan = status.plan
    val p = status.progress
    val hero = TripFormat.hero(plan, p)
    val brand = MaterialTheme.colorScheme.primary
    val scheme = MaterialTheme.colorScheme
    val bg by animateColorAsState(if (hero.near) scheme.primaryContainer else scheme.background, tween(500), label = "near")
    val ink = if (hero.near) scheme.onPrimaryContainer else scheme.onSurface
    val quiet = if (hero.near) scheme.onPrimaryContainer else scheme.onSurfaceVariant
    val fraction by animateFloatAsState(p.fraction.toFloat().coerceIn(0f, 1f), tween(900), label = "progress")

    Column(Modifier.fillMaxWidth().background(bg).statusBarsPadding().padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 16.dp)) {
        Column(Modifier.semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Polite }) {
            Text(hero.lead, style = MaterialTheme.typography.headlineSmall, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            // 이름이 길면 줄여서라도 한눈에 들어오게
            val big = MaterialTheme.typography.displayLarge.let { if (hero.big.length > 5) it.copy(fontSize = it.fontSize * 0.66f, lineHeight = it.lineHeight * 0.7f) else it }
            Text(hero.big, style = big, color = ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            hero.sub?.let { Text(it, style = MaterialTheme.typography.titleLarge, color = if (hero.near) ink else quiet, fontWeight = if (hero.near) FontWeight.Bold else FontWeight.Medium) }
        }
        Spacer(Modifier.height(16.dp))
        if (plan.mode != TripMode.POINT) {
            val total = plan.totalMeters.coerceAtLeast(1.0)
            var from = 0.0
            RouteProgressBar(fraction, plan.legEnds.map { i ->
                val len = ((plan.stops[i].cumMeters - from) / total).toFloat()
                from = plan.stops[i].cumMeters
                len to if (plan.segmentIsFree(i - 1)) brand else lineColorOf(plan.stops[i].lineId)
            })
            Spacer(Modifier.height(10.dp))
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            val eta = TripFormat.eta(plan, p, status.updatedAtMs)
            eta?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = quiet, modifier = Modifier.weight(1f)) }
            if (hero.near && p.confidence == Confidence.GPS) return@Row // 다 왔을 때는 할 일만
            ConfidenceLabel(p.confidence, p.awaitingFirstFix, Modifier.padding(start = if (eta != null) 8.dp else 0.dp))
        }
    }
}

/** 세로 노선도. 탈것이 실제 진행만큼 역 사이를 내려간다. 역을 누르면 지금 위치를 바로잡는다. */
@Composable
private fun StopList(status: TripStatus, lineColorOf: (String?) -> Color, modifier: Modifier, onPick: (Int) -> Unit) {
    val plan = status.plan
    val p = status.progress
    val listState = rememberLazyListState()
    LaunchedEffect(p.passedIndex) { listState.animateScrollToItem((p.passedIndex - 1).coerceAtLeast(0)) }
    val scheme = MaterialTheme.colorScheme
    val passedColor = scheme.outlineVariant
    fun line(seg: Int, passed: Boolean): TrackLine? {
        if (seg !in 0 until plan.stops.lastIndex) return null
        val free = plan.segmentIsFree(seg)
        return TrackLine(if (passed) passedColor else if (free) scheme.primary else lineColorOf(plan.stops[seg + 1].lineId), dashed = free)
    }
    val here = p.passedIndex
    val between = plan.stops.getOrNull(here + 1)?.let { next ->
        val a = plan.stops[here].cumMeters
        ((p.alongMeters - a) / (next.cumMeters - a).coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
    } ?: 0f

    LazyColumn(modifier, state = listState, contentPadding = PaddingValues(top = 8.dp, bottom = 12.dp)) {
        itemsIndexed(plan.stops, key = { i, s -> "$i${s.name}" }) { i, s ->
            val passed = i < here || (i == here && between > 0.15f)
            val major = s.kind != StopKind.PASS
            var h by remember { mutableIntStateOf(0) }
            // 탈것이 다음 줄 위로 내려가므로 지금 줄을 맨 위에 그린다
            Box(Modifier.zIndex(if (i == here) 1f else 0f).onSizeChanged { h = it.height }) {
                Row(
                    Modifier.fillMaxWidth().heightIn(min = 52.dp)
                        .clickable(role = Role.Button, onClickLabel = "지금 여기로 바로잡기") { onPick(i) }
                        .semantics { stateDescription = if (i == here) "지금 위치" else if (passed) "지나온 곳" else "" }
                        .padding(horizontal = 20.dp)
                        .track(line(i - 1, passed || i == here), line(i, i < here || (i == here && between >= 0.5f)), if (passed) passedColor else line(i - 1, false)?.color ?: line(i, false)!!.color, major, scheme.background)
                        .padding(start = TRACK_TEXT),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        s.name, Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                        style = if (major) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
                        fontWeight = if (major) FontWeight.Bold else FontWeight.Normal,
                        color = if (passed) MaterialTheme.extra.muted else scheme.onSurface,
                    )
                    roleOf(plan, p, i)?.let {
                        Text(it, style = MaterialTheme.typography.labelLarge, color = if (i == p.legTargetIndex) scheme.primary else MaterialTheme.extra.muted)
                    }
                }
                if (i == here) VehicleBadge(
                    p.onFreeLeg, line(p.segment, false)!!.color, p.confidence == Confidence.ESTIMATED, status.moving,
                    Modifier.align(Alignment.CenterStart).padding(start = 20.dp + TRACK_X - 16.dp).offset { IntOffset(0, (between * h).roundToInt()) },
                )
            }
        }
        item {
            Text("위치가 다르면 지금 있는 역을 눌러 주세요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, modifier = Modifier.padding(start = 20.dp + TRACK_TEXT, top = 12.dp))
        }
    }
}

private fun roleOf(plan: TripPlan, p: TripProgress, i: Int): String? = when {
    i < p.passedIndex -> null
    i == plan.stops.lastIndex -> "내려요"
    plan.stops[i].kind != StopKind.TRANSFER -> null
    plan.segmentIsFree(i - 1) || plan.segmentIsFree(i) -> "내려서 이동"
    else -> "환승"
}

@Composable
private fun Arrived(name: String, onDone: () -> Unit) {
    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(horizontal = 20.dp)) {
        Column(Modifier.weight(1f).padding(top = 20.dp).semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Assertive }) {
            Text(name, style = MaterialTheme.typography.displayLarge.copy(fontSize = MaterialTheme.typography.displayLarge.fontSize * 0.75f, lineHeight = MaterialTheme.typography.displayLarge.lineHeight * 0.8f))
            Text("도착했어요", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        PrimaryButton("이동 마치기", onClick = onDone, modifier = Modifier.padding(bottom = 20.dp))
    }
}
