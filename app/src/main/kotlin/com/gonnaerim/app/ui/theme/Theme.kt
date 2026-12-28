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
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 고정 브랜드 색. 라이트·다크에서 같다: 안내판의 신호는 밤에도 같은 색이어야 한다.
 * 화면 코드는 이 값 대신 [AppColors]의 뜻 이름을 쓴다. 근거와 규칙은 docs/DESIGN_SYSTEM.md.
 */
object Brand {
    val Navy = Color(0xFF17283F)      // 안내판. 평상시
    val Signal = Color(0xFFFFC52E)    // 신호 노랑. 마크의 점, 내릴 준비
    val Urgent = Color(0xFFC22408)    // 신호 빨강. 지금 내릴 때 말고는 쓰지 않는다
    val Steel = Color(0xFF5B82AD)     // 바탕색을 고를 수 없는 시스템 알림 속 버스 구간(밝은·어두운 바탕 모두에서 보인다)
    val Ink = Color(0xFF15171C)
}

/** 뜻으로 부르는 색. 새 화면은 여기서 고르고, 맞는 뜻이 없으면 색이 아니라 뜻부터 정한다. */
@Immutable
data class AppColors(
    /** 안내판(화면 위 상태 영역)과 그 위의 글자 */
    val brand: Color, val onBrand: Color, val onBrandMuted: Color, val onBrandSuccess: Color, val onBrandEstimated: Color,
    /** 눌러서 일을 진행하는 것: 저장, 추가 */
    val primaryAction: Color, val onPrimaryAction: Color,
    /** 같은 뜻의 행동을 글자나 선으로만 보여줄 때. 어두운 바탕에서는 채운 색보다 밝아야 읽힌다 */
    val actionText: Color,
    /** 있어도 되고 없어도 되는 행동: 복제, 바꾸기 */
    val secondaryAction: Color,
    /** 고른 상태: 요일, 이동 수단 */
    val selection: Color, val onSelection: Color,
    val background: Color, val surface: Color,
    val text: Color, val muted: Color,
    /** 구분선·지나온 노선 / 입력하는 자리의 테두리 / 입력 중인 자리 */
    val border: Color, val fieldBorder: Color, val focus: Color,
    /** 위치 확인됨 / 시간으로 추정·확인이 필요함 */
    val success: Color, val estimated: Color,
    /** 내릴 준비 단계의 안내판 */
    val prepare: Color, val onPrepare: Color,
    /** 지금 내릴 때. 알람 화면에서만 */
    val urgent: Color, val onUrgent: Color,
    /** 지우기·실패 */
    val error: Color,
    val disabled: Color, val onDisabled: Color,
)

internal val LightColors = AppColors(
    brand = Brand.Navy, onBrand = Color.White, onBrandMuted = Color(0xFFB9C6D6), onBrandSuccess = Color(0xFF6FDCAE), onBrandEstimated = Brand.Signal,
    primaryAction = Color(0xFF25476B), onPrimaryAction = Color.White, actionText = Color(0xFF25476B), secondaryAction = Color(0xFF666A73),
    selection = Color(0xFF25476B), onSelection = Color.White,
    background = Color.White, surface = Color(0xFFF2F4F7),
    text = Brand.Ink, muted = Color(0xFF666A73),
    border = Color(0xFFE0E4E9), fieldBorder = Color(0xFF8C95A3), focus = Color(0xFF25476B),
    success = Color(0xFF12805A), estimated = Color(0xFF9A6200),
    prepare = Brand.Signal, onPrepare = Brand.Ink,
    urgent = Brand.Urgent, onUrgent = Color.White,
    error = Color(0xFFB3123F),
    disabled = Color(0xFFE6E9EE), onDisabled = Color(0xFF5F646E),
)

internal val DarkColors = LightColors.copy(
    primaryAction = Color(0xFF3B6896), actionText = Color(0xFFA3C4EA), secondaryAction = Color(0xFFA9ADB6),
    selection = Color(0xFF3B6896),
    background = Color(0xFF101317), surface = Color(0xFF1E232B),
    text = Color(0xFFF0F2F5), muted = Color(0xFFA9ADB6),
    border = Color(0xFF2C323B), fieldBorder = Color(0xFF6B7483), focus = Color(0xFFA3C4EA),
    success = Color(0xFF4CC28F), estimated = Color(0xFFF0B43C),
    prepare = Color(0xFFF0B429), // 어두운 차 안에서 눈부시지 않게 한 단계 낮춘다
    error = Color(0xFFFF8FA3),
    disabled = Color(0xFF262C35), onDisabled = Color(0xFFA0A6B0),
)

val LocalColors = staticCompositionLocalOf { LightColors }

/** Material 부품(스위치, 입력창, 확인 창)이 같은 뜻의 색을 쓰도록 옮겨 준다. */
private fun AppColors.toScheme(dark: Boolean) = (if (dark) darkColorScheme() else lightColorScheme()).copy(
    primary = actionText, onPrimary = background,
    primaryContainer = surface, onPrimaryContainer = text,
    secondary = secondaryAction, onSecondary = background,
    background = background, onBackground = text,
    surface = background, onSurface = text,
    surfaceVariant = surface, onSurfaceVariant = muted,
    surfaceContainer = surface, surfaceContainerHigh = if (dark) surface else background, surfaceContainerHighest = surface,
    outline = fieldBorder, outlineVariant = border,
    error = error, onError = background,
)

/** 한국어 줄바꿈을 글자가 아니라 어절에서 한다(Android 13+). */
private val WordWrap = LineBreak.Paragraph.copy(wordBreak = LineBreak.WordBreak.Phrase)

/**
 * 굵기는 셋만: 안내판의 역 이름(ExtraBold), 제목·숫자(Bold), 버튼·이름표(SemiBold). 나머지는 보통.
 * displayLarge = 역 이름, displayMedium = 남은 수(단위는 [UnitSize]로 작게), displaySmall = 화면의 한 문장.
 */
private val Type = Typography(
    displayLarge = TextStyle(fontSize = 64.sp, lineHeight = 72.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-2).sp, lineBreak = WordWrap),
    displayMedium = TextStyle(fontSize = 92.sp, lineHeight = 96.sp, fontWeight = FontWeight.Bold, letterSpacing = (-3).sp, lineBreak = WordWrap),
    displaySmall = TextStyle(fontSize = 32.sp, lineHeight = 40.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.8).sp, lineBreak = WordWrap),
    headlineSmall = TextStyle(fontSize = 24.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, lineBreak = WordWrap),
    titleLarge = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.2).sp, lineBreak = WordWrap),
    titleMedium = TextStyle(fontSize = 17.sp, lineHeight = 23.sp, fontWeight = FontWeight.SemiBold, lineBreak = WordWrap),
    bodyLarge = TextStyle(fontSize = 16.sp, lineHeight = 23.sp, lineBreak = WordWrap),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 21.sp, lineBreak = WordWrap),
    bodySmall = TextStyle(fontSize = 13.sp, lineHeight = 18.sp, lineBreak = WordWrap),
    labelLarge = TextStyle(fontSize = 16.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, lineBreak = WordWrap),
    labelMedium = TextStyle(fontSize = 13.sp, lineHeight = 16.sp, fontWeight = FontWeight.SemiBold, lineBreak = WordWrap),
    labelSmall = TextStyle(fontSize = 11.sp, lineHeight = 14.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.3.sp, lineBreak = WordWrap),
)

/** 큰 숫자 옆 "역", "km"의 크기 */
val UnitSize = 36.sp

/** 안내판처럼 각을 살린다. 동그라미는 노선 위의 점과 요일, 알람 손잡이에만. */
private val AppShapes = Shapes(
    small = RoundedCornerShape(4.dp),
    medium = RoundedCornerShape(6.dp),
    large = RoundedCornerShape(8.dp),
    extraLarge = RoundedCornerShape(12.dp),
)

@Composable
fun GonnaerimTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) DarkColors else LightColors
    CompositionLocalProvider(LocalColors provides colors) {
        MaterialTheme(colorScheme = remember(dark) { colors.toScheme(dark) }, typography = Type, shapes = AppShapes) {
            // 루트에 Surface가 없으므로 기본 글자색을 직접 지정(없으면 다크 모드에서 검정 글자)
            CompositionLocalProvider(androidx.compose.material3.LocalContentColor provides colors.text, content = content)
        }
    }
}

val MaterialTheme.colors: AppColors @Composable get() = LocalColors.current
