package com.gonnaerim.app.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.VehicleTrack
import com.gonnaerim.app.ui.theme.colors

/**
 * 지금 타고 있는 것과 어디쯤인지를 한눈에: 노선색 길 위를 열차·버스가 움직인다.
 * 역 목록이 없는 이동(버스·택시로 바로)에서 쓴다. 역이 있는 이동은 세로 노선도 위에 [VehicleBadge]를 올린다.
 */
@Composable
fun VehicleTrack(plan: TripPlan, p: TripProgress, moving: Boolean, lineColorOf: (String?) -> Color, modifier: Modifier = Modifier) {
    val total = plan.totalMeters.coerceAtLeast(1.0)
    val free = plan.segmentIsFree(p.segment)
    val freeColor = MaterialTheme.colors.actionText
    val ink = MaterialTheme.colors.text
    fun segColor(i: Int) = if (plan.segmentIsFree(i)) freeColor else lineColorOf(plan.stops[i + 1].lineId)
    val color = segColor(p.segment)
    val track = MaterialTheme.colors.border
    val card = MaterialTheme.colors.background
    val fraction by animateFloatAsState(p.fraction.toFloat().coerceIn(0f, 1f), tween(900), label = "progress")
    val estimated = p.confidence == Confidence.ESTIMATED
    val vehicle = if (free) "버스" else "지하철"

    BoxWithConstraints(modifier.fillMaxWidth().height(64.dp).semantics(mergeDescendants = true) {
        contentDescription = "$vehicle, 전체 길의 ${(p.fraction * 100).toInt()}퍼센트" + if (estimated) ", 추정" else ""
    }) {
        val badge = 44.dp
        val inset = badge / 2
        val span = maxWidth - badge
        Canvas(Modifier.fillMaxSize()) {
            val y = size.height - 8.dp.toPx()
            val x0 = inset.toPx(); val w = size.width - 2 * x0
            fun x(m: Double) = x0 + (m / total * w).toFloat()
            for (i in 0 until plan.stops.lastIndex) {
                val dash = if (plan.segmentIsFree(i)) PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 8.dp.toPx())) else null
                val a = Offset(x(plan.stops[i].cumMeters), y); val b = Offset(x(plan.stops[i + 1].cumMeters), y)
                drawLine(track, a, b, 6.dp.toPx(), StrokeCap.Round, dash)
            }
            val here = x0 + w * fraction
            for (i in 0 until plan.stops.lastIndex) {
                val a = x(plan.stops[i].cumMeters); val b = minOf(x(plan.stops[i + 1].cumMeters), here)
                if (b > a) drawLine(segColor(i), Offset(a, y), Offset(b, y), 6.dp.toPx(), StrokeCap.Round)
            }
            plan.stops.forEach { s ->
                val key = s.kind == StopKind.TRANSFER || s.kind == StopKind.DESTINATION
                if (!key && plan.stops.size > 24) return@forEach
                val c = Offset(x(s.cumMeters), y)
                if (key) drawCircle(ink, 7.dp.toPx(), c)
                drawCircle(card, (if (key) 4 else 2).dp.toPx(), c)
            }
        }
        VehicleBadge(free, color, estimated, moving, Modifier.offset(x = span * fraction), badge)
    }
}

/** 지금 타고 있는 것. 속이 찬 표식 = 위치로 확인됨, 테두리만 = 시간으로 추정. 실제로 달릴 때만 살짝 흔들린다. */
@Composable
fun VehicleBadge(free: Boolean, color: Color, estimated: Boolean, moving: Boolean, modifier: Modifier = Modifier, size: Dp = 32.dp) {
    val sway = if (moving) {
        val v by rememberInfiniteTransition(label = "sway").animateFloat(-1f, 1f, infiniteRepeatable(tween(if (free) 420 else 640), RepeatMode.Reverse), label = "sway")
        v
    } else 0f
    val shape = RoundedCornerShape(size * 0.28f)
    Box(
        modifier.size(size).graphicsLayer { rotationZ = sway * 1.6f; translationY = -kotlin.math.abs(sway) * 1.5.dp.toPx() }
            .clip(shape).background(if (estimated) MaterialTheme.colors.background else color).border(2.5.dp, color, shape),
        contentAlignment = Alignment.Center,
    ) { AppIcon(if (free) R.drawable.ic_bus else R.drawable.ic_subway, null, tint = if (estimated) color else onLine(color), size = size * 0.62f) }
}
