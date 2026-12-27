package com.gonnaerim.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.gonnaerim.app.ui.AppRoot
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.theme.GonnaerimTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GonnaerimTheme { AppRoot(vm) } }
        // 화면 회전 등으로 다시 만들어질 때 같은 요청을 반복하지 않는다
        if (savedInstanceState == null) handleIntent(intent)
        // 이전 버전의 "길 바로가기"는 이제 갈 곳이 없다
        androidx.core.content.pm.ShortcutManagerCompat.removeAllDynamicShortcuts(this)
    }

    override fun onStart() {
        super.onStart()
        com.gonnaerim.app.service.TripStatusHolder.uiVisible = true
        // 시스템이 백그라운드에서 서비스를 재시작했다면 위치 접근이 없다 → 화면이 보이는 지금 다시 올린다
        com.gonnaerim.app.service.TripService.refreshIfActive(this)
    }

    override fun onStop() {
        com.gonnaerim.app.service.TripStatusHolder.uiVisible = false
        super.onStop()
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: android.content.Intent?) {
        handleDebugIntent(intent)
    }

    /** 디버그 빌드 전용: adb로 한글 검색어를 넣기 위한 훅 (`am start -e q 잠실`). 릴리스에서는 무시된다. */
    private fun handleDebugIntent(intent: android.content.Intent?) {
        if (!BuildConfig.DEBUG) return
        // `am start --es alarm <base64 JSON>`: 화면을 거치지 않고 매일 알림을 넣는다
        intent?.getStringExtra("alarm")?.let { b64 ->
            val a = com.gonnaerim.app.data.AppJson.decodeFromString(com.gonnaerim.app.domain.DailyAlarm.serializer(), String(android.util.Base64.decode(b64, android.util.Base64.DEFAULT)))
            lifecycleScope.launch {
                (application as GonnaerimApp).prefs.saveAlarm(a)
                com.gonnaerim.app.alarm.DailyAlarms.sync(applicationContext)
            }
        }
        val q = intent?.getStringExtra("q") ?: return
        lifecycleScope.launch {
            vm.network.first { it != null }
            vm.setQuery(q)
        }
    }
}
