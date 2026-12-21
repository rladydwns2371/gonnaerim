package com.gonnaerim.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {
    /** 이동 중 진행 상황(조용히 갱신). Live Update로 승격되려면 MIN보다 높아야 한다. */
    const val PROGRESS = "trip_progress"
    /** 하차 준비·도착 알림(헤드업 + 진동). 소리는 앱이 알람 스트림으로 직접 재생한다. */
    const val ALERT = "trip_alert"

    fun ensure(context: Context) {
        if (Build.VERSION.SDK_INT < 26) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(PROGRESS, "이동 진행 상황", NotificationManager.IMPORTANCE_LOW).apply {
                description = "목적지까지 남은 역·시간을 상단에 계속 표시합니다"
                setShowBadge(false)
                enableVibration(false)
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERT, "하차 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "내릴 역·환승역에 가까워지면 알려줍니다"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400)
                // 소리는 AlertPlayer가 알람 스트림으로 재생(무음 모드 대응). 채널 소리를 끄면 중복 재생을 막는다.
                setSound(null, null)
                setBypassDnd(true)
            }
        )
    }
}
