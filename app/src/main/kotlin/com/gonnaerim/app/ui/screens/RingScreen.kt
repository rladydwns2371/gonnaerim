package com.gonnaerim.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.gonnaerim.app.R
import com.gonnaerim.app.service.Ringing
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.theme.extra

/** 알람이 울리는 동안 앱을 덮는 화면. 어디를 눌러도 꺼진다: 급할 때 버튼을 찾게 하지 않는다. */
@Composable
fun RingScreen(r: Ringing, onSilence: () -> Unit, onNotYet: () -> Unit) {
    val on = MaterialTheme.colorScheme.onPrimary
    BackHandler(onBack = onSilence)
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.primary)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "알람 끄기", onClick = onSilence)
            .statusBarsPadding().navigationBarsPadding().padding(24.dp),
    ) {
        Spacer(Modifier.weight(1f))
        AppIcon(R.drawable.ic_bell, null, tint = on, size = 48.dp)
        Spacer(Modifier.height(20.dp))
        // 역 이름과 할 일을 줄로 나눠 한눈에 읽히게
        Text(r.title.replace(", ", ",\n"), style = MaterialTheme.typography.displaySmall.copy(fontSize = 42.sp, lineHeight = 52.sp), color = on,
            modifier = Modifier.semantics { heading(); liveRegion = LiveRegionMode.Assertive })
        Spacer(Modifier.height(12.dp))
        Text(r.text, style = MaterialTheme.typography.titleLarge, color = on)
        Spacer(Modifier.weight(1.4f))
        Box(Modifier.fillMaxWidth().heightIn(min = 96.dp).clip(RoundedCornerShape(28.dp)).background(MaterialTheme.extra.card), contentAlignment = Alignment.Center) {
            Text("알람 끄기", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
        }
        if (r.canPostpone) {
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onNotYet, modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp)) {
                Text("아직이에요, 조금 뒤 다시 알려주세요", style = MaterialTheme.typography.labelLarge, color = on)
            }
        } else {
            Spacer(Modifier.height(16.dp))
            Text("화면 아무 데나 누르거나 볼륨 버튼을 눌러도 꺼져요", style = MaterialTheme.typography.bodySmall, color = on, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
        }
    }
}
