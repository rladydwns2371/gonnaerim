package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.domain.ProgressEngine
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.service.TripStatus
import com.gonnaerim.app.ui.ConfidencePill
import com.gonnaerim.app.ui.MiniMap
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.RouteProgressBar
import com.gonnaerim.app.ui.theme.extra
import kotlin.math.ceil

@Composable
fun TripScreen(status: TripStatus, lineColorOf: (String?) -> Color, onStop: () -> Unit, onAnchor: (Int) -> Unit, onOpenMap: () -> Unit) {
    val plan = status.plan
    val p = status.progress
    val arrived = status.arrivedAtMs != null || p.arrived
    var confirmStop by remember { mutableStateOf(false) }
    var anchorCandidate by remember { mutableStateOf<Int?>(null) }
    val brand = MaterialTheme.colorScheme.primary

    val (segments, markers) = remember(plan, lineColorOf) { // 노선 데이터가 늦게 로드돼도 색 반영
        val total = plan.totalMeters.coerceAtLeast(1.0)
        val segs = mutableListOf<Pair<Float, Color>>(); val marks = mutableListOf<Float>()
        var start = 0.0
        for (i in plan.legEnds) {
            val s = plan.stops[i]
            segs += ((s.cumMeters - start) / total).toFloat() to (if (plan.segmentIsFree(i - 1)) brand else lineColorOf(s.lineId))
            if (i != plan.stops.lastIndex) marks += (s.cumMeters / total).toFloat()
            start = s.cumMeters
        }
        segs to marks
    }
    val mixed = plan.mode == TripMode.MIXED
    val target = plan.stops[p.legTargetIndex]
    val showStops = plan.mode != TripMode.POINT

    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            val header = when {
                arrived -> "이동 완료 · 3분 뒤 자동으로 끝나요"
                plan.mode == TripMode.SUBWAY -> "지하철로 이동 중"
                mixed && p.onFreeLeg -> "버스·도보 구간 이동 중"
                mixed -> "지하철 구간 이동 중"
                else -> "이동 중"
            }
            Text(header, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.extra.muted, modifier = Modifier.weight(1f))
            TextButton(onClick = { if (arrived) onStop() else confirmStop = true }) { Text("종료", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.muted) }
        }

        Column(Modifier.padding(horizontal = 20.dp)) {
            Text((if (mixed && !arrived) target.name else plan.destination.name) + if (arrived) "" else "까지", style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            if (arrived) {
                Text("도착했어요", style = MaterialTheme.typography.displayLarge, color = brand,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Assertive })
            } else {
                val (big, unit) = when {
                    plan.mode == TripMode.SUBWAY -> "${p.stopsRemaining}" to "역 남음"
                    mixed && !p.onFreeLeg -> "${TripFormat.legStopsLeft(p)}" to "역 남음"
                    else -> {
                        val m = ceil((if (mixed) p.legTargetSeconds else p.remainingSeconds) / 60).toInt().coerceAtLeast(1)
                        "$m" to "분 남음"
                    }
                }
                Row(verticalAlignment = Alignment.Bottom, modifier = Modifier.semantics(mergeDescendants = true) {
                    contentDescription = "$big$unit"; liveRegion = LiveRegionMode.Polite
                }) {
                    Text(big, style = MaterialTheme.typography.displayLarge)
                    Spacer(Modifier.width(6.dp))
                    Text(unit, style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(bottom = 12.dp))
                }
            }
            Spacer(Modifier.height(12.dp))
            RouteProgressBar(if (arrived) 1f else p.fraction.toFloat(), segments, markers)
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (!arrived) ConfidencePill(p.confidence, p.awaitingFirstFix)
                Spacer(Modifier.weight(1f))
                Text("${if (arrived) 100 else (p.fraction * 100).toInt()}%", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.extra.muted)
            }
            Spacer(Modifier.height(10.dp))
            if (!arrived) {
                Text(TripFormat.detail(plan, p, status.updatedAtMs), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (plan.mode == TripMode.POINT || p.onFreeLeg) Text("남은 거리 ${TripFormat.distance(p.legTargetMeters)} · 직선거리 기준", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Spacer(Modifier.height(14.dp))
            MiniMap(
                plan = plan, current = status.currentPoint, isEstimate = status.currentIsEstimate, accuracyM = status.fixAccuracyM,
                passedIndex = if (arrived) plan.stops.lastIndex else p.segment, lineColorOf = lineColorOf,
                modifier = Modifier.fillMaxWidth().height(if (showStops) 170.dp else 260.dp),
                description = "경로 약도. ${if (status.currentIsEstimate) "추정 위치" else "현재 위치"}가 표시돼 있어요",
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(if (status.currentIsEstimate) "약도 · 빈 점은 추정 위치예요" else "약도 · 실제 지도와 모양이 달라요",
                    style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted, modifier = Modifier.weight(1f))
                TextButton(onClick = onOpenMap) { Text("지도 앱에서 보기", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            }
        }

        if (showStops && !arrived) {
            Text(if (mixed) "지금 위치가 다르면 역·지점을 눌러 바로잡아요" else "지금 위치가 다르면 역을 눌러 바로잡아요", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted, modifier = Modifier.padding(start = 20.dp, top = 8.dp, bottom = 4.dp))
            val listState = rememberLazyListState()
            LaunchedEffect(p.passedIndex) { listState.animateScrollToItem((p.passedIndex - 1).coerceAtLeast(0)) }
            LazyColumn(Modifier.weight(1f), state = listState, contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp)) {
                itemsIndexed(plan.stops, key = { i, s -> "$i${s.name}" }) { i, s ->
                    val byFree = i > 0 && plan.segmentIsFree(i - 1)
                    val changesMode = s.kind == StopKind.TRANSFER && (byFree || plan.segmentIsFree(i))
                    // 버스·도보 구간을 가는 중이면 지난 지점을 '지금 여기'로 표시하지 않는다(그 지점을 이미 떠났다)
                    val leftIt = p.onFreeLeg && i == p.passedIndex && p.alongMeters - s.cumMeters > ProgressEngine.AT_STOP_RADIUS_M
                    StopRow(
                        name = s.name, kind = s.kind, passed = i < p.passedIndex || leftIt, current = i == p.passedIndex && !leftIt,
                        color = if (byFree) brand else lineColorOf(s.lineId), first = i == 0, last = i == plan.stops.lastIndex,
                        transferLabel = if (changesMode) "갈아타기" else "환승",
                        onClick = { anchorCandidate = i },
                    )
                }
            }
        } else {
            Spacer(Modifier.weight(1f))
        }

        Box(Modifier.padding(20.dp)) {
            if (arrived) PrimaryButton("이동 마치기", onClick = onStop)
            else Text(
                "알림 창과 잠금 화면에서도 진행 상황을 볼 수 있어요. 앱을 닫아도 계속 알려드려요.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted,
            )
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
private fun StopRow(name: String, kind: StopKind, passed: Boolean, current: Boolean, color: Color, first: Boolean, last: Boolean, transferLabel: String = "환승", onClick: () -> Unit) {
    val muted = MaterialTheme.extra.muted
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(role = Role.Button, onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.width(28.dp).fillMaxHeight(), contentAlignment = Alignment.Center) {
            Column(Modifier.fillMaxHeight(), horizontalAlignment = Alignment.CenterHorizontally) {
                Box(Modifier.width(4.dp).weight(1f).background(if (first) Color.Transparent else if (passed || current) muted.copy(alpha = 0.35f) else color))
                Box(Modifier.width(4.dp).weight(1f).background(if (last) Color.Transparent else if (passed) muted.copy(alpha = 0.35f) else color))
            }
            val dot = when {
                current -> 18.dp
                kind == StopKind.TRANSFER || kind == StopKind.DESTINATION -> 16.dp
                else -> 10.dp
            }
            Box(
                Modifier.size(dot).clip(CircleShape)
                    .background(if (current) MaterialTheme.colorScheme.primary else MaterialTheme.extra.card)
                    .border(3.dp, if (passed) muted.copy(alpha = 0.5f) else if (current) MaterialTheme.colorScheme.primary else color, CircleShape)
            )
        }
        Spacer(Modifier.width(12.dp))
        Text(
            name, modifier = Modifier.weight(1f),
            style = if (current || kind == StopKind.DESTINATION) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyLarge,
            fontWeight = if (current || kind != StopKind.PASS) FontWeight.Bold else FontWeight.Normal,
            color = if (passed) muted else MaterialTheme.colorScheme.onSurface,
        )
        val tag = when {
            current -> "지금 여기"
            kind == StopKind.TRANSFER -> transferLabel
            kind == StopKind.DESTINATION -> "하차"
            else -> null
        }
        tag?.let {
            Text(it, style = MaterialTheme.typography.labelSmall,
                color = if (current) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant).padding(horizontal = 8.dp, vertical = 3.dp))
        }
    }
}

