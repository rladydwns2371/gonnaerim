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
        handleDebugIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        // 시스템이 백그라운드에서 서비스를 재시작했다면 위치 접근이 없다 → 화면이 보이는 지금 다시 올린다
        com.gonnaerim.app.service.TripService.refreshIfActive(this)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleDebugIntent(intent)
    }

    /** 디버그 빌드 전용: adb로 한글 검색어를 넣기 위한 훅 (`am start -e q 잠실`). 릴리스에서는 무시된다. */
    private fun handleDebugIntent(intent: android.content.Intent?) {
        if (!BuildConfig.DEBUG) return
        val q = intent?.getStringExtra("q") ?: return
        lifecycleScope.launch {
            vm.network.first { it != null }
            vm.setQuery(q)
        }
    }
}
