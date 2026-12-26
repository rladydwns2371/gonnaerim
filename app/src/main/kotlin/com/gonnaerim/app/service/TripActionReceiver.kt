package com.gonnaerim.app.service

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.gonnaerim.app.notify.TripNotifications
import com.gonnaerim.app.ui.SystemChecks

/** 알림 버튼(이동 종료·확인) 처리. */
class TripActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            ACTION_STOP -> TripService.send(context, TripService.ACTION_STOP)
            ACTION_DEPARTED -> TripService.send(context, TripService.ACTION_DEPARTED)
            ACTION_NOT_YET -> TripService.send(context, TripService.ACTION_NOT_YET, intent.getIntExtra(TripService.EXTRA_INDEX, -1))
            ACTION_SILENCE -> {
                SystemChecks.stopTestAlert()
                TripService.send(context, TripService.ACTION_SILENCE)
                context.getSystemService(NotificationManager::class.java).cancel(TripNotifications.ALERT_ID)
            }
        }
    }

    companion object {
        const val ACTION_STOP = "com.gonnaerim.app.action.STOP"
        const val ACTION_DEPARTED = "com.gonnaerim.app.action.DEPARTED"
        const val ACTION_NOT_YET = "com.gonnaerim.app.action.NOT_YET"
        const val ACTION_SILENCE = "com.gonnaerim.app.action.SILENCE"
    }
}
