package com.gonnaerim.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import com.gonnaerim.app.service.Ringing

/**
 * 알람이 울리는 동안 앱을 덮는 화면. 어디를 눌러도 꺼진다: 급할 때 버튼을 찾게 하지 않는다.
 * [place](내릴 곳 이름)를 제목에서 떼어 가장 크게 보여준다. 졸다 깨서 봐도 역 이름과 할 일만 읽히면 된다.
 */
@Composable
fun RingScreen(r: Ringing, place: String?, onSilence: () -> Unit, onNotYet: () -> Unit) {
    val on = MaterialTheme.colorScheme.onPrimary
    val type = MaterialTheme.typography
    BackHandler(onBack = onSilence)
    // 주홍 바탕에서 시계·배터리 아이콘이 읽히도록 잠시 글자색과 맞춘다
    val window = LocalActivity.current?.window
    DisposableEffect(window, on) {
        val bars = window?.let { WindowCompat.getInsetsController(it, it.decorView) }
        val before = bars?.isAppearanceLightStatusBars
        bars?.isAppearanceLightStatusBars = on.luminance() < 0.5f
        onDispose { if (before != null) bars.isAppearanceLightStatusBars = before }
    }
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "알람 끄기", onClick = onSilence)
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
                    val big = type.displayLarge.let { if (place.length > 5) it.copy(fontSize = it.fontSize * 0.7f, lineHeight = it.lineHeight * 0.75f) else it }
                    Text(place, style = big, color = on)
                    if (after.isNotEmpty()) Text(after, style = type.displaySmall, color = on)
                } else Text(r.title, style = type.displaySmall, color = on)
            }
            Text(r.text, style = type.titleMedium, color = on, modifier = Modifier.padding(top = 16.dp, bottom = 12.dp))
        }
        Box(Modifier.fillMaxWidth().heightIn(min = 104.dp).clip(MaterialTheme.shapes.large).background(MaterialTheme.colorScheme.surfaceContainer), contentAlignment = Alignment.Center) {
            Text("알람 끄기", style = type.displaySmall, color = MaterialTheme.colorScheme.primary)
        }
        if (r.canPostpone) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onNotYet, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("아직이에요, 조금 뒤 다시 알려주세요", style = type.labelLarge, color = on)
            }
        } else {
            Text("아무 데나 누르거나 볼륨 버튼을 눌러도 꺼져요", style = type.bodyMedium, color = on, textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth().padding(vertical = 18.dp))
        }
    }
}
