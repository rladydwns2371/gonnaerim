package com.gonnaerim.app.domain

enum class AlertType {
    /** 미리 알림: 짧은 진동. 놓쳐도 된다 */
    PREPARE,
    /** 내릴 때 알림: 끌 때까지 울린다 */
    ARRIVE,
}

data class AlertEvent(
    val stopIndex: Int, val type: AlertType, val stop: TripStop, val isFinal: Boolean,
    /** 위치가 아니라 시간 추정으로 울렸는지 → 문구를 단정하지 않고, 실제 위치가 잡히면 다시 울릴 수 있다 */
    val estimated: Boolean = false,
) {
    val key: String get() = key(stopIndex, type)

    companion object {
        fun key(index: Int, type: AlertType) = "$index:${type.name}"
        internal fun estimatedKey(index: Int) = "$index:EST"
        internal fun reachedKey(index: Int) = "$index:REACHED"
    }
}

/**
 * 알림 시점을 결정한다(기준 비교는 docs/FIELD_FEEDBACK_1.md 3.2).
 *
 * - 노선 구간: **역 순서**가 기준. 미리 알림은 N역 전, 내릴 때 알림은 앞 역을 떠난 직후(문이 열리기 약 1분 전).
 * - 좌표 구간(버스 등): **남은 거리**가 기준. 예상 시간은 신호 대기·정차마다 출렁여 쓰지 않는다.
 *   내릴 때 알림 거리는 속도에 맞춰 넓힌다(빠를수록 멀리서).
 * - 위치가 끊기면 예상 시간에 불확실한 만큼 여유를 더해 울리고, 추정이라고 알린다.
 *   나중에 실제 위치로 아직 멀다는 게 확인되면 [rearm]이 다시 울릴 수 있게 되돌린다.
 */
object AlertPolicy {
    const val RAIL_FINAL_MIN_M = 500.0
    const val RAIL_FINAL_MAX_M = 900.0
    const val RAIL_FINAL_SECONDS = 60.0
    const val RAIL_FINAL_SECONDS_ROOMY = 120.0
    const val FREE_FINAL_MIN_M = 400.0
    const val FREE_FINAL_MAX_M = 1_000.0
    const val FREE_FINAL_SECONDS = 75.0
    const val ROOMY_FACTOR = 1.6
    /** 버스에서 "아직이에요"를 누르면 이만큼 뒤에 다시 울리도록 되돌린다 */
    const val POSTPONE_SECONDS = 180.0
    /** 이 거리만큼 더 멀리 있다는 게 확인되면 잘못 울린 알림으로 보고 되돌린다 */
    const val REARM_MARGIN_M = 700.0

    /** 같은 틱에 여러 알림이 나오면 하나만 울린다: '내리세요'가 '미리'보다, 뒤 지점이 앞 지점보다 우선. */
    fun mostUrgent(events: List<AlertEvent>): AlertEvent =
        events.maxBy { (if (it.type == AlertType.ARRIVE) 10_000 else 0) + it.stopIndex }

    fun evaluate(engine: ProgressEngine, progress: TripProgress, fired: Set<String>): List<AlertEvent> {
        val plan = engine.plan
        val out = mutableListOf<AlertEvent>()
        val estimated = progress.confidence == Confidence.ESTIMATED || progress.deadReckoned
        for (k in plan.alertStopIndices) {
            if (k <= 0) continue
            val stop = plan.stops[k]
            val isFinal = k == plan.stops.lastIndex
            // 이미 한참 지나간 지점은 늦은 알림으로 혼란을 주지 않도록 건너뛴다(목적지는 예외)
            if (!isFinal && progress.passedIndex > k) continue
            // 저절로 켜진 이동에서 탄 것을 확인하지 못했으면 크게 울리지 않는다(역 근처에서 신호만 끊긴 것일 수 있다)
            val unsure = engine.state.auto && !engine.state.departed
            val due = shouldArrive(engine, progress, k)
            val arrive = due && !unsure
            val prepare = due || shouldPrepare(engine, progress, k)
            val arriveKey = AlertEvent.key(k, AlertType.ARRIVE)
            val prepareKey = AlertEvent.key(k, AlertType.PREPARE)
            when {
                arrive && arriveKey !in fired -> out += AlertEvent(k, AlertType.ARRIVE, stop, isFinal, estimated)
                prepare && prepareKey !in fired && arriveKey !in fired -> out += AlertEvent(k, AlertType.PREPARE, stop, isFinal, estimated)
            }
        }
        return out
    }

    /** 이벤트를 기록할 때 함께 막아야 하는 키(내릴 때 알림이 울렸으면 미리 알림은 더 이상 필요 없다). */
    fun keysToRecord(event: AlertEvent): List<String> = when (event.type) {
        AlertType.ARRIVE -> listOf(event.key, AlertEvent.key(event.stopIndex, AlertType.PREPARE)) +
            if (event.estimated) listOf(AlertEvent.estimatedKey(event.stopIndex)) else emptyList()
        AlertType.PREPARE -> listOf(event.key)
    }

    /**
     * 실제 위치를 보고 알림 기록을 고친다.
     * 추정으로 너무 일찍 울렸거나 목적지 옆을 스쳐 지나간 경우, 아직 도착하지 않았고 멀리 있다는 게 확인되면 기록을 지워 제때 다시 울리게 한다.
     */
    fun rearm(engine: ProgressEngine, p: TripProgress, fired: Set<String>): Set<String> {
        if (p.confidence != Confidence.GPS || p.deadReckoned) return fired
        val plan = engine.plan
        var out = fired
        for (k in plan.alertStopIndices) {
            val arriveKey = AlertEvent.key(k, AlertType.ARRIVE)
            if (k <= 0 || arriveKey !in out || AlertEvent.reachedKey(k) in out) continue
            val left = plan.stops[k].cumMeters - p.alongMeters
            val free = plan.segmentIsFree(k - 1)
            when {
                left <= ProgressEngine.AT_STOP_RADIUS_M -> out = out + AlertEvent.reachedKey(k)
                (free || AlertEvent.estimatedKey(k) in out) && left > finalMeters(engine, k) + REARM_MARGIN_M ->
                    out = out - arriveKey - AlertEvent.estimatedKey(k)
            }
        }
        return out
    }

    /** 사용자가 "아직이에요"라고 한 내릴 때 알림을 다시 울릴 수 있게 되돌린다. */
    fun undoFinal(stopIndex: Int, fired: Set<String>): Set<String> =
        fired - AlertEvent.key(stopIndex, AlertType.ARRIVE) - AlertEvent.estimatedKey(stopIndex)

    /** "아직이에요": 추정 위치를 되돌린다. 노선 구간은 한 역 전으로, 좌표 구간은 약 [POSTPONE_SECONDS] 앞으로. */
    fun postpone(engine: ProgressEngine, stopIndex: Int, nowMs: Long) {
        if (engine.plan.segmentIsFree(stopIndex - 1))
            engine.holdBack(stopIndex, finalMeters(engine, stopIndex) + engine.freePace(stopIndex - 1) * POSTPONE_SECONDS, nowMs)
        else engine.anchorAtStop(stopIndex - 1, nowMs)
    }

    /** 좌표 구간을 추정으로 갈 때, 불확실한 시간만큼 앞당길 거리. */
    private fun freeLead(engine: ProgressEngine, p: TripProgress, k: Int): Double =
        if (p.confidence == Confidence.ESTIMATED) engine.freePace(k - 1) * p.uncertaintySeconds else 0.0

    fun reached(stopIndex: Int, fired: Set<String>): Boolean = AlertEvent.reachedKey(stopIndex) in fired

    /** 지점 k의 내릴 때 알림이 울리는 남은 거리(m). */
    fun finalMeters(engine: ProgressEngine, k: Int): Double {
        val plan = engine.plan
        val len = plan.stops[k].cumMeters - plan.stops[k - 1].cumMeters
        val roomy = plan.alerts.roomy
        return if (plan.segmentIsFree(k - 1)) {
            val speed = engine.state.speedEmaMps ?: TripPlan.POINT_MODE_DEFAULT_SPEED_MPS
            val r = (speed * FREE_FINAL_SECONDS).coerceIn(FREE_FINAL_MIN_M, FREE_FINAL_MAX_M) * (if (roomy) ROOMY_FACTOR else 1.0)
            // 아주 짧은 구간은 타자마자 울리지 않게 한다
            minOf(r, len * 0.6)
        } else if (roomy) maxOf(RAIL_FINAL_MAX_M, len + ProgressEngine.AT_STOP_RADIUS_M)
        else (len * 0.85).coerceIn(RAIL_FINAL_MIN_M, RAIL_FINAL_MAX_M)
    }

    // 지점 k로 들어가는 구간의 종류(노선/좌표)에 따라 기준이 다르다.
    private fun shouldPrepare(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        val n = plan.alerts.earlyStops
        if (n <= 0) return false
        return if (plan.segmentIsFree(k - 1)) {
            // 그 구간을 지나고 있을 때만(앞 구간에서 직선거리만 가까워 미리 울리는 것 방지). 짧은 구간은 내릴 때 알림만.
            val legMeters = plan.stops[k].cumMeters - plan.stops[k - 1].cumMeters
            legMeters > plan.alerts.earlyMeters * 1.3 && p.segment >= k - 1 && p.confidence != Confidence.WAITING &&
                plan.stops[k].cumMeters - p.alongMeters <= plan.alerts.earlyMeters + freeLead(engine, p, k)
        } else {
            // 타자마자 '곧 내려요'가 울리면 소음이다: 구간이 N역 이하면 내릴 때 알림만 준다
            val legStart = maxOf(plan.alertStopIndices.lastOrNull { it < k } ?: 0, plan.railRun(k - 1).first)
            if (k - legStart <= n || p.segment < legStart) return false
            if (k - p.passedIndex <= n) return true
            // 추정 상태에서는 역 판정이 늦을 수 있으므로 불확실한 만큼 앞당긴다
            val lead = plan.stops[k].cumSeconds - plan.stops[k - n].cumSeconds
            p.confidence == Confidence.ESTIMATED && engine.secondsUntil(k, p) <= lead + p.uncertaintySeconds
        }
    }

    private fun shouldArrive(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        val left = plan.stops[k].cumMeters - p.alongMeters
        return if (plan.segmentIsFree(k - 1)) {
            val slack = minOf(engine.state.lastAccuracyM?.toDouble() ?: 0.0, 100.0)
            p.segment >= k - 1 && p.confidence != Confidence.WAITING && left - slack <= finalMeters(engine, k) + freeLead(engine, p, k)
        } else {
            if (p.beforeDeparture || p.segment < plan.railRun(k - 1).first) return false
            val seconds = if (plan.alerts.roomy) RAIL_FINAL_SECONDS_ROOMY else RAIL_FINAL_SECONDS
            if (p.confidence == Confidence.ESTIMATED) engine.secondsUntil(k, p) <= seconds + p.uncertaintySeconds
            else left <= finalMeters(engine, k) || engine.secondsUntil(k, p) <= seconds
        }
    }
}

/**
 * 내릴 곳을 지나쳐 계속 이동 중인지 본다. 목적지 가까이(500m) 왔다가 차량 속도로 600m 이상 멀어지면 지나친 것으로 판단.
 * 두 번 연속 확인될 때만 알린다(위치 튐 방지).
 */
class OvershootDetector(private val destination: GeoPoint) {
    private var closest = Double.MAX_VALUE
    private var last: LocationFix? = null
    private var hits = 0

    fun onFix(fix: LocationFix): Boolean {
        if (fix.accuracyM > 150f) return false
        val d = distanceMeters(fix.point, destination)
        val prev = last
        last = fix
        if (d < closest) { closest = d; hits = 0; return false }
        val speed = fix.speedMps?.toDouble()
            ?: prev?.takeIf { fix.timeMs > it.timeMs }?.let { distanceMeters(it.point, fix.point) * 1000 / (fix.timeMs - it.timeMs) } ?: 0.0
        if (closest <= 500 && d - closest >= 600 && speed in 6.0..60.0) hits++ else hits = 0
        return hits == 2
    }
}
