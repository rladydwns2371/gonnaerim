package com.gonnaerim.app.notify

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.os.Build

object NotificationChannels {
    /** 이동 중 진행 상황(조용히 갱신). Live Update로 승격되려면 MIN보다 높아야 한다. */
    const val PROGRESS = "trip_progress"
    /** 미리 알림(잠깐 보이고 짧은 진동) */
    const val EARLY = "trip_early"
    /** 내릴 때 알림. 소리·진동은 AlertPlayer가 알람으로 직접 낸다(채널 설정과 겹치면 두 번 울린다). */
    const val ALERT = "trip_alert_v2"
    /** 매일 알림을 저절로 켜지 못할 때 "켤까요?" */
    const val ASK = "alarm_ask"
    private const val OLD_ALERT = "trip_alert"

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
        nm.deleteNotificationChannel(OLD_ALERT)
        nm.createNotificationChannel(
            NotificationChannel(ASK, "매일 알림 켜기", NotificationManager.IMPORTANCE_LOW).apply {
                description = "저절로 켤 수 없는 날 아침에 한 번 물어봅니다"
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(EARLY, "미리 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "내릴 곳이 가까워지면 짧게 알려줍니다"
                enableVibration(false)
                setSound(null, null)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(ALERT, "내릴 때 알림", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "내리거나 갈아탈 때 끌 때까지 알려줍니다"
                enableVibration(false)
                setSound(null, null)
                setBypassDnd(true)
            }
        )
    }
}
