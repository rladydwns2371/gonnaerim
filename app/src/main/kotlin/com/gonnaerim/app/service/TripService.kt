package com.gonnaerim.app.service

import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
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

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> { endTrip(EndReason.MANUAL); return START_NOT_STICKY }
            ACTION_SILENCE -> { player.silence(); return if (engine == null) stopIfIdle() else START_STICKY }
            ACTION_ANCHOR -> {
                val idx = intent.getIntExtra(EXTRA_INDEX, -1)
                engine?.takeIf { idx >= 0 }?.let { it.anchorAtStop(idx, System.currentTimeMillis()); tick(force = true) }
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
        lifecycleScope.launch {
            runCatching { app.network.await() }.getOrNull()?.let { net ->
                TripNotifications.registerLineColors(net.lines.mapValues { it.value.color })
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
        if (e.onFix(fix)) tick()
    }

    private fun tick(force: Boolean = false) {
        val e = engine ?: return
        var t = trip ?: return
        val now = System.currentTimeMillis()
        val p = e.progressAt(now)

        val events = AlertPolicy.evaluate(e, p, t.fired)
        if (events.isNotEmpty()) {
            var fired = t.fired
            events.forEach { fired = fired + AlertPolicy.keysToRecord(it) }
            val finalArrive = events.any { it.isFinal && it.type == AlertType.ARRIVE }
            t = t.copy(fired = fired, arrivedAtMs = if (finalArrive) (t.arrivedAtMs ?: now) else t.arrivedAtMs)
            fire(t.plan, AlertPolicy.mostUrgent(events), p.confidence)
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

        val arrivedAt = t.arrivedAtMs
        when {
            arrivedAt != null && now - arrivedAt > AUTO_END_AFTER_ARRIVAL_MS -> endTrip(EndReason.AUTO_AFTER_ARRIVAL)
            now - t.engine.startMs > MAX_TRIP_MS -> endTrip(EndReason.TIME_LIMIT)
        }
    }

    private fun fire(plan: TripPlan, e: AlertEvent, confidence: Confidence) {
        Telemetry.log(AppEvent.AlertFired(e.type,
            if (e.isFinal) AppEvent.AlertFired.Target.DESTINATION else AppEvent.AlertFired.Target.TRANSFER,
            freeLeg = plan.segmentIsFree((e.stopIndex - 1).coerceAtLeast(0)), estimated = confidence != Confidence.GPS))
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(TripNotifications.ALERT_ID, TripNotifications.alert(this, plan, e))
        val (title, _) = TripNotifications.alertText(plan, e)
        if (e.type == AlertType.ARRIVE) player.arrive(title, plan.alerts.alarmSound, plan.alerts.speak)
        else player.prepare(title, plan.alerts.speak)
    }

    private fun updateNotification(plan: TripPlan, p: TripProgress, now: Long, force: Boolean) {
        val key = listOf(TripFormat.headline(plan, p), TripFormat.chip(plan, p), (p.fraction * 100).toInt(), TripFormat.detail(plan, p, now)).joinToString("|")
        if (!force && key == lastNotificationKey) return
        lastNotificationKey = key
        getSystemService(NotificationManager::class.java)
            .notify(TripNotifications.PROGRESS_ID, TripNotifications.progress(this, plan, p, now))
    }

    private fun endTrip(reason: EndReason) {
        trip?.let { t ->
            val minutes = (System.currentTimeMillis() - t.engine.startMs) / 60_000
            Telemetry.log(AppEvent.TripEnd(reason, minutes, reachedDestination = t.arrivedAtMs != null))
        }
        tickJob?.cancel()
        tracker.stop()
        player.silence()
        app.activeTrips.clear()
        TripStatusHolder.publish(null)
        engine = null; trip = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        getSystemService(NotificationManager::class.java).cancel(TripNotifications.PROGRESS_ID)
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
        player.release()
        super.onDestroy()
    }

    companion object {
        private const val TAG = "TripService"
        const val ACTION_STOP = "com.gonnaerim.app.STOP"
        const val ACTION_SILENCE = "com.gonnaerim.app.SILENCE"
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
        const val AUTO_END_AFTER_ARRIVAL_MS = 3 * 60_000L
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
