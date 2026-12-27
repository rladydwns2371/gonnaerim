package com.gonnaerim.app.alarm

import android.Manifest
import android.annotation.SuppressLint
import android.app.AlarmManager
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.content.ContextCompat
import com.gonnaerim.app.GonnaerimApp
import com.gonnaerim.app.domain.AlarmDay
import com.gonnaerim.app.domain.AlarmTurn
import com.gonnaerim.app.domain.DailyAlarm
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.location.hasPreciseLocation
import com.gonnaerim.app.notify.TripNotifications
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import com.google.android.gms.common.ConnectionResult
import com.google.android.gms.common.GoogleApiAvailability
import com.google.android.gms.location.Geofence
import com.google.android.gms.location.GeofencingEvent
import com.google.android.gms.location.GeofencingRequest
import com.google.android.gms.location.LocationServices
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.tasks.await
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** "항상 허용": 앱을 열지 않아도 집을 나설 때 저절로 켤 수 있다(D-037). */
fun Context.hasBackgroundLocation(): Boolean = hasLocationPermission() &&
    (Build.VERSION.SDK_INT < 29 || ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_BACKGROUND_LOCATION) == PackageManager.PERMISSION_GRANTED)

/** 저절로 켜질 수 있는 조건이 다 갖춰졌는지. 아니면 아침에 한 번 눌러 켜는 알림을 보낸다. */
fun Context.canStartByItself(): Boolean = hasBackgroundLocation() && hasPreciseLocation() &&
    GoogleApiAvailability.getInstance().isGooglePlayServicesAvailable(this) == ConnectionResult.SUCCESS

/**
 * 매일 알림. 평소에는 아무것도 돌지 않고, 지금 있는 곳과 출발할 만한 곳 둘레에 울타리만 쳐 둔다.
 * 울타리를 벗어나면 시스템이 [AlarmReceiver]를 깨워 이동 추적을 켠다. 하루에 한 번(자정) 울타리를 다시 친다.
 */
object DailyAlarms {
    private const val TAG = "DailyAlarms"
    private const val FENCE_M = 200f
    private const val ASK_HOUR = 6
    private val RETRY_MIN = listOf(1, 5, 15, 60)
    private val lock = Mutex()
    private val _fenceFailed = MutableStateFlow(false)
    /** 권한은 있는데 울타리를 못 쳤다(휴대폰의 "Google 위치 정확도"가 꺼져 있을 때 등): 저절로 켜지지 않는다 */
    val fenceFailed: StateFlow<Boolean> = _fenceFailed.asStateFlow()

    private fun broadcast(context: Context, action: String, code: Int, mutable: Boolean = false) = PendingIntent.getBroadcast(
        context, code, Intent(context, AlarmReceiver::class.java).setAction(action),
        // 시스템이 어떤 울타리인지 채워 넣어야 해서 울타리용만 mutable
        PendingIntent.FLAG_UPDATE_CURRENT or if (mutable && Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else if (mutable) 0 else PendingIntent.FLAG_IMMUTABLE,
    )

    /** 오늘 아직 울리지 않은 것들. 날짜는 자정에 바뀐다. */
    suspend fun left(context: Context): List<AlarmTurn> {
        val prefs = (context.applicationContext as GonnaerimApp).prefs
        val day = today()
        return AlarmDay.left(prefs.alarms.first(), day.dayOfWeek.value, day.toString(), prefs.alarmsDone.first())
    }

    private fun today() = LocalDate.now()

    fun isToday(a: DailyAlarm) = a.enabled && today().dayOfWeek.value in a.days

    /** 요일이나 이미 울렸는지와 상관없이 이 알림("지금 켜기"용) */
    fun turns(a: DailyAlarm): List<AlarmTurn> = today().let { AlarmDay.left(listOf(a.copy(enabled = true, days = (1..7).toSet())), it.dayOfWeek.value, it.toString(), emptySet()) }

    /** 알림을 바꿨거나, 하루가 바뀌었거나, 이동이 끝났을 때: 오늘 남은 것에 맞춰 울타리를 다시 친다. */
    suspend fun sync(context: Context, ask: Boolean = false, attempt: Int = 0) = lock.withLock {
        val left = left(context)
        val auto = context.canStartByItself()
        scheduleDaily(context, auto)
        fun askIfNeeded() { if (ask && left.isNotEmpty() && idle()) ask(context, left) }
        if (!auto) { askIfNeeded(); return@withLock }
        val client = LocationServices.getGeofencingClient(context)
        val pi = broadcast(context, AlarmReceiver.ACTION_LEFT, 21, mutable = true)
        runCatching { client.removeGeofences(pi).await() }
        if (left.isEmpty() || !idle()) return@withLock
        val here = LocationTracker.currentLocation(context)?.takeIf { it.accuracyM <= 500f }?.point
        // 한 알림의 도착지는 다른 알림의 출발지일 때가 많다(회사, 집)
        val places = (left.flatMap { listOfNotNull(it.alarm.origin?.point, it.dest.point) } + listOfNotNull(here))
        val ok = setFences(context, distinct(places), pi)
        _fenceFailed.value = !ok
        if (!ok) { scheduleDaily(context, auto = false); askIfNeeded(); retryLater(context, attempt) }
    }

    private fun idle() = TripStatusHolder.status.value == null && !TripStatusHolder.watching.value

    private fun distinct(points: List<GeoPoint>) = points.fold(emptyList<GeoPoint>()) { acc, p -> if (acc.any { distanceMeters(it, p) < 50 }) acc else acc + p }

    @SuppressLint("MissingPermission") // canStartByItself()에서 확인했다
    private suspend fun setFences(context: Context, points: List<GeoPoint>, pi: PendingIntent): Boolean {
        if (points.isEmpty()) return false
        val fences = points.mapIndexed { i, p ->
            Geofence.Builder().setRequestId("out$i").setCircularRegion(p.lat, p.lon, FENCE_M)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT).setExpirationDuration(Geofence.NEVER_EXPIRE).build()
        }
        return runCatching {
            LocationServices.getGeofencingClient(context)
                .addGeofences(GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build(), pi).await()
        }.onFailure { Log.w(TAG, "geofence failed: ${it.message}") }.isSuccess
    }

    /** 자정이 지나면 하루를 새로 시작한다. 저절로 켤 수 없으면 아침에 물어본다. 몇 분 늦어도 괜찮아 정확한 알람은 쓰지 않는다. */
    private fun scheduleDaily(context: Context, auto: Boolean) {
        val now = LocalDateTime.now()
        val hour = if (auto) 0 else ASK_HOUR
        var at = now.toLocalDate().atTime(hour, 5)
        if (!at.isAfter(now)) at = at.plusDays(1)
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP, at.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli(), broadcast(context, AlarmReceiver.ACTION_DAY, 20))
    }

    /** 재부팅 직후에는 구글 위치 서비스가 준비되지 않아 울타리를 못 칠 수 있다(F-042). */
    private fun retryLater(context: Context, attempt: Int) {
        val minutes = RETRY_MIN.getOrNull(attempt) ?: return
        val pi = PendingIntent.getBroadcast(context, 22, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_RETRY).putExtra(AlarmReceiver.EXTRA_ATTEMPT, attempt + 1),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, System.currentTimeMillis() + minutes * 60_000L, pi)
    }

    private fun ask(context: Context, left: List<AlarmTurn>) = runCatching {
        context.getSystemService(NotificationManager::class.java).notify(TripNotifications.ASK_ID, TripNotifications.askToStart(context, left.first()))
    }

    /** 울타리를 벗어났다. */
    suspend fun onLeft(context: Context, at: GeoPoint?) {
        val left = left(context)
        Log.i(TAG, "left a fence, ${left.size} alarms remain")
        if (left.isEmpty() || !idle()) return
        runCatching { TripService.leave(context, at) }.onFailure { Log.w(TAG, "start refused", it); ask(context, left) }
    }
}

/** 울타리를 벗어났을 때, 하루가 바뀔 때, 재부팅·앱 업데이트·시계 변경 때 불린다. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = if (intent.action == ACTION_LEFT) GeofencingEvent.fromIntent(intent) else null
        val pending = goAsync()
        (context.applicationContext as GonnaerimApp).appScope.launch {
            try {
                when {
                    intent.action != ACTION_LEFT -> DailyAlarms.sync(context, ask = intent.action == ACTION_DAY, attempt = intent.getIntExtra(EXTRA_ATTEMPT, 0))
                    // 위치 기능을 껐다 켜면 울타리가 사라진다
                    event == null || event.hasError() -> DailyAlarms.sync(context)
                    event.geofenceTransition == Geofence.GEOFENCE_TRANSITION_EXIT -> DailyAlarms.onLeft(context, event.triggeringLocation?.let { GeoPoint(it.latitude, it.longitude) })
                }
            } catch (e: Exception) {
                Log.e("AlarmReceiver", "failed", e)
            } finally { pending.finish() }
        }
    }

    companion object {
        const val ACTION_LEFT = "com.gonnaerim.app.LEFT"
        const val ACTION_DAY = "com.gonnaerim.app.DAY"
        const val ACTION_RETRY = "com.gonnaerim.app.RETRY"
        const val EXTRA_ATTEMPT = "attempt"
    }
}
