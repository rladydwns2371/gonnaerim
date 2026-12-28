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
import com.gonnaerim.app.domain.FencePlan
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.location.hasPreciseLocation
import com.gonnaerim.app.notify.TripNotifications
import com.gonnaerim.app.service.TripLog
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
 * 울타리를 벗어나면 시스템이 [AlarmReceiver]를 깨워 이동 추적을 켠다. 울릴 것이 없을 때 벗어났으면 새로 있는 곳에 다시 친다.
 */
object DailyAlarms {
    private const val TAG = "DailyAlarms"
    private const val FENCE_M = 200f
    private const val ASK_HOUR = 6
    private val RETRY_MIN = listOf(1, 5, 15, 60, 120, 180)
    private val lock = Mutex()
    private val _fenceFailed = MutableStateFlow(false)
    /** 권한은 있는데 울타리를 못 쳤다(휴대폰의 "Google 위치 정확도"가 꺼져 있을 때 등): 저절로 켜지지 않는다 */
    val fenceFailed: StateFlow<Boolean> = _fenceFailed.asStateFlow()

    private fun broadcast(context: Context, action: String, code: Int) = PendingIntent.getBroadcast(
        context, code, Intent(context, AlarmReceiver::class.java).setAction(action), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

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

    /**
     * 알림을 바꿨거나, 하루가 바뀌었거나, 이동이 끝났을 때: 다음에 울릴 것(오늘 남은 것, 없으면 내일 것)에 맞춰 울타리를 친다.
     * @param at 방금 확인된 현재 위치(울타리를 벗어난 곳). 없으면 직접 받는다
     */
    suspend fun sync(context: Context, ask: Boolean = false, attempt: Int = 0, at: GeoPoint? = null) = lock.withLock {
        val prefs = (context.applicationContext as GonnaerimApp).prefs
        val left = left(context)
        val auto = context.canStartByItself()
        scheduleDaily(context, auto)
        fun askIfNeeded() { if (ask && left.isNotEmpty() && idle(context)) ask(context, left) }
        if (!auto) { log(context, "저절로 켤 수 없음: 위치 '항상 허용'이나 정확한 위치가 꺼져 있음"); askIfNeeded(); return@withLock }
        if (!idle(context)) return@withLock // 이동이 끝나면 다시 부른다
        val upcoming = today().let { AlarmDay.upcoming(prefs.alarms.first(), it.dayOfWeek.value, it.toString(), prefs.alarmsDone.first()) }
        val client = LocationServices.getGeofencingClient(context)
        // 재부팅·강제 종료로 울타리가 사라지면 이것도 함께 사라진다
        val alive = fenceIntent(context, PendingIntent.FLAG_NO_CREATE) != null
        val pi = fenceIntent(context, PendingIntent.FLAG_UPDATE_CURRENT)!!
        if (upcoming.isEmpty()) {
            runCatching { client.removeGeofences(pi).await() }
            prefs.setFencedHere(false)
            return@withLock
        }
        val now = at ?: LocationTracker.currentLocation(context)?.takeIf { it.accuracyM <= 500f }?.point
        val fenced = alive && prefs.fencedHere.first()
        val lastKnown = if (now == null && !fenced) LocationTracker.recentLocation(context, maxAgeMs = Long.MAX_VALUE, timeoutMs = 3_000)?.point else null
        // 한 알림의 도착지는 다른 알림의 출발지일 때가 많다(회사, 집)
        val plan = FencePlan.of(now, lastKnown, fenced, upcoming.flatMap { listOfNotNull(it.origin?.point, it.dest.point) })
        if (!plan.keepHere) {
            runCatching { client.removeGeofences(pi).await() }
            prefs.setFencedHere(false)
        }
        val ok = setFences(context, plan, pi)
        _fenceFailed.value = !ok
        if (ok && !plan.keepHere) prefs.setFencedHere(now != null)
        log(context, when {
            !ok -> "출발 감지 준비 실패(휴대폰의 위치 기능이나 '위치 정확도' 확인)"
            plan.keepHere -> "출발 감지 유지(지금 위치는 못 받음)"
            now != null -> "출발 감지 준비됨"
            plan.here != null -> "출발 감지 준비됨(마지막으로 알던 위치 기준), 다시 확인할 예정"
            else -> "출발 감지 준비됨(지금 위치 모름), 다시 확인할 예정"
        })
        if (!ok) { scheduleDaily(context, auto = false); askIfNeeded() }
        if (!ok || plan.retry) retryLater(context, attempt)
    }

    /** 따라가는 이동이 없는지. 재부팅·업데이트로 끊긴 채 남은 옛 이동은 지운다(남아 있으면 다시는 켜지지 않는다). */
    private fun idle(context: Context): Boolean {
        if (TripStatusHolder.watching.value) return false
        if (TripStatusHolder.status.value == null) return true
        val trips = (context.applicationContext as GonnaerimApp).activeTrips
        val t = trips.load()
        if (t != null && System.currentTimeMillis() - t.engine.startMs <= TripService.MAX_TRIP_MS + 10 * 60_000L) return false
        trips.clear()
        TripStatusHolder.publish(null)
        return true
    }

    private fun fenceIntent(context: Context, flag: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, 21, Intent(context, AlarmReceiver::class.java).setAction(AlarmReceiver.ACTION_LEFT),
        // 시스템이 어떤 울타리인지 채워 넣어야 해서 mutable
        flag or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0,
    )

    @SuppressLint("MissingPermission") // canStartByItself()에서 확인했다
    private suspend fun setFences(context: Context, plan: FencePlan, pi: PendingIntent): Boolean {
        val spots = listOfNotNull(plan.here?.let { "here" to it }) + plan.places.mapIndexed { i, p -> "place$i" to p }
        if (spots.isEmpty()) return plan.keepHere
        val fences = spots.map { (id, p) ->
            Geofence.Builder().setRequestId(id).setCircularRegion(p.lat, p.lon, FENCE_M)
                .setTransitionTypes(Geofence.GEOFENCE_TRANSITION_EXIT).setExpirationDuration(Geofence.NEVER_EXPIRE).build()
        }
        return runCatching {
            LocationServices.getGeofencingClient(context)
                .addGeofences(GeofencingRequest.Builder().setInitialTrigger(0).addGeofences(fences).build(), pi).await()
        }.onFailure { Log.w(TAG, "geofence failed: ${it.message}") }.isSuccess
    }

    /** 저절로 켜지지 않았을 때 어디서 멈췄는지 알 수 있게 남긴다(설정에서 기록을 켠 경우만). 장소는 적지 않는다. */
    private suspend fun log(context: Context, line: String) {
        Log.i(TAG, line)
        if ((context.applicationContext as GonnaerimApp).prefs.settings.first().diagnostics) TripLog(context).add(line)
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

    /** 재부팅 직후에는 구글 위치 서비스가 준비되지 않고(F-042), 한밤에는 폰이 잠들어 지금 위치를 못 받을 수 있다(F-044). */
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
        lostFences(context) // "지금 있는 곳"은 이제 다른 곳이다
        val left = left(context)
        if (!idle(context)) return
        log(context, "머물던 곳을 나섬 · 오늘 남은 알림 ${left.size}개")
        // 갈 곳이 없으면(오늘은 끝났거나 이미 도착지 근처) 새로 있는 곳에서 다시 기다린다
        if (left.isEmpty() || (at != null && AlarmDay.heading(left, at) == null)) { sync(context, at = at); return }
        runCatching { TripService.leave(context, at) }.onFailure {
            log(context, "시스템이 켜는 것을 막음: ${it.javaClass.simpleName}")
            ask(context, left)
            sync(context, at = at)
        }
    }

    /** 쳐 둔 울타리를 더는 믿을 수 없다(벗어났거나, 위치 기능을 껐다 켰거나, 재부팅·업데이트). */
    suspend fun lostFences(context: Context) = (context.applicationContext as GonnaerimApp).prefs.setFencedHere(false)
}

/** 울타리를 벗어났을 때, 하루가 바뀔 때, 재부팅·앱 업데이트·시계 변경 때 불린다. */
class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val event = if (intent.action == ACTION_LEFT) GeofencingEvent.fromIntent(intent) else null
        val pending = goAsync()
        (context.applicationContext as GonnaerimApp).appScope.launch {
            try {
                when {
                    intent.action != ACTION_LEFT -> {
                        if (intent.action == Intent.ACTION_BOOT_COMPLETED || intent.action == Intent.ACTION_MY_PACKAGE_REPLACED) DailyAlarms.lostFences(context)
                        DailyAlarms.sync(context, ask = intent.action == ACTION_DAY, attempt = intent.getIntExtra(EXTRA_ATTEMPT, 0))
                    }
                    // 위치 기능을 껐다 켜면 울타리가 사라진다
                    event == null || event.hasError() -> { DailyAlarms.lostFences(context); DailyAlarms.sync(context) }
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
