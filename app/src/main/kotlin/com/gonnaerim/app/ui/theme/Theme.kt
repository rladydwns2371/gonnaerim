package com.gonnaerim.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** 디자인 토큰. 근거는 docs/DESIGN_SYSTEM.md. */
object Brand {
    val Bell = Color(0xFFD63A12)       // 하차 벨 주홍 — 지금 할 일·하차. 흰 글씨와 4.7:1
    val BellDark = Color(0xFFFF7452)
    val Ink = Color(0xFF15171C)
    val Paper = Color(0xFFFFFFFF)      // 노선색이 안내판처럼 또렷하게 보이는 흰 바탕
    val Ok = Color(0xFF12805A)         // 위치 확인됨
    val Estimate = Color(0xFF9A6200)   // 시간으로 추정 중
}

@Immutable
data class Extra(
    val muted: Color,
    val hairline: Color,
    val ok: Color,
    val estimate: Color,
)

val LocalExtra = staticCompositionLocalOf {
    Extra(Color.Gray, Color.LightGray, Brand.Ok, Brand.Estimate)
}

private val Light = lightColorScheme(
    primary = Brand.Bell, onPrimary = Color.White,
    primaryContainer = Color(0xFFFFE8E1), onPrimaryContainer = Color(0xFF5A1405),
    secondary = Color(0xFF2B3A55), onSecondary = Color.White,
    background = Brand.Paper, onBackground = Brand.Ink,
    surface = Brand.Paper, onSurface = Brand.Ink,
    surfaceVariant = Color(0xFFF2F3F5), onSurfaceVariant = Color(0xFF5B5F68),
    surfaceContainer = Color.White, surfaceContainerHigh = Color.White, surfaceContainerHighest = Color(0xFFEBEDF0),
    outline = Color(0xFFC3C7CE), outlineVariant = Color(0xFFE6E8EB),
    error = Color(0xFFC62828),
)

private val Dark = darkColorScheme(
    primary = Brand.BellDark, onPrimary = Color(0xFF2A0800),
    primaryContainer = Color(0xFF5A1D0D), onPrimaryContainer = Color(0xFFFFDBD1),
    secondary = Color(0xFFB7C4DE), onSecondary = Color(0xFF14213A),
    background = Color(0xFF111317), onBackground = Color(0xFFF2F1EE),
    surface = Color(0xFF111317), onSurface = Color(0xFFF2F1EE),
    surfaceVariant = Color(0xFF23262D), onSurfaceVariant = Color(0xFFA9ADB6),
    surfaceContainer = Color(0xFF1A1D23), surfaceContainerHigh = Color(0xFF1F2229), surfaceContainerHighest = Color(0xFF262A31),
    outline = Color(0xFF454A53), outlineVariant = Color(0xFF2E323A),
    error = Color(0xFFFF8A80),
)

/** 한국어 줄바꿈을 글자가 아니라 어절에서 한다(Android 13+). */
private val WordWrap = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)

private val Type = Typography(
    displayLarge = TextStyle(fontSize = 68.sp, lineHeight = 74.sp, fontWeight = FontWeight.Black, letterSpacing = (-2).sp, lineBreak = WordWrap),
    displaySmall = TextStyle(fontSize = 34.sp, lineHeight = 40.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-0.8).sp, lineBreak = WordWrap),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, lineBreak = WordWrap),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, lineBreak = WordWrap),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, lineBreak = WordWrap),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, lineBreak = WordWrap),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, lineBreak = WordWrap),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, lineBreak = WordWrap),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.Bold, lineBreak = WordWrap),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, lineBreak = WordWrap),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp, lineBreak = WordWrap),
)

private val AppShapes = Shapes(
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(14.dp),
    extraLarge = RoundedCornerShape(20.dp),
)

@Composable
fun GonnaerimTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val scheme = if (dark) Dark else Light
    val extra = if (dark) Extra(Color(0xFFA9ADB6), Color(0xFF2E323A), Color(0xFF4CC28F), Color(0xFFF0B43C))
    else Extra(Color(0xFF666A73), Color(0xFFE6E8EB), Brand.Ok, Brand.Estimate)
    CompositionLocalProvider(LocalExtra provides extra) {
        MaterialTheme(colorScheme = scheme, typography = Type, shapes = AppShapes) {
            // 루트에 Surface가 없으므로 기본 글자색을 직접 지정(없으면 다크 모드에서 검정 글자)
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides scheme.onBackground, content = content)
        }
    }
}

val MaterialTheme.extra: Extra @Composable get() = LocalExtra.current
