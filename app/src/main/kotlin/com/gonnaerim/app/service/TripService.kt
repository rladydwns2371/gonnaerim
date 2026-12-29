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
import com.gonnaerim.app.RingActivity
import com.gonnaerim.app.alarm.DailyAlarms
import com.gonnaerim.app.alarm.canStartByItself
import com.gonnaerim.app.data.ActiveTrip
import com.gonnaerim.app.data.AutoTrip
import com.gonnaerim.app.domain.AlarmDay
import com.gonnaerim.app.domain.AlarmPlanner
import com.gonnaerim.app.domain.AlarmTurn
import com.gonnaerim.app.domain.AlertEvent
import com.gonnaerim.app.domain.AlertPolicy
import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.DepartureWatch
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.LocationFix
import com.gonnaerim.app.domain.OffRouteDetector
import com.gonnaerim.app.domain.OvershootDetector
import com.gonnaerim.app.domain.ProgressEngine
import com.gonnaerim.app.domain.StayDetector
import com.gonnaerim.app.domain.WrongWayDetector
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
    /** 집을 나서기를 기다리는 동안만 값이 있다 */
    private var departure: DepartureWatch? = null
    private var watchJob: Job? = null
    private var offRoute: OffRouteDetector? = null
    private var stay: StayDetector? = null
    private var wrongWay: WrongWayDetector? = null
    /** 오늘 남은 다른 방향들(잘못 짚었을 때 바꿀 후보) */
    private var otherTurns: List<AlarmTurn> = emptyList()

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        when (intent?.action) {
            ACTION_STOP -> { if (engine == null && watchJob != null) { stopWatch(); return START_NOT_STICKY }; endTrip(EndReason.MANUAL); return START_NOT_STICKY }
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
        if (engine != null) {
            // startForegroundService로 불렸으면 이미 실행 중이어도 다시 올려야 한다
            if (intent?.action == ACTION_WATCH || intent?.action == ACTION_LEAVE) runCatching { promote(TripNotifications.progress(this, trip!!.plan, engine!!.progressAt(System.currentTimeMillis()), System.currentTimeMillis())) }
            return START_STICKY // 이미 실행 중
        }
        if (intent?.action == ACTION_WATCH) return startWatch()
        if (intent?.action == ACTION_LEAVE) return startLeaving(
            if (intent.hasExtra(EXTRA_LAT)) GeoPoint(intent.getDoubleExtra(EXTRA_LAT, 0.0), intent.getDoubleExtra(EXTRA_LON, 0.0)) else null)
        restoredWithoutUi = intent == null
        serviceStartMs = System.currentTimeMillis()

        val saved = app.activeTrips.load() ?: return stopIfIdle()
        clearWatch()
        if (!hasLocationPermission()) {
            fail("위치 권한이 없어 진행 상황을 추적할 수 없어요. 앱에서 권한을 허용해 주세요.")
            return START_NOT_STICKY
        }
        return begin(saved)
    }

    private fun begin(saved: ActiveTrip): Int {
        trip = saved
        engine = ProgressEngine(saved.plan, saved.engine)
        offRoute = saved.auto?.let { OffRouteDetector(saved.plan) }
        stay = saved.auto?.let { StayDetector() }
        wrongWay = saved.auto?.let { WrongWayDetector() }
        otherTurns = emptyList()
        saved.auto?.let { a -> lifecycleScope.launch { otherTurns = DailyAlarms.left(this@TripService).filter { it.key != a.key } } }
        finalAcked = false; missedNotified = false; lastNotificationKey = ""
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
        player.onStopped = ::mute
        overshoot = OvershootDetector(saved.plan.destination.point)
        wakeLock?.let { if (it.isHeld) it.release() }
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

    // ---- 매일 알림 ----
    /** 저절로 켤 수 없어 사용자가 눌러 켠 날: 앱이 떠 있는 채로 집을 나서기를 기다린다. */
    private fun startWatch(): Int {
        if (!promoteWaiting()) return START_NOT_STICKY
        getSystemService(NotificationManager::class.java).cancel(TripNotifications.ASK_ID)
        departure = DepartureWatch()
        TripStatusHolder.publishWatching(true)
        watchJob?.cancel()
        watchJob = lifecycleScope.launch {
            while (isActive) {
                val left = DailyAlarms.left(this@TripService)
                if (left.isEmpty()) { stopWatch(); return@launch }
                getSystemService(NotificationManager::class.java).notify(TripNotifications.PROGRESS_ID, TripNotifications.watching(this@TripService, left.first()))
                delay(WATCH_CHECK_MS)
            }
        }
        tracker.start(WATCH_INTERVAL_MS, saving = true)
        return START_STICKY
    }

    private fun promoteWaiting(): Boolean = try {
        promote(TripNotifications.watching(this, null)); true
    } catch (e: Exception) {
        Log.w(TAG, "start refused", e)
        val context = applicationContext
        app.appScope.launch { DailyAlarms.sync(context, ask = true) }
        stopSelf(); false
    }

    private fun watchFix(fix: LocationFix) {
        if (System.currentTimeMillis() - fix.timeMs > STALE_FIX_MS) return
        when (departure?.onFix(fix)) {
            DepartureWatch.Decision.WAIT -> tracker.start(WATCH_INTERVAL_MS, saving = true)
            // 움직인 것 같으면 정확한 위치로 바로 확인한다
            DepartureWatch.Decision.CHECK -> tracker.start(FAR_INTERVAL_MS)
            DepartureWatch.Decision.DEPARTED -> { val from = departure!!.origin ?: fix.point; clearWatch(); depart(from, fix) }
            null -> Unit
        }
    }

    /** 집이나 회사 둘레를 벗어나 시스템이 깨웠다. */
    private fun startLeaving(at: GeoPoint?): Int {
        if (!promoteWaiting()) return START_NOT_STICKY
        lifecycleScope.launch {
            val fix = LocationTracker.currentLocation(this@TripService)
            val from = at ?: fix?.point
            if (from == null) finishAuto(null) else depart(from, fix)
        }
        return START_STICKY
    }

    /** [from]을 나섰다: 오늘 남은 것 중 갈 만한 곳을 골라 거기까지 따라간다. */
    private fun depart(from: GeoPoint, fix: LocationFix?) {
        lifecycleScope.launch {
            val turn = AlarmDay.heading(DailyAlarms.left(this@TripService), from)
            if (engine != null) return@launch
            if (turn == null) { finishAuto(null); return@launch }
            val now = System.currentTimeMillis()
            val plan = AlarmPlanner.plan(app.network.await(), fix?.point ?: from, turn.alarm.stops, app.prefs.settings.first().alerts)
            val t = ActiveTrip(plan, EngineState(startMs = now, auto = true), auto = AutoTrip(turn.key, turn.alarm.stops, waiting = !canStartByItself()))
            app.activeTrips.save(t)
            serviceStartMs = now
            begin(t)
            fix?.let(::onFix)
        }
    }

    private fun clearWatch() {
        watchJob?.cancel(); watchJob = null
        departure = null
        TripStatusHolder.publishWatching(false)
    }

    private fun stopWatch() {
        clearWatch()
        tracker.stop()
        val context = applicationContext
        app.appScope.launch { DailyAlarms.sync(context) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 저절로 켜진 이동이 끝났다. [key]가 있으면 오늘 그 알림은 끝난 것이다. 남은 것이 있으면 다시 나서기를 기다린다. */
    private fun finishAuto(key: String?) {
        val context = applicationContext
        app.appScope.launch { key?.let { app.prefs.markAlarmDone(it) }; DailyAlarms.sync(context) }
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    /** 가는 쪽을 잘못 짚었다: 진행을 버리고 [turn]으로 다시 따라간다. */
    private fun turnTo(turn: AlarmTurn, fix: LocationFix) {
        wrongWay = null
        lifecycleScope.launch {
            val plan = AlarmPlanner.plan(app.network.await(), fix.point, turn.alarm.stops, app.prefs.settings.first().alerts)
            val old = trip ?: return@launch
            log?.add("방향을 바꿈 → ${turn.dest.name}")
            val state = EngineState(startMs = old.engine.startMs, auto = true)
            trip = ActiveTrip(plan, state, auto = AutoTrip(turn.key, turn.alarm.stops, old.auto?.waiting == true)).also { app.activeTrips.save(it) }
            engine = ProgressEngine(plan, state)
            offRoute = OffRouteDetector(plan)
            overshoot = OvershootDetector(plan.destination.point)
            finalAcked = false; missedNotified = false; lastNotificationKey = ""
            onFix(fix)
        }
    }

    /** 지하철로 간다고 봤는데 다른 길로 가고 있다: 노선을 버리고 거리로 알린다. */
    private fun replan(fix: LocationFix) {
        val t = trip ?: return
        val auto = t.auto ?: return
        val left = AlarmPlanner.remaining(t.plan, engine?.progressAt(fix.timeMs)?.alongMeters ?: 0.0, auto.stops)
        log?.add("노선에서 멀어짐 → 거리 기준으로 바꿈")
        val plan = AlarmPlanner.byDistance(fix.point, left, t.plan.alerts)
        val state = EngineState(startMs = t.engine.startMs, anchorTimeMs = fix.timeMs, auto = true)
        trip = t.copy(plan = plan, engine = state, fired = emptySet(), arrivedAtMs = null, reachedAtMs = null)
        engine = ProgressEngine(plan, state)
        offRoute = null
        overshoot = OvershootDetector(plan.destination.point)
        finalAcked = false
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
        if (engine == null) { watchFix(fix); return }
        // 점심·산책처럼 내릴 곳으로 가는 길이 아니었으면 조용히 끄고 다시 나서기를 기다린다
        if (stay?.onFix(fix) == true && trip?.let { it.arrivedAtMs == null && it.reachedAtMs == null } == true) { log?.add("한곳에 머묾"); endTrip(EndReason.STAYED); return }
        val t = trip
        if (t?.auto != null && t.arrivedAtMs == null && t.reachedAtMs == null) wrongWay?.onFix(fix, t.auto.stops.last().place.point, otherTurns)?.let { turnTo(it, fix); return }
        if (offRoute?.onFix(fix) == true && trip?.arrivedAtMs == null) replan(fix)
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
            TripStatusHolder.ringing.value?.muted == false -> Unit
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
        } else startRinging(plan, r, AlertPlayer.RING_MAX_MS)
    }

    private fun startRinging(plan: TripPlan, r: Ringing, maxMs: Long) {
        TripStatusHolder.publishRinging(r)
        val nm = getSystemService(NotificationManager::class.java)
        nm.cancel(TripNotifications.EARLY_ID)
        player.ring(r.title, plan.alerts.alarmSound, plan.alerts.speak, maxMs)
        repostJob?.cancel()
        repostJob = lifecycleScope.launch {
            var first = true
            while (isActive) {
                if (first || !TripStatusHolder.uiVisible) nm.notify(TripNotifications.ALERT_ID, TripNotifications.alert(this@TripService, r))
                if (first) {
                    // 폰을 쓰는 중이면 시스템은 알림만 띄운다 → 허용했으면 쓰던 앱 위로 직접 연다(D-048)
                    if (getSystemService(PowerManager::class.java).isInteractive) RingActivity.openOverApps(this@TripService)
                    // 끄는 화면이 화면을 켠다. 뜨지 않았으면(권한이 없거나 막힌 기기) 직접 켜서 알림이라도 보이게 한다.
                    // 먼저 켜 버리면 시스템이 '쓰는 중'으로 보고 끄는 화면을 띄우지 않는다
                    delay(SCREEN_WAIT_MS)
                    if (!TripStatusHolder.uiVisible) { RingActivity.openOverApps(this@TripService); wakeScreen() }
                }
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
    private fun acknowledge() {
        val r = TripStatusHolder.ringing.value
        stopRinging()
        if (r == null) return
        log?.add("알람 끔")
        if (r.stopIndex == trip?.plan?.stops?.lastIndex) finalAcked = true
        getSystemService(NotificationManager::class.java).cancel(TripNotifications.ALERT_ID)
        if (engine != null) tick(force = true)
    }

    /** 볼륨 버튼이나 시간 초과로 소리만 멈췄다. 알림과 끄는 화면은 사용자가 밀어서 닫을 때까지 남긴다. */
    private fun mute() {
        repostJob?.cancel(); repostJob = null
        val r = TripStatusHolder.ringing.value ?: return
        log?.add("알람 소리 멈춤(볼륨 버튼·시간 초과)")
        TripStatusHolder.publishRinging(r.copy(muted = true))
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
        startRinging(t.plan, Ringing(t.plan.stops.lastIndex, title, text), AlertPlayer.RING_MAX_MS)
    }

    private fun updateNotification(plan: TripPlan, p: TripProgress, now: Long, force: Boolean) {
        val ringing = TripStatusHolder.ringing.value?.takeIf { !it.muted }
        val key = listOf(TripFormat.headline(plan, p), TripFormat.chip(plan, p), (p.fraction * 100).toInt(), TripFormat.detail(plan, p, now), ringing?.title).joinToString("|")
        if (!force && key == lastNotificationKey) return
        lastNotificationKey = key
        getSystemService(NotificationManager::class.java)
            .notify(TripNotifications.PROGRESS_ID, TripNotifications.progress(this, plan, p, now, ringing))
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
        val auto = trip?.auto
        // 울렸거나 사용자가 껐으면 오늘 그 알림은 끝. 머물러서 끈 것이면 다시 기다린다
        val done = auto?.key?.takeIf { reason == EndReason.MANUAL || trip?.arrivedAtMs != null || trip?.reachedAtMs != null }
        app.activeTrips.clear()
        TripStatusHolder.publish(null)
        engine = null; trip = null
        getSystemService(NotificationManager::class.java).apply { cancel(TripNotifications.PROGRESS_ID); cancel(TripNotifications.EARLY_ID); cancel(TripNotifications.ALERT_ID) }
        if (auto?.waiting == true) {
            // 눌러서 켠 날은 다음 알림까지 이어서 기다린다(서비스를 내리면 다시 켤 수 없다)
            lifecycleScope.launch { done?.let { app.prefs.markAlarmDone(it) }; startWatch() }
            return
        }
        finishAuto(done)
    }

    private fun fail(message: String) {
        getSystemService(NotificationManager::class.java)
            .notify(TripNotifications.ERROR_ID, TripNotifications.error(this, message))
        stopSelf()
    }

    private fun stopIfIdle(): Int { if (engine == null) stopSelf(); return START_NOT_STICKY }

    override fun onDestroy() {
        clearWatch()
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
        const val ACTION_WATCH = "com.gonnaerim.app.WATCH"
        const val ACTION_LEAVE = "com.gonnaerim.app.LEAVE"
        const val EXTRA_LAT = "lat"
        const val EXTRA_LON = "lon"
        const val WATCH_CHECK_MS = 10 * 60_000L
        const val WATCH_INTERVAL_MS = 60_000L
        const val STALE_FIX_MS = 3 * 60_000L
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
        /** 끄는 화면이 뜨기를 기다리는 시간 */
        const val SCREEN_WAIT_MS = 1_500L
        const val MAX_TRIP_MS = 4 * 60 * 60_000L

        /** 이동 시작: 화면이 보이는 상태에서 호출해야 한다(위치 FGS 시작 조건). */
        fun start(context: Context, plan: TripPlan, auto: AutoTrip? = null) {
            val app = context.applicationContext as GonnaerimApp
            val now = System.currentTimeMillis()
            val trip = ActiveTrip(plan, EngineState(startMs = now, auto = auto != null), auto = auto)
            app.activeTrips.save(trip)
            TripStatusHolder.publish(TripStatusHolder.snapshot(trip, now))
            ContextCompat.startForegroundService(context, Intent(context, TripService::class.java))
        }

        /** 앱 화면이 보일 때 호출: 진행 중 이동이 있으면 서비스를 foreground에서 다시 올린다(시스템 재시작 후 위치 복구). */
        fun refreshIfActive(context: Context) {
            val app = context.applicationContext as GonnaerimApp
            // 권한 없이 올리면 startForeground를 부르지 못해 앱이 죽는다
            if (app.activeTrips.load() == null || !context.hasLocationPermission()) return
            runCatching {
                ContextCompat.startForegroundService(context, Intent(context, TripService::class.java).setAction(ACTION_REFRESH))
            }.onFailure { Log.w(TAG, "refresh failed", it) }
        }

        /** 집이나 회사를 벗어났다: 따라가기 시작한다. 시스템이 막으면 예외를 던진다. */
        fun leave(context: Context, at: GeoPoint?) = ContextCompat.startForegroundService(context, Intent(context, TripService::class.java).setAction(ACTION_LEAVE)
            .apply { at?.let { putExtra(EXTRA_LAT, it.lat); putExtra(EXTRA_LON, it.lon) } })

        /** 나서기를 기다린다(사용자가 눌렀거나 앱 화면이 보일 때). */
        fun watch(context: Context) = ContextCompat.startForegroundService(context, Intent(context, TripService::class.java).setAction(ACTION_WATCH))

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
