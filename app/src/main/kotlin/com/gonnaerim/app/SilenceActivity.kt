package com.gonnaerim.app

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Bundle
import com.gonnaerim.app.service.TripService

/**
 * 알람 알림을 눌렀을 때: 잠금을 풀지 않아도 소리부터 끈다(화면 없음, showWhenLocked).
 * 잠겨 있지 않으면 이어서 앱을 연다. 사용자가 알림을 직접 눌렀을 때만 실행된다.
 */
class SilenceActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        TripService.send(this, TripService.ACTION_SILENCE)
        if (!getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP))
        }
        finish()
    }
}
