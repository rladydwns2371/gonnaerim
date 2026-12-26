package com.gonnaerim.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.ui.theme.extra
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min

/**
 * 경로 약도: 앱 안의 역·좌표만으로 그린다(지도 타일을 받지 않으므로 위치가 밖으로 나가지 않는다).
 * 지하철 구간은 노선색 실선, 버스·도보 구간은 점선. 현재 위치는 실측이면 채운 점 + 오차 반경, 추정이면 빈 점.
 */
@Composable
fun MiniMap(
    plan: TripPlan,
    current: GeoPoint,
    isEstimate: Boolean,
    accuracyM: Float?,
    passedIndex: Int,
    lineColorOf: (String?) -> Color,
    modifier: Modifier = Modifier,
    description: String,
) {
    val brand = MaterialTheme.colorScheme.primary
    val muted = MaterialTheme.extra.muted
    val card = MaterialTheme.colorScheme.surfaceVariant
    val ink = MaterialTheme.colorScheme.onSurface
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, color = ink)
    // 현재 위치가 경로에서 아주 멀면(잘못된 신호 등) 약도 범위에 넣지 않는다
    val includeCurrent = remember(plan, current) { plan.stops.minOf { distanceMeters(it.point, current) } < 5_000 }

    Box(modifier.clip(RoundedCornerShape(12.dp)).background(card).semantics { contentDescription = description }) {
        Canvas(Modifier.fillMaxSize()) {
            val pts = plan.stops.map { it.point } + if (includeCurrent) listOf(current) else emptyList()
            val proj = Projection.fit(pts, size.width, size.height, 28.dp.toPx())

            // 구간 선
            for (i in 0 until plan.stops.lastIndex) {
                val a = proj(plan.stops[i].point); val b = proj(plan.stops[i + 1].point)
                val free = plan.segmentIsFree(i)
                val passed = i < passedIndex
                val color = when {
                    passed -> muted.copy(alpha = 0.45f)
                    free -> brand
                    else -> lineColorOf(plan.stops[i + 1].lineId)
                }
                drawLine(
                    color, a, b, strokeWidth = (if (free) 3.dp else 5.dp).toPx(), cap = StrokeCap.Round,
                    pathEffect = if (free) PathEffect.dashPathEffect(floatArrayOf(10.dp.toPx(), 7.dp.toPx())) else null,
                )
            }
            // 역·지점
            plan.stops.forEachIndexed { i, s ->
                val c = proj(s.point)
                val key = s.kind != StopKind.PASS
                val r = (if (key) 6.dp else 3.dp).toPx()
                drawCircle(card, r, c)
                drawCircle(if (i < passedIndex) muted else if (key) ink else muted, r, c, style = Stroke((if (key) 2.5.dp else 1.5.dp).toPx()))
                if (key) label(measurer, s.name, c, labelStyle, card)
            }
            // 현재 위치
            val me = proj(current)
            if (isEstimate) {
                drawCircle(card, 8.dp.toPx(), me)
                drawCircle(brand, 8.dp.toPx(), me, style = Stroke(3.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 3.dp.toPx()))))
            } else {
                accuracyM?.let { acc ->
                    val rPx = (acc * proj.pxPerMeter).toFloat().coerceIn(10.dp.toPx(), size.minDimension / 3)
                    drawCircle(brand.copy(alpha = 0.15f), rPx, me)
                }
                drawCircle(card, 9.dp.toPx(), me)
                drawCircle(brand, 6.5.dp.toPx(), me)
            }
        }
    }
}

private fun DrawScope.label(measurer: androidx.compose.ui.text.TextMeasurer, text: String, at: Offset, style: TextStyle, bg: Color) {
    val layout = measurer.measure(text, style)
    val w = layout.size.width.toFloat(); val h = layout.size.height.toFloat()
    val x = (at.x - w / 2).coerceIn(2f, size.width - w - 2f)
    val y = (at.y + 9.dp.toPx()).let { if (it + h > size.height - 2f) at.y - h - 9.dp.toPx() else it }
    drawRoundRect(bg.copy(alpha = 0.85f), Offset(x - 3f, y - 1f), androidx.compose.ui.geometry.Size(w + 6f, h + 2f),
        androidx.compose.ui.geometry.CornerRadius(6f, 6f))
    drawText(layout, topLeft = Offset(x, y))
}

/** 위경도 → 화면 좌표(등장방형 근사, 북쪽이 위). 모든 점이 [pad] 안쪽에 들어오게 맞춘다. */
private class Projection(
    private val minLon: Double, private val maxLat: Double, private val k: Double,
    private val scale: Double, private val ox: Double, private val oy: Double,
) {
    /** 1m가 몇 px인지(위도 1도 ≈ 111.32km) */
    val pxPerMeter: Double get() = scale / 111_320.0

    operator fun invoke(p: GeoPoint) = Offset(
        (ox + (p.lon - minLon) * k * scale).toFloat(),
        (oy + (maxLat - p.lat) * scale).toFloat(),
    )

    companion object {
        fun fit(points: List<GeoPoint>, w: Float, h: Float, pad: Float): Projection {
            val minLat = points.minOf { it.lat }; val maxLat = points.maxOf { it.lat }
            val minLon = points.minOf { it.lon }; val maxLon = points.maxOf { it.lon }
            val k = cos(Math.toRadians((minLat + maxLat) / 2))
            // 너무 가까운 두 점이어도 과하게 확대되지 않도록 최소 범위 약 600m
            val spanX = max((maxLon - minLon) * k, 0.0054)
            val spanY = max(maxLat - minLat, 0.0054)
            val scale = min((w - 2 * pad) / spanX, (h - 2 * pad) / spanY)
            val ox = (w - (maxLon - minLon) * k * scale) / 2
            val oy = (h - (maxLat - minLat) * scale) / 2
            return Projection(minLon, maxLat, k, scale, ox, oy)
        }
    }
}
