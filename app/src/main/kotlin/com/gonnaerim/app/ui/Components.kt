package com.gonnaerim.app.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.sp
import com.gonnaerim.app.ui.theme.UnitSize
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.graphics.toColorInt
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.LineLabel
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.theme.Brand
import com.gonnaerim.app.ui.theme.colors

fun lineColor(hex: String?): Color = runCatching { Color(hex!!.toColorInt()) }.getOrDefault(Color(0xFF888888))

/** 노선색 위에 얹는 글자·아이콘 색. 9호선·수인분당선처럼 밝은 노선색에서는 흰색이 안 보인다. */
fun onLine(color: Color): Color = if (color.luminance() > 0.38f) Brand.Ink else Color.White

@Composable
fun AppIcon(@DrawableRes id: Int, desc: String?, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colors.text, size: Dp = 24.dp) {
    Icon(painterResource(id), desc, modifier.size(size), tint = tint)
}

/** 화면마다 하나, 항상 맨 아래 같은 자리. 엄지로 누르는 "지금 할 일". */
@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true) {
    Button(
        onClick = onClick, enabled = enabled,
        modifier = modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = MaterialTheme.shapes.large,
        colors = MaterialTheme.colors.let { ButtonDefaults.buttonColors(it.primaryAction, it.onPrimaryAction, it.disabled, it.onDisabled) },
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 14.dp),
    ) { Text(text, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis) }
}

@Composable
fun SectionLabel(text: String, modifier: Modifier = Modifier) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colors.muted, modifier = modifier.padding(top = 28.dp, bottom = 4.dp).semantics { heading() })
}

/** 역 안내판의 노선 표식. 숫자 노선은 동그라미, 나머지는 글자. */
@Composable
fun LineMark(name: String, color: Color, modifier: Modifier = Modifier) {
    val label = LineLabel.short(name)
    val min = 22.dp * LocalDensity.current.fontScale.coerceAtLeast(1f)
    Box(
        modifier.defaultMinSize(min, min).clip(CircleShape).background(color)
            .padding(horizontal = if (LineLabel.isNumber(label)) 0.dp else 8.dp).clearAndSetSemantics { contentDescription = name },
        contentAlignment = Alignment.Center,
    ) { Text(label, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = onLine(color), maxLines = 1) }
}

/** 세로 노선도의 한 칸에서 위·아래로 이어지는 선. */
data class TrackLine(val color: Color, val dashed: Boolean = false)

/**
 * 세로 노선도 한 줄: 왼쪽에 위·아래 줄과 끊김 없이 이어지는 선을 그린다. 경로 확인과 이동 화면이 같은 그림을 쓴다.
 * [node]가 null이면 역 사이(지나가는 구간)라 점을 찍지 않는다.
 */
fun Modifier.track(above: TrackLine?, below: TrackLine?, node: Color?, major: Boolean, hole: Color): Modifier = drawBehind {
    val x = TRACK_X.toPx(); val mid = size.height / 2
    above?.let { trackLine(it, Offset(x, 0f), Offset(x, mid)) }
    // 줄이 바뀌는 곳에서 점선 간격이 이어지도록 아래쪽 끝에서 거꾸로 그린다
    below?.let { trackLine(it, Offset(x, size.height), Offset(x, mid), phase = 4.dp.toPx()) }
    if (node != null) {
        drawCircle(node, (if (major) 9.dp else 5.dp).toPx(), Offset(x, mid))
        drawCircle(hole, (if (major) 5.dp else 2.5.dp).toPx(), Offset(x, mid))
    }
}

val TRACK_X = 14.dp
/** 선 오른쪽에서 글자가 시작하는 자리 */
val TRACK_TEXT = 40.dp

private fun DrawScope.trackLine(l: TrackLine, a: Offset, b: Offset, phase: Float = 0f) =
    drawLine(l.color, a, b, 6.dp.toPx(), StrokeCap.Butt, if (l.dashed) PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 4.dp.toPx()), phase) else null)

@Composable
fun AppSwitch(checked: Boolean, onChange: ((Boolean) -> Unit)?, modifier: Modifier = Modifier) = MaterialTheme.colors.let {
    Switch(checked, onChange, modifier, colors = SwitchDefaults.colors(checkedThumbColor = it.onSelection, checkedTrackColor = it.selection))
}

/** 세그먼트 선택(1역 전/2역 전…). 큰 터치 영역. */
@Composable
fun <T> Segmented(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colors.surface).padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.small)
                    .background(if (on) MaterialTheme.colors.selection else Color.Transparent)
                    .clickable(role = Role.RadioButton) { onSelect(o) }
                    .semantics { stateDescription = if (on) "선택됨" else "선택 안 됨" },
                contentAlignment = Alignment.Center,
            ) {
                Text(label(o), style = MaterialTheme.typography.labelLarge,
                    color = if (on) MaterialTheme.colors.onSelection else MaterialTheme.colors.muted)
            }
        }
    }
}

/** 안내판 위의 글자색. 바탕이 네이비인지 노랑인지에 따라 함께 바뀐다. */
data class BoardColors(val background: Color, val text: Color, val quiet: Color, val success: Color, val estimated: Color)

/** [prepare]면 내릴 준비 단계(노랑), 아니면 평상시(네이비). 빨강은 알람 화면만 쓴다. */
@Composable
fun boardColors(prepare: Boolean = false): BoardColors = MaterialTheme.colors.let {
    if (prepare) BoardColors(it.prepare, it.onPrepare, it.onPrepare, it.onPrepare, it.onPrepare)
    else BoardColors(it.brand, it.onBrand, it.onBrandMuted, it.onBrandSuccess, it.onBrandEstimated)
}

/** 화면 위 끝까지 채우는 안내판. 지금 상태 한 가지만 말한다. 아래는 노선도나 목록이 온다. */
@Composable
fun Board(colors: BoardColors, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) =
    Column(modifier.fillMaxWidth().background(colors.background).statusBarsPadding(), content = content)

/** "4역", "약 1.2km"에서 숫자만 크게. 단위와 "약"은 작게 붙여 숫자가 먼저 읽히게 한다. */
@Composable
fun BigNumber(text: String, color: Color, modifier: Modifier = Modifier) {
    val unit = SpanStyle(fontSize = UnitSize, letterSpacing = 0.sp)
    Text(buildAnnotatedString {
        var at = 0
        NUMBER.findAll(text).forEach { m ->
            withStyle(unit) { append(text.substring(at, m.range.first)) }
            append(m.value)
            at = m.range.last + 1
        }
        withStyle(unit) { append(text.substring(at)) }
    }, modifier, color = color, style = MaterialTheme.typography.displayMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
}
private val NUMBER = Regex("[0-9][0-9.]*")

/** 위치를 믿어도 되는지. 색·글자에 더해 점의 모양으로도 알린다: 채운 점 = 확인됨, 빈 점 = 추정(탈것 표식과 같은 규칙). */
@Composable
fun ConfidenceLabel(c: Confidence, awaitingFirstFix: Boolean, board: BoardColors, modifier: Modifier = Modifier) {
    val shown = if (awaitingFirstFix) Confidence.WAITING else c
    val color = when (shown) {
        Confidence.GPS -> board.success
        Confidence.ESTIMATED -> board.estimated
        Confidence.WAITING -> board.quiet
    }
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(9.dp).clip(CircleShape).then(if (shown == Confidence.GPS) Modifier.background(color) else Modifier.border(2.dp, color, CircleShape)))
        Spacer(Modifier.width(6.dp))
        Text(TripFormat.confidenceLabel(shown), style = MaterialTheme.typography.labelMedium, color = color)
    }
}

/** 전체 길에서 어디쯤인지. 남은 길도 노선색(옅게)으로 보여 어디서 갈아타는지 드러난다. segments = (비율 길이, 색). */
@Composable
fun RouteProgressBar(fraction: Float, segments: List<Pair<Float, Color>>, modifier: Modifier = Modifier) {
    val bg = MaterialTheme.colors.background
    Canvas(modifier.fillMaxWidth().height(10.dp).semantics { contentDescription = "전체 길의 ${(fraction * 100).toInt()}퍼센트" }) {
        val gap = 3.dp.toPx()
        val here = size.width * fraction.coerceIn(0f, 1f)
        var x = 0f
        segments.forEachIndexed { i, (len, color) ->
            val end = x + size.width * len - if (i < segments.lastIndex) gap else 0f
            drawRect(color.copy(alpha = 0.28f), Offset(x, 0f), androidx.compose.ui.geometry.Size((end - x).coerceAtLeast(0f), size.height))
            if (here > x) drawRect(color, Offset(x, 0f), androidx.compose.ui.geometry.Size(minOf(here, end) - x, size.height))
            x = end + gap
        }
        // 지금 위치: 막대를 끊는 눈금
        drawRect(bg, Offset(here - 1.dp.toPx(), 0f), androidx.compose.ui.geometry.Size(2.dp.toPx(), size.height))
    }
}

/** 상자 없는 보조 설명 한두 줄. */
@Composable
fun Tip(text: String, modifier: Modifier = Modifier, color: Color = MaterialTheme.colors.muted) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = color, modifier = modifier.fillMaxWidth())
