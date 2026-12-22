package com.gonnaerim.app.ui

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.gonnaerim.app.R
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.notify.AlertPlayer
import com.gonnaerim.app.notify.NotificationChannels
import com.gonnaerim.app.notify.TripNotifications

/** 알림이 실제로 오기 위한 시스템 조건 점검. */
data class Reliability(
    val location: Boolean,
    val notifications: Boolean,
    /** null = 이 Android 버전에는 해당 없음 */
    val liveUpdates: Boolean?,
    val batteryUnrestricted: Boolean,
)

object SystemChecks {
    fun read(context: Context): Reliability {
        val nm = context.getSystemService(NotificationManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        return Reliability(
            location = context.hasLocationPermission(),
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            liveUpdates = if (Build.VERSION.SDK_INT >= 36) nm.canPostPromotedNotifications() else null,
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName),
        )
    }

    fun openNotificationSettings(context: Context) = context.startActivity(
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    )

    fun openLiveUpdateSettings(context: Context) {
        val i = if (Build.VERSION.SDK_INT >= 36) Intent(Settings.ACTION_APP_NOTIFICATION_PROMOTION_SETTINGS)
        else Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
        runCatching { context.startActivity(i.putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { openNotificationSettings(context) }
    }

    /** Play 정책상 직접 예외 요청(REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) 대신 목록 화면으로 안내한다. */
    fun openBatterySettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { context.openAppSettings() }
    }

    /** 테스트 알림: 실제 도착 알림과 같은 채널·진동·알람음(3초). */
    // 알림 권한이 없으면 notify가 무시되거나 SecurityException을 던진다 → runCatching으로 받는다.
    @SuppressLint("MissingPermission")
    fun sendTestAlert(context: Context, sound: Boolean) {
        val n = NotificationCompat.Builder(context, NotificationChannels.ALERT)
            .setSmallIcon(R.drawable.ic_stat_gonnaerim)
            .setContentTitle("테스트 알림이에요")
            .setContentText("이 알림이 보이고 진동이 울렸다면 하차 알림도 제대로 와요.")
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(TripNotifications.ALERT_ID, n) }
        val player = AlertPlayer(context.applicationContext)
        player.arrive(null, sound = sound, speak = false)
        Handler(Looper.getMainLooper()).postDelayed({ player.release() }, 3_000)
    }

    val manufacturerTip: String
        get() = when (Build.MANUFACTURER.lowercase()) {
            "samsung" -> "삼성: 설정 > 배터리 > 백그라운드 사용 제한 > '절전 예외 앱'에 곧내림을 추가하세요. '사용하지 않는 앱 절전'에 들어가 있으면 빼 주세요."
            "xiaomi", "redmi", "poco" -> "샤오미: 앱 정보 > 배터리 절약 > '제한 없음'으로 바꾸고, 자동 시작을 허용하세요."
            "huawei", "honor" -> "화웨이: 설정 > 배터리 > 앱 실행 > 곧내림을 '수동 관리'로 두고 모두 허용하세요."
            "oneplus", "oppo", "realme" -> "설정 > 배터리 > 곧내림 > '백그라운드 활동 허용'을 켜 주세요."
            else -> "배터리 최적화 목록에서 곧내림을 '최적화 안 함'으로 두면 화면이 꺼져도 더 안정적으로 알려드려요."
        }
}
