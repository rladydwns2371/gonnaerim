package com.gonnaerim.app.service

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.gonnaerim.app.GonnaerimApp
import com.gonnaerim.app.data.ActiveTrip
import com.gonnaerim.app.domain.AlertEvent
import com.gonnaerim.app.domain.AlertPolicy
import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.LocationFix
import com.gonnaerim.app.domain.OvershootDetector
import com.gonnaerim.app.domain.ProgressEngine
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.EndReason
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.notify.AlertPlayer
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.notify.TripNotifications
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * 사용자가 시작한 이동 동안만 실행되는 위치 Foreground Service.
 * 상태는 매 갱신마다 [com.gonnaerim.app.data.ActiveTripStore]에 저장돼 프로세스가 죽어도 이어서 진행한다.
 */
class TripService : LifecycleService() {
    private val app get() = application as GonnaerimApp
    private var trip: ActiveTrip? = null
    private var engine: ProgressEngine? = null
    private val tracker by lazy { LocationTracker(this, ::onFix) }
    private val player by lazy { AlertPlayer(this) }
    private var tickJob: Job? = null
    private var lastNotificationKey = ""
    private var lastSavedMs = 0L
    /** 시스템이 백그라운드에서 재시작한 경우: Android는 이때 '앱 사용 중' 위치를 주지 않는다. */
    private var restoredWithoutUi = false
    private var serviceStartMs = 0L
    private var lastRawFixMs = 0L
    private var pausedNotified = false
    /** 화면이 꺼져도 시간 추정과 알림 판단이 멈추지 않게 이동 중에만 잡는다(위치 신호가 없으면 기기가 잠들어 알림이 늦는다). */
    private var wakeLock: PowerManager.WakeLock? = null
    private var repostJob: Job? = null
    private var overshoot: OvershootDetector? = null
    private var finalAcked = false
    private var missedNotified = false
    private var log: TripLog? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> { endTrip(EndReason.MANUAL); return START_NOT_STICKY }
            ACTION_SILENCE -> { acknowledge(); return if (engine == null) stopIfIdle() else START_STICKY }
            ACTION_DEPARTED -> {
                engine?.let { if (it.progressAt(System.currentTimeMillis()).beforeDeparture) { it.anchorAtStop(0, System.currentTimeMillis()); log?.add("사용자: 방금 탔어요"); tick(force = true) } }
                return if (engine == null) stopIfIdle() else START_STICKY
            }
            ACTION_NOT_YET -> { notYet(intent.getIntExtra(EXTRA_INDEX, -1)); return if (engine == null) stopIfIdle() else START_STICKY }
            ACTION_ANCHOR -> {
                val idx = intent.getIntExtra(EXTRA_INDEX, -1)
                engine?.takeIf { idx >= 0 }?.let { it.anchorAtStop(idx, System.currentTimeMillis()); log?.add("사용자: 지금 ${it.plan.stops.getOrNull(idx)?.name}"); tick(force = true) }
                return if (engine == null) stopIfIdle() else START_STICKY
            }
        }
        if (intent?.action == ACTION_REFRESH && engine != null) {
            // 앱 화면이 열린 지금 다시 foreground로 올려 위치 접근을 되살린다
            runCatching { promote(TripNotifications.progress(this, trip!!.plan, engine!!.progressAt(System.currentTimeMillis()), System.currentTimeMillis())) }
            tracker.restart()
            restoredWithoutUi = false
            clearPaused()
            return START_STICKY
        }
        if (engine != null) return START_STICKY // 이미 실행 중
        restoredWithoutUi = intent == null
        serviceStartMs = System.currentTimeMillis()

        val saved = app.activeTrips.load() ?: return stopIfIdle()
        if (!hasLocationPermission()) {
            fail("위치 권한이 없어 진행 상황을 추적할 수 없어요. 앱에서 권한을 허용해 주세요.")
            return START_NOT_STICKY
        }
        trip = saved
        engine = ProgressEngine(saved.plan, saved.engine)
        val now = System.currentTimeMillis()
        val first = TripNotifications.progress(this, saved.plan, engine!!.progressAt(now), now)
        try {
            promote(first)
        } catch (e: Exception) {
            // Android 12+ 백그라운드 시작 제한, 14+ 권한 조건 등
            Log.w(TAG, "startForeground failed", e)
            fail("앱을 열어 이동을 다시 시작해 주세요.")
            return START_NOT_STICKY
        }
        if (saved.plan.alerts.speak) player.prepareTts()
        player.onStopped = { acknowledge(byUser = false) }
        overshoot = OvershootDetector(saved.plan.destination.point)
        wakeLock = getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "gonnaerim:trip")
            .apply { setReferenceCounted(false); acquire(MAX_TRIP_MS) }
        lifecycleScope.launch {
            if (app.prefs.settings.first().diagnostics) log = TripLog(this@TripService).apply {
                add("출발 ${saved.plan.title} · ${saved.plan.stops.size - 1}구간 · 추정 ${(saved.plan.totalSeconds / 60).toInt()}분")
            }
        }
        lifecycleScope.launch {
            runCatching { app.network.await() }.getOrNull()?.let { net ->
                TripNotifications.registerLineColors(net.lines.mapValues { it.value.color })
                TripNotifications.registerLineNames(net.lines.mapValues { it.value.name })
                lastNotificationKey = ""
            }
        }
        tracker.start(FAR_INTERVAL_MS)
        tickJob = lifecycleScope.launch {
            while (isActive) { tick(); delay(TICK_MS) }
        }
        return START_STICKY
    }

    private fun promote(n: android.app.Notification) = ServiceCompat.startForeground(
        this, TripNotifications.PROGRESS_ID, n,
        if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION else 0,
    )

    private fun clearPaused() {
        if (pausedNotified) getSystemService(NotificationManager::class.java).cancel(TripNotifications.ERROR_ID)
        pausedNotified = false
    }

    private fun onFix(fix: LocationFix) {
        lastRawFixMs = System.currentTimeMillis()
        if (restoredWithoutUi) { restoredWithoutUi = false; clearPaused() }
        val e = engine ?: return
        val used = e.onFix(fix)
        if (!missedNotified && trip?.arrivedAtMs != null && overshoot?.onFix(fix) == true && !finalAcked) missed()
        if (used) tick()
    }

    private fun tick(force: Boolean = false) {
        val e = engine ?: return
        var t = trip ?: return
        val now = System.currentTimeMillis()
        val p = e.progressAt(now)

        val rearmed = AlertPolicy.rearm(e, p, t.fired)
        if (rearmed != t.fired) {
            val finalKey = AlertEvent.key(t.plan.stops.lastIndex, AlertType.ARRIVE)
            val undone = finalKey in t.fired && finalKey !in rearmed
            if (undone) { finalAcked = false; log?.add("알림 되돌림: 실제 위치 ${TripFormat.distance(p.remainingMeters)} 남음") }
            t = t.copy(fired = rearmed, arrivedAtMs = if (undone) null else t.arrivedAtMs)
        }
        if (p.arrived && t.reachedAtMs == null) { t = t.copy(reachedAtMs = now); log?.add("위치로 도착 확인") }
        val events = AlertPolicy.evaluate(e, p, t.fired)
        if (events.isNotEmpty()) {
            var fired = t.fired
            events.forEach { fired = fired + AlertPolicy.keysToRecord(it) }
            val finalArrive = events.any { it.isFinal && it.type == AlertType.ARRIVE }
            t = t.copy(fired = fired, arrivedAtMs = if (finalArrive) (t.arrivedAtMs ?: now) else t.arrivedAtMs)
            fire(t.plan, AlertPolicy.mostUrgent(events), p)
        }
        t = t.copy(engine = e.state)
        trip = t
        if (force || events.isNotEmpty() || now - lastSavedMs > SAVE_EVERY_MS) {
            app.activeTrips.save(t); lastSavedMs = now
        }
        TripStatusHolder.publish(TripStatusHolder.of(t.plan, p, t.fired, t.arrivedAtMs, now, t.engine))
        updateNotification(t.plan, p, now, force)
        tracker.start(if (p.legTargetSeconds < NEAR_SECONDS || p.legTargetMeters < NEAR_METERS) NEAR_INTERVAL_MS else FAR_INTERVAL_MS)

        if (restoredWithoutUi && !pausedNotified && lastRawFixMs == 0L && now - serviceStartMs > PAUSED_NOTICE_MS && !p.arrived) {
            pausedNotified = true
            getSystemService(NotificationManager::class.java)
                .notify(TripNotifications.ERROR_ID, TripNotifications.locationPaused(this))
        }

        // 내릴 때 알림은 도착 1~2분 전에 울리므로, 도착이 확인되기 전에는 넉넉히 기다린다(추정이 빨랐어도 다시 울릴 수 있게)
        val arrivedAt = t.arrivedAtMs
        val reachedAt = t.reachedAtMs
        when {
            TripStatusHolder.ringing.value != null -> Unit
            (reachedAt != null && now - reachedAt > AUTO_END_AFTER_REACHED_MS) || (arrivedAt != null && now - arrivedAt > AUTO_END_AFTER_ALERT_MS) -> endTrip(EndReason.AUTO_AFTER_ARRIVAL)
            now - t.engine.startMs > MAX_TRIP_MS -> endTrip(EndReason.TIME_LIMIT)
        }
    }

    private fun fire(plan: TripPlan, e: AlertEvent, p: TripProgress) {
        Telemetry.log(AppEvent.AlertFired(e.type,
            if (e.isFinal) AppEvent.AlertFired.Target.DESTINATION else AppEvent.AlertFired.Target.TRANSFER,
            freeLeg = plan.segmentIsFree((e.stopIndex - 1).coerceAtLeast(0)), estimated = p.confidence != Confidence.GPS))
        val (title, text) = TripNotifications.alertText(plan, e, p)
        log?.add("${if (e.type == AlertType.ARRIVE) "내릴 때" else "미리"} 알림 ${e.stop.name} · ${if (e.estimated) "추정" else "위치"} 기준 · " +
            "${TripFormat.distance((e.stop.cumMeters - p.alongMeters).coerceAtLeast(0.0))} 전 · 마지막 위치 ${p.lastFixAgeMs?.let { "${it / 1000}초 전" } ?: "없음"}")
        val r = Ringing(e.stopIndex, title, text, canPostpone = e.estimated)
        if (e.type == AlertType.PREPARE) {
            getSystemService(NotificationManager::class.java).notify(TripNotifications.EARLY_ID, TripNotifications.early(this, r))
            player.prepare(title, plan.alerts.speak)
        } else startRinging(plan, r, if (e.isFinal) AlertPlayer.FINAL_MAX_MS else AlertPlayer.TRANSFER_MAX_MS)
    }

    private fun startRinging(plan: TripPlan, r: Ringing, maxMs: Long) {
        TripStatusHolder.publishRinging(r)
        val nm = getSystemService(NotificationManager::class.java)
        nm.cancel(TripNotifications.EARLY_ID)
        wakeScreen()
        player.ring(r.title, plan.alerts.alarmSound, plan.alerts.speak, maxMs)
        repostJob?.cancel()
        repostJob = lifecycleScope.launch {
            var first = true
            while (isActive) {
                if (first || !TripStatusHolder.uiVisible) nm.notify(TripNotifications.ALERT_ID, TripNotifications.alert(this@TripService, r))
                first = false
                delay(REPOST_MS)
            }
        }
    }

    /** 잠금 화면에서 알림과 끄기 버튼이 바로 보이도록 화면을 잠깐 켠다. 기기가 허용하지 않으면 소리·진동만 난다. */
    @Suppress("DEPRECATION")
    private fun wakeScreen() {
        runCatching {
            getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.SCREEN_BRIGHT_WAKE_LOCK or PowerManager.ACQUIRE_CAUSES_WAKEUP, "gonnaerim:alert").acquire(10_000)
        }.onFailure { Log.w(TAG, "screen wake not allowed", it) }
    }

    private fun stopRinging() {
        repostJob?.cancel(); repostJob = null
        player.silence()
        TripStatusHolder.publishRinging(null)
    }

    /** 알람을 끈다. 목적지 알람도 이동을 바로 끝내지는 않는다(도착이 확인되면 알아서 끝난다). */
    private fun acknowledge(byUser: Boolean = true) {
        val r = TripStatusHolder.ringing.value
        stopRinging()
        if (r == null) return
        log?.add(if (byUser) "알람 끔" else "알람 멈춤(볼륨 버튼·시간 초과)")
        if (byUser && r.stopIndex == trip?.plan?.stops?.lastIndex) finalAcked = true
        // 시간이 다 돼 멈췄다면 알림은 남겨 둔다
        if (byUser) getSystemService(NotificationManager::class.java).cancel(TripNotifications.ALERT_ID)
        if (engine != null) tick(force = true)
    }

    /** 추정이 빨랐다: 한 역 전(버스는 몇 분 전)으로 되돌리고 다시 울릴 수 있게 한다. */
    private fun notYet(index: Int) {
        val e = engine
        val t = trip
        stopRinging()
        getSystemService(NotificationManager::class.java).cancel(TripNotifications.ALERT_ID)
        if (e == null || t == null || index !in 1..t.plan.stops.lastIndex) return
        AlertPolicy.postpone(e, index, System.currentTimeMillis())
        trip = t.copy(fired = AlertPolicy.undoFinal(index, t.fired), arrivedAtMs = null)
        log?.add("사용자: 아직이에요(${t.plan.stops[index].name})")
        tick(force = true)
    }

    private fun missed() {
        val t = trip ?: return
        missedNotified = true
        val (title, text) = TripNotifications.missedText(t.plan)
        log?.add("지나침 감지")
        startRinging(t.plan, Ringing(t.plan.stops.lastIndex, title, text), AlertPlayer.FINAL_MAX_MS)
    }

    private fun updateNotification(plan: TripPlan, p: TripProgress, now: Long, force: Boolean) {
        val key = listOf(TripFormat.headline(plan, p), TripFormat.chip(plan, p), (p.fraction * 100).toInt(), TripFormat.detail(plan, p, now), TripStatusHolder.ringing.value?.title).joinToString("|")
        if (!force && key == lastNotificationKey) return
        lastNotificationKey = key
        getSystemService(NotificationManager::class.java)
            .notify(TripNotifications.PROGRESS_ID, TripNotifications.progress(this, plan, p, now, TripStatusHolder.ringing.value))
    }

    private fun endTrip(reason: EndReason) {
        trip?.let { t ->
            val minutes = (System.currentTimeMillis() - t.engine.startMs) / 60_000
            Telemetry.log(AppEvent.TripEnd(reason, minutes, reachedDestination = t.arrivedAtMs != null))
        }
        tickJob?.cancel()
        tracker.stop()
        stopRinging()
        log?.add("종료: ${reason.key}")
        wakeLock?.let { if (it.isHeld) it.release() }
        app.activeTrips.clear()
        TripStatusHolder.publish(null)
        engine = null; trip = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).apply { cancel(TripNotifications.PROGRESS_ID); cancel(TripNotifications.EARLY_ID); cancel(TripNotifications.ALERT_ID) }
        stopSelf()
    }

    private fun fail(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(TripNotifications.ERROR_ID, TripNotifications.error(this, message))
        stopSelf()
    }

    private fun stopIfIdle(): Int { if (engine == null) stopSelf(); return START_NOT_STICKY }

    override fun onDestroy() {
        tickJob?.cancel()
        tracker.stop()
        stopRinging()
        wakeLock?.let { if (it.isHeld) it.release() }
        player.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TripService"
        const val ACTION_STOP = "com.gonnaerim.app.STOP"
        const val ACTION_SILENCE = "com.gonnaerim.app.SILENCE"
        const val ACTION_DEPARTED = "com.gonnaerim.app.DEPARTED"
        const val ACTION_NOT_YET = "com.gonnaerim.app.NOT_YET"
        const val ACTION_ANCHOR = "com.gonnaerim.app.ANCHOR"
        const val ACTION_REFRESH = "com.gonnaerim.app.REFRESH"
        const val PAUSED_NOTICE_MS = 45_000L
        const val EXTRA_INDEX = "index"

        const val TICK_MS = 5_000L
        const val SAVE_EVERY_MS = 15_000L
        const val NEAR_INTERVAL_MS = 4_000L
        const val FAR_INTERVAL_MS = 10_000L
        const val NEAR_SECONDS = 360.0
        const val NEAR_METERS = 3_000.0
        const val AUTO_END_AFTER_REACHED_MS = 2 * 60_000L
        const val AUTO_END_AFTER_ALERT_MS = 10 * 60_000L
        /** 위로 뜬 알림은 몇 초 뒤 사라진다 → 끄기 전까지 다시 띄운다 */
        const val REPOST_MS = 7_000L
        const val MAX_TRIP_MS = 4 * 60 * 60_000L

        /** 이동 시작: 화면이 보이는 상태에서 호출해야 한다(위치 FGS 시작 조건). */
        fun start(context: Context, plan: TripPlan) {
            val app = context.applicationContext as GonnaerimApp
            val now = System.currentTimeMillis()
            val trip = ActiveTrip(plan, EngineState(startMs = now))
            app.activeTrips.save(trip)
            TripStatusHolder.publish(TripStatusHolder.snapshot(trip, now))
            ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
        }

        /** 앱 화면이 보일 때 호출: 진행 중 이동이 있으면 서비스를 foreground에서 다시 올린다(시스템 재시작 후 위치 복구). */
        fun refreshIfActive(context: Context) {
            val app = context.applicationContext as GonnaerimApp
            if (app.activeTrips.load() == null) return
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, TripService::class.java).setAction(ACTION_REFRESH))
            }.onFailure { Log.w(TAG, "refresh failed", it) }
        }

        fun send(context: Context, action: String, index: Int? = null) {
            val i = Intent(context, TripService::class.java).setAction(action)
            index?.let { i.putExtra(EXTRA_INDEX, it) }
            runCatching { context.startService(i) }.onFailure {
                // 서비스가 없는데 종료 요청이면 저장 상태만 정리
                if (action == ACTION_STOP) {
                    (context.applicationContext as GonnaerimApp).activeTrips.clear()
                    TripStatusHolder.publish(null)
                    TripNotifications.cancelAll(context)
                }
            }
        }
    }
}
