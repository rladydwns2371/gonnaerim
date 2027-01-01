package com.gonnaerim.app.ui

import android.annotation.SuppressLint
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationManagerCompat
import com.gonnaerim.app.alarm.hasBackgroundLocation
import com.gonnaerim.app.domain.SetupState
import com.gonnaerim.app.domain.SetupStep
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.location.hasPreciseLocation
import com.gonnaerim.app.notify.AlertPlayer
import com.gonnaerim.app.notify.TripNotifications
import com.gonnaerim.app.service.Ringing
import com.gonnaerim.app.service.TripStatusHolder

/** 알림이 실제로 오기 위한 시스템 조건 점검. */
data class Reliability(
    val location: Boolean,
    val notifications: Boolean,
    /** null = 이 Android 버전에는 해당 없음 */
    val liveUpdates: Boolean?,
    val batteryUnrestricted: Boolean,
    /** 대략적인 위치만 허용한 상태(오차 1~3km라 하차 시점을 맞추기 어렵다) */
    val approximateOnly: Boolean = false,
    /** 알람 볼륨이 0이면 내릴 때 소리가 나지 않는다 */
    val alarmMuted: Boolean = false,
    /** 잠긴 화면에 끄는 화면을 띄울 수 있는지. null = 이 Android 버전에서는 늘 된다 */
    val fullScreen: Boolean? = null,
    /** 다른 앱을 쓰는 중에도 끄는 화면을 띄울 수 있는지 */
    val overApps: Boolean = false,
)

object SystemChecks {
    /** 준비 화면에서 켤 것들. 위치는 정확한 위치까지 켜야 끝난 것으로 본다. */
    fun setup(context: Context): SetupState {
        val c = read(context)
        val always = Build.VERSION.SDK_INT >= 29 // 그 전에는 위치 허용이 곧 항상 허용
        return SetupState(
            needed = SetupStep.entries.filter { (it != SetupStep.ALWAYS || always) && (it != SetupStep.LOCK_SCREEN || c.fullScreen != null) },
            done = buildSet {
                if (c.location && !c.approximateOnly) add(SetupStep.LOCATION)
                if (context.hasBackgroundLocation()) add(SetupStep.ALWAYS)
                if (c.notifications) add(SetupStep.NOTIFICATIONS)
                if (c.overApps) add(SetupStep.OVER_APPS)
                if (c.fullScreen == true) add(SetupStep.LOCK_SCREEN)
            },
        )
    }

    fun read(context: Context): Reliability {
        val nm = context.getSystemService(NotificationManager::class.java)
        val pm = context.getSystemService(PowerManager::class.java)
        return Reliability(
            location = context.hasLocationPermission(),
            notifications = NotificationManagerCompat.from(context).areNotificationsEnabled(),
            liveUpdates = if (Build.VERSION.SDK_INT >= 36) nm.canPostPromotedNotifications() else null,
            batteryUnrestricted = pm.isIgnoringBatteryOptimizations(context.packageName),
            approximateOnly = context.hasLocationPermission() && !context.hasPreciseLocation(),
            alarmMuted = context.getSystemService(AudioManager::class.java).getStreamVolume(AudioManager.STREAM_ALARM) == 0,
            fullScreen = if (Build.VERSION.SDK_INT >= 34) nm.canUseFullScreenIntent() else null,
            overApps = Settings.canDrawOverlays(context),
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

    fun openFullScreenSettings(context: Context) {
        if (Build.VERSION.SDK_INT < 34) return
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { openNotificationSettings(context) }
    }

    /** "다른 앱 위에 표시"는 팝업으로 물을 수 없고 시스템 설정에서만 켠다. */
    fun openOverAppsSettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.fromParts("package", context.packageName, null)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { context.openAppSettings() }
    }

    /** Play 정책상 직접 예외 요청(REQUEST_IGNORE_BATTERY_OPTIMIZATIONS) 대신 목록 화면으로 안내한다. */
    fun openBatterySettings(context: Context) {
        runCatching { context.startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
            .onFailure { context.openAppSettings() }
    }

    private var testPlayer: AlertPlayer? = null

    /** 미리 들어 보기: 실제 내릴 때 알림과 같은 화면·소리·진동, 끄는 방법도 같다(최대 10초). */
    // 알림 권한이 없으면 notify가 무시되거나 SecurityException을 던진다 → runCatching으로 받는다.
    @SuppressLint("MissingPermission")
    fun startTestAlert(context: Context, sound: Boolean) {
        stopTestAlert()
        val r = Ringing(-1, "내릴 때 이렇게 알려드려요", "아래를 옆으로 밀면 꺼져요.")
        TripStatusHolder.publishRinging(r)
        runCatching { NotificationManagerCompat.from(context).notify(TripNotifications.ALERT_ID, TripNotifications.alert(context, r)) }
        testPlayer = AlertPlayer(context.applicationContext).apply {
            onStopped = { stopTestAlert() }
            ring(null, sound = sound, speak = false, maxMs = 10_000)
        }
        appContext = context.applicationContext
    }

    @SuppressLint("StaticFieldLeak") // applicationContext만 담는다
    private var appContext: Context? = null

    fun stopTestAlert() {
        val p = testPlayer ?: return
        testPlayer = null
        p.release()
        TripStatusHolder.publishRinging(null)
        appContext?.let { NotificationManagerCompat.from(it).cancel(TripNotifications.ALERT_ID) }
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
