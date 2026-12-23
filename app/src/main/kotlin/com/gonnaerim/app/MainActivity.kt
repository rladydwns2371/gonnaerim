package com.gonnaerim.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import com.gonnaerim.app.ui.AppRoot
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.startRequests
import com.gonnaerim.app.ui.theme.GonnaerimTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { GonnaerimTheme { AppRoot(vm) } }
        // 화면 회전 등으로 다시 만들어질 때 같은 요청을 반복하지 않는다
        if (savedInstanceState == null) handleIntent(intent)
        lifecycleScope.launch { vm.home.filterNotNull().collect { Shortcuts.update(this@MainActivity, it) } }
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
        intent?.getStringExtra(EXTRA_ROUTE)?.let { startRequests.value = it }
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

    companion object {
        /** 저장된 길 ID로 바로 출발 */
        const val EXTRA_ROUTE = "route"
    }
}
