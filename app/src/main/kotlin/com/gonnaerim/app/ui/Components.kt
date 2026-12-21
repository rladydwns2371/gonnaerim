package com.gonnaerim.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.theme.extra

fun lineColor(hex: String?): Color = runCatching { Color(hex!!.toColorInt()) }.getOrDefault(Color(0xFF888888))

@Composable
fun AppIcon(@DrawableRes id: Int, desc: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onSurface, size: Dp = 24.dp) {
    Icon(painterResource(id), desc, modifier.size(size), tint = tint)
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = RoundedCornerShape(20.dp),
        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
        contentPadding = PaddingValues(horizontal = 24.dp, vertical = 16.dp),
    ) { Text(text, style = MaterialTheme.typography.labelLarge) }
}

@Composable
fun Card(modifier: Modifier = Modifier, onClick: (() -> Unit)? = null, content: @Composable () -> Unit) {
    Surface(
        modifier = modifier.fillMaxWidth().clip(MaterialTheme.shapes.large)
            .then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier),
        color = MaterialTheme.extra.card,
        shape = MaterialTheme.shapes.large,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.extra.hairline),
    ) { content() }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.extra.muted, modifier = modifier.padding(top = 20.dp, bottom = 8.dp))
}

@Composable
fun LineDot(color: Color, size: Dp = 10.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(color))
}

@Composable
fun LineBadge(name: String, color: Color) {
    Text(
        name,
        style = MaterialTheme.typography.labelSmall,
        color = Color.White,
        modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(color).padding(horizontal = 6.dp, vertical = 2.dp),
    )
}

/** 세그먼트 선택(1역 전/2역 전…). 큰 터치 영역. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(MaterialTheme.colorScheme.surfaceVariant).padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(RoundedCornerShape(12.dp))
                    .background(if (on) MaterialTheme.extra.card else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .semantics { stateDescription = if (on) "선택됨" else "선택 안 됨" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colorScheme.onSurface else MaterialTheme.extra.muted)
            }
        }
    }
}

@Composable
fun ConfidencePill(c: Confidence, awaitingFirstFix: Boolean = false) {
    if (awaitingFirstFix) { ConfidencePill(Confidence.WAITING); return }
    val color = when (c) {
        Confidence.GPS -> MaterialTheme.extra.ok
        Confidence.ESTIMATED -> MaterialTheme.extra.estimate
        Confidence.WAITING -> MaterialTheme.extra.muted
    }
    Row(
        Modifier.clip(CircleShape).border(1.dp, color.copy(alpha = 0.5f), CircleShape).padding(horizontal = 10.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(8.dp).clip(CircleShape).background(color))
        Spacer(Modifier.width(6.dp))
        Text(TripFormat.confidenceLabel(c), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** 노선 색을 구간별로 칠한 진행 막대. segments = (비율 길이, 색). markers = 환승 지점 비율. */
@Composable
fun RouteProgressBar(fraction: Float, segments: List<Pair<Float, Color>>, markers: List<Float>, modifier: Modifier = Modifier, height: Dp = 14.dp) {
    val track = MaterialTheme.colorScheme.surfaceVariant
    val markerColor = MaterialTheme.extra.card
    Canvas(modifier.fillMaxWidth().height(height).semantics { contentDescription = "진행률 ${(fraction * 100).toInt()}퍼센트" }) {
        val r = CornerRadius(size.height / 2, size.height / 2)
        drawRoundRect(track, cornerRadius = r)
        var x = 0f
        val filled = size.width * fraction.coerceIn(0f, 1f)
        segments.forEach { (len, color) ->
            val w = size.width * len
            val end = (x + w).coerceAtMost(filled)
            if (end - x >= size.height || (end > x && end < filled)) drawRoundRect(color, topLeft = Offset(x, 0f), size = Size(end - x, size.height), cornerRadius = r)
            x += w
        }
        markers.forEach { m ->
            drawCircle(markerColor, radius = size.height * 0.32f, center = Offset(size.width * m, size.height / 2))
        }
    }
}

@Composable
fun Tip(text: String, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceVariant).padding(14.dp)) {
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun KeyValue(title: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier) {
        Text(title, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.extra.muted)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}
