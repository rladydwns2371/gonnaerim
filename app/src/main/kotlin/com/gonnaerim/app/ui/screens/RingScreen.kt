package com.gonnaerim.app.ui.screens

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.core.animate
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.gonnaerim.app.R
import com.gonnaerim.app.service.Ringing
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.theme.colors
import kotlin.math.roundToInt
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 알람이 울리는 동안 화면을 덮는다. 시계 앱처럼 밀어야만 닫힌다: 주머니 속이나 졸면서 잘못 눌러 꺼지지 않게(D-043).
 * [place](내릴 곳 이름)를 제목에서 떼어 가장 크게 보여준다. 졸다 깨서 봐도 역 이름과 할 일만 읽히면 된다.
 */
@Composable
fun RingScreen(r: Ringing, place: String?, onSilence: () -> Unit, onNotYet: () -> Unit) {
    val on = MaterialTheme.colors.onUrgent
    val type = MaterialTheme.typography
    BackHandler {} // 뒤로 가기로는 닫히지 않는다
    // 빨강 바탕에서 시계·배터리 아이콘이 읽히도록 잠시 글자색과 맞춘다
    val window = LocalActivity.current?.window
    DisposableEffect(window, on) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = on.luminance() < 0.5f
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
    // 울리는 동안은 화면이 꺼지지 않는다
    DisposableEffect(window, r.muted) {
        if (!r.muted) window?.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        onDispose { window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON) }
    }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colors.urgent)
            // 덮고 있는 아래 화면이 눌리지 않게 한다
            .pointerInput(Unit) { detectTapGestures {} }
            .statusBarsPadding().navigationBarsPadding().padding(horizontal = 24.dp, vertical = 20.dp),
    ) {
        Column(Modifier.weight(1f)) {
            // 위로 뜨는 알림이 잠깐 덮는 자리. 화면이 작거나 글자가 크면 글자에 자리를 내준다
            Spacer(Modifier.weight(1f, fill = false).height(152.dp))
            Column(Modifier.semantics(mergeDescendants = true) { heading(); liveRegion = LiveRegionMode.Assertive }) {
                val at = place?.let { r.title.indexOf(it) } ?: -1
                if (place != null && at >= 0 && r.title.getOrNull(at + place.length) == ',') {
                    val before = r.title.substring(0, at).trim()
                    val after = r.title.substring(at + place.length).trimStart(',', ' ')
                    if (before.isNotEmpty()) Text(before, style = type.displaySmall, color = on)
                    // 앱에서 가장 큰 글자. 팔을 뻗은 거리에서 졸다 깨도 읽히게
                    val scale = when { place.length <= 3 -> 1.35f; place.length <= 5 -> 1f; else -> 0.72f }
                    val big = type.displayLarge.let { it.copy(fontSize = it.fontSize * scale, lineHeight = it.lineHeight * scale) }
                    Text(place, style = big, color = on)
                    if (after.isNotEmpty()) Text(after, style = type.displaySmall, color = on)
                } else Text(r.title, style = type.displaySmall, color = on)
            }
            Text(r.text, style = type.titleMedium, color = on, modifier = Modifier.padding(top = 16.dp, bottom = 12.dp))
        }
        SlideToStop(onSilence)
        if (r.canPostpone) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onNotYet, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("아직이에요, 조금 뒤 다시 알려주세요", style = type.labelLarge, color = on)
            }
        } else {
            Text(if (r.muted) "소리는 멈췄어요. 밀어서 닫아 주세요" else "볼륨 버튼을 누르면 소리만 멈춰요", style = type.bodyMedium, color = on, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp))
        }
    }
}

/** 손잡이를 오른쪽 끝까지 밀면 끈다. 덜 밀고 놓으면 제자리로 돌아간다. 화면 읽기 기능에서는 두 번 눌러 끌 수 있다. */
@Composable
private fun SlideToStop(onStop: () -> Unit) {
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val stop by rememberUpdatedState(onStop)
    // 손가락을 따라 그 자리에서 바꾼다. 이동을 코루틴에 미루면 손을 뗀 뒤 실행돼 끄기까지 취소한다(F-047)
    var x by remember { mutableFloatStateOf(0f) }
    var back by remember { mutableStateOf<Job?>(null) }
    var width by remember { mutableIntStateOf(0) }
    val travel = (width - with(LocalDensity.current) { TRACK.toPx() }).coerceAtLeast(1f)
    Box(
        Modifier.fillMaxWidth().height(TRACK).clip(CircleShape).background(MaterialTheme.colors.onUrgent)
            .onSizeChanged { width = it.width }
            .systemGestureExclusion() // 화면 가장자리에서 밀어도 뒤로 가기로 잡히지 않게
            .draggable(
                rememberDraggableState { d -> x = (x + d).coerceIn(0f, travel) }, Orientation.Horizontal,
                onDragStarted = { back?.cancel() },
                onDragStopped = {
                    if (x >= travel * SLIDE_DONE) { x = travel; stop(); haptic.performHapticFeedback(HapticFeedbackType.LongPress) }
                    else back = scope.launch { animate(x, 0f) { v, _ -> x = v } }
                },
            )
            .clearAndSetSemantics { role = Role.Button; contentDescription = "알람 끄기"; onClick { stop(); true } },
        contentAlignment = Alignment.CenterStart,
    ) {
        Text("밀어서 끄기", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colors.urgent, textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(start = TRACK, end = 24.dp).graphicsLayer { alpha = 1f - (x / travel).coerceIn(0f, 1f) })
        Box(Modifier.offset { IntOffset(x.roundToInt(), 0) }.size(TRACK).padding(8.dp).clip(CircleShape).background(MaterialTheme.colors.urgent), contentAlignment = Alignment.Center) {
            // 뒤로 가기 화살표를 뒤집어 쓴다
            AppIcon(R.drawable.ic_back, null, tint = MaterialTheme.colors.onUrgent, modifier = Modifier.size(32.dp).graphicsLayer { scaleX = -1f })
        }
    }
}

private val TRACK = 96.dp
private const val SLIDE_DONE = 0.7f
