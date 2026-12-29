package com.gonnaerim.app

import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.util.Log
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import com.gonnaerim.app.ui.SystemChecks
import com.gonnaerim.app.ui.screens.RingScreen
import com.gonnaerim.app.ui.theme.GonnaerimTheme
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * 알람이 울릴 때 시스템이 띄우는 화면(시계 앱의 알람처럼). 잠금을 풀지 않아도 보이고, 밀어서 끄면 하던 화면으로 돌아간다.
 * 폰을 쓰는 중이면 시스템은 위쪽에 알림만 보여준다. "다른 앱 위에 표시"를 허용했으면 [openOverApps]로 직접 띄우고, 아니면 알림을 눌러 연다(D-048).
 */
class RingActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 27) { setShowWhenLocked(true); setTurnScreenOn(true) }
        else @Suppress("DEPRECATION") window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        if (TripStatusHolder.ringing.value == null) {
            // 이미 끝난 알림을 뒤늦게 눌렀다
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
            finish()
            return
        }
        enableEdgeToEdge()
        setContent {
            val ringing by TripStatusHolder.ringing.collectAsStateWithLifecycle()
            val trip by TripStatusHolder.status.collectAsStateWithLifecycle()
            GonnaerimTheme {
                ringing?.let { r ->
                    RingScreen(r, trip?.plan?.stops?.getOrNull(r.stopIndex)?.name, onSilence = ::silence,
                        onNotYet = { TripService.send(this, TripService.ACTION_NOT_YET, r.stopIndex) })
                }
            }
        }
        // 어디서 껐든(알림 버튼, 앱 화면) 함께 닫힌다
        lifecycleScope.launch { TripStatusHolder.ringing.first { it == null }; finish() }
    }

    private fun silence() {
        SystemChecks.stopTestAlert()
        if (TripStatusHolder.status.value != null) TripService.send(this, TripService.ACTION_SILENCE)
    }

    override fun onStart() { super.onStart(); TripStatusHolder.screenShown() }
    override fun onStop() { TripStatusHolder.screenHidden(); super.onStop() }

    companion object {
        /** 쓰던 앱 위로 연다. 허용하지 않았거나 앱 화면이 이미 보이면 아무것도 하지 않는다. */
        fun openOverApps(context: Context) {
            if (TripStatusHolder.uiVisible || !Settings.canDrawOverlays(context)) return
            runCatching { context.startActivity(Intent(context, RingActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                .onFailure { Log.w("RingActivity", "open over apps failed", it) }
        }
    }
}
