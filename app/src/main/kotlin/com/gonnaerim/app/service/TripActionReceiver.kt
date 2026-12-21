package com.gonnaerim.app.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gonnaerim.app.notify.TripNotifications

/** 알림 버튼(이동 종료·확인) 처리. */
class TripActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP -> TripService.send(context, TripService.ACTION_STOP)
            ACTION_SILENCE -> {
                TripService.send(context, TripService.ACTION_SILENCE)
                context.getSystemService(NotificationManager::class.java).cancel(TripNotifications.ALERT_ID)
            }
        }
    }

    companion object {
        const val ACTION_STOP = "com.gonnaerim.app.action.STOP"
        const val ACTION_SILENCE = "com.gonnaerim.app.action.SILENCE"
    }
}
