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
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.VehicleTrack
import com.gonnaerim.app.ui.theme.extra

/**
 * 지금 타고 있는 것과 어디쯤인지를 한눈에: 노선색 길 위를 열차·버스가 움직인다.
 * - 아이콘: 지하철/버스, 바탕색: 지금 타는 노선
 * - 속이 찬 탈것 = 위치로 확인됨, 테두리만 있는 탈것 = 시간으로 추정
 * - 실제로 달리고 있을 때만 살짝 흔들린다(정차·추정 중에는 멈춤). 시스템에서 애니메이션을 끄면 움직이지 않는다.
 */
@Composable
fun VehicleTrack(plan: TripPlan, p: TripProgress, moving: Boolean, lineColorOf: (String?) -> Color, modifier: Modifier = Modifier) {
    val total = plan.totalMeters.coerceAtLeast(1.0)
    val free = plan.segmentIsFree(p.segment)
    val brand = MaterialTheme.colorScheme.primary
    fun segColor(i: Int) = if (plan.segmentIsFree(i)) brand else lineColorOf(plan.stops[i + 1].lineId)
    val color = segColor(p.segment)
    val track = MaterialTheme.colorScheme.surfaceVariant
    val card = MaterialTheme.extra.card
    val fraction by animateFloatAsState(p.fraction.toFloat().coerceIn(0f, 1f), tween(900), label = "progress")
    val estimated = p.confidence == Confidence.ESTIMATED
    val sway = if (moving) {
        val v by rememberInfiniteTransition(label = "sway").animateFloat(-1f, 1f, infiniteRepeatable(tween(if (free) 420 else 640), RepeatMode.Reverse), label = "sway")
        v
    } else 0f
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
                if (key) drawCircle(brand, 7.dp.toPx(), c)
                drawCircle(card, (if (key) 4 else 2).dp.toPx(), c)
            }
        }
        Box(
            Modifier.offset(x = span * fraction).size(badge)
                .graphicsLayer { rotationZ = sway * 1.6f; translationY = -kotlin.math.abs(sway) * 1.5.dp.toPx() }
                .clip(RoundedCornerShape(14.dp)).background(if (estimated) card else color).border(2.5.dp, color, RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) { AppIcon(if (free) R.drawable.ic_bus else R.drawable.ic_subway, null, tint = if (estimated) color else Color.White, size = 26.dp) }
    }
}
