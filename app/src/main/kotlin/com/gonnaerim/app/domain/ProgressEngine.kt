package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable
import kotlin.math.max

data class LocationFix(
    val point: GeoPoint,
    val accuracyM: Float,
    val timeMs: Long,
    val speedMps: Float? = null,
)

enum class Confidence {
    /** 최근 위치 신호 기반 */
    GPS,
    /** 위치 신호가 없어 예상 소요 시간으로 추정 */
    ESTIMATED,
    /** 아직 위치를 받지 못함(지점 모드) */
    WAITING,
}

data class TripProgress(
    val alongMeters: Double,
    val fraction: Double,
    val remainingMeters: Double,
    val remainingSeconds: Double,
    /** 이미 도착했거나 지나간 마지막 지점 인덱스 */
    val passedIndex: Int,
    val stopsRemaining: Int,
    val confidence: Confidence,
    val lastFixAgeMs: Long?,
    val arrived: Boolean,
    /** 이동 시작 직후 아직 위치를 한 번도 받지 못한 상태(표시용) */
    val awaitingFirstFix: Boolean = false,
)

/** 프로세스가 재시작돼도 이어갈 수 있도록 직렬화 가능한 엔진 상태. */
@Serializable
data class EngineState(
    val startMs: Long,
    val anchorAlong: Double = 0.0,
    val anchorTimeMs: Long = startMs,
    val anchorFromFix: Boolean = false,
    val lastGoodFixMs: Long? = null,
    val lastFixLat: Double? = null,
    val lastFixLon: Double? = null,
    val lastAccuracyM: Float? = null,
    val speedEmaMps: Double? = null,
    /** 실측 위치가 마지막으로 '앞으로 나아간' 지점과 시각. 같은 자리만 반복 보고될 때(지하 등) 추정 전환에 쓴다. */
    val lastAdvanceAlong: Double? = null,
    val lastAdvanceMs: Long? = null,
)

/**
 * 위치 신호와 시간 경과로 이동 진행 상황을 계산한다. Android 의존성이 없어 단위 테스트가 가능하다.
 *
 * - 지하철: 위치 신호가 있으면 역 사이 선분에 투영하고, 끊기면 마지막 기준점에서 예상 소요 시간으로 추정한다.
 * - 지점(버스 등): 목적지까지 직선 거리 기준. 추정은 하지 않고 마지막 위치를 유지한다.
 */
class ProgressEngine(val plan: TripPlan, initial: EngineState) {
    var state: EngineState = initial
        private set

    private val isSubway = plan.mode == TripMode.SUBWAY
    private val maxAccuracy = if (isSubway) SUBWAY_MAX_ACCURACY_M else POINT_MAX_ACCURACY_M

    /** @return 위치가 반영되었으면 true, 필터링으로 버렸으면 false */
    fun onFix(fix: LocationFix): Boolean {
        if (fix.accuracyM > maxAccuracy) return false
        val s = state
        val prevPoint = if (s.lastFixLat != null && s.lastFixLon != null) GeoPoint(s.lastFixLat, s.lastFixLon) else null
        var observedSpeed: Double? = null
        if (prevPoint != null && s.lastGoodFixMs != null) {
            if (fix.timeMs <= s.lastGoodFixMs) return false
            // 같은 좌표가 반복 보고되는 동안(지하 등)에는 시계를 리셋하지 않는다: 마지막으로 실제 이동한 시각 기준.
            val since = minOf(s.lastGoodFixMs, s.lastAdvanceMs ?: s.lastGoodFixMs)
            val dt = (fix.timeMs - since) / 1000.0
            val d = distanceMeters(prevPoint, fix.point)
            observedSpeed = d / dt
            // 위치 튐: 오차 범위를 넘어선 비현실적 속도
            if (d > fix.accuracyM + (s.lastAccuracyM ?: 0f) && observedSpeed > MAX_PLAUSIBLE_SPEED_MPS) return false
        }

        val candidate = if (isSubway) projectAlong(fix.point) ?: return false else pointAlong(fix.point)
        val along = when {
            !isSubway -> candidate
            // 직전 기준점이 실측이면 소폭 역행은 오차로 보고 무시
            s.anchorFromFix && candidate < s.anchorAlong -> if (s.anchorAlong - candidate > BACKTRACK_TOLERANCE_M) return false else s.anchorAlong
            // 직전이 추정이면 실측으로 교정(뒤로 가도 허용)
            else -> candidate
        }
        val speed = (fix.speedMps?.toDouble()?.takeIf { it > 0 } ?: observedSpeed)
        val ema = when {
            speed == null -> s.speedEmaMps
            s.speedEmaMps == null -> speed
            else -> s.speedEmaMps * 0.7 + speed * 0.3
        }
        val baseline = s.lastAdvanceAlong
        val advanced = baseline != null && along - baseline >= ADVANCE_M
        state = s.copy(
            lastAdvanceAlong = if (baseline == null || advanced) along else baseline,
            lastAdvanceMs = if (advanced) fix.timeMs else s.lastAdvanceMs,
            anchorAlong = along,
            anchorTimeMs = fix.timeMs,
            anchorFromFix = true,
            lastGoodFixMs = fix.timeMs,
            lastFixLat = fix.point.lat,
            lastFixLon = fix.point.lon,
            lastAccuracyM = fix.accuracyM,
            speedEmaMps = ema,
        )
        return true
    }

    /** 사용자가 "지금 여기"라고 알려준 지점으로 기준점을 옮긴다. */
    fun anchorAtStop(index: Int, nowMs: Long) {
        val i = index.coerceIn(0, plan.stops.lastIndex)
        state = state.copy(anchorAlong = plan.stops[i].cumMeters, anchorTimeMs = nowMs, anchorFromFix = false)
    }

    fun progressAt(nowMs: Long): TripProgress {
        val s = state
        val fixAge = s.lastGoodFixMs?.let { nowMs - it }
        val fresh = fixAge != null && fixAge <= FRESH_FIX_MS
        val total = plan.totalMeters
        val stuckAlong = stuckEstimate(nowMs)
        val (along, confidence) = when {
            fresh && stuckAlong != null && stuckAlong > s.anchorAlong -> stuckAlong to Confidence.ESTIMATED
            fresh -> s.anchorAlong to Confidence.GPS
            isSubway -> {
                val t0 = timeAtAlong(s.anchorAlong)
                val t = t0 + (nowMs - s.anchorTimeMs) / 1000.0
                alongAtTime(t) to Confidence.ESTIMATED
            }
            s.lastGoodFixMs == null -> 0.0 to Confidence.WAITING
            else -> s.anchorAlong to Confidence.GPS
        }
        val clamped = along.coerceIn(0.0, total)
        val remaining = total - clamped
        val remainingSeconds = if (isSubway) {
            max(0.0, plan.totalSeconds - timeAtAlong(clamped))
        } else {
            remaining / max(s.speedEmaMps ?: TripPlan.POINT_MODE_DEFAULT_SPEED_MPS, MIN_ETA_SPEED_MPS)
        }
        val passed = plan.stops.indexOfLast { it.cumMeters <= clamped + AT_STOP_RADIUS_M }.coerceAtLeast(0)
        val arrivalRadius = if (isSubway) AT_STOP_RADIUS_M else POINT_ARRIVAL_RADIUS_M
        return TripProgress(
            alongMeters = clamped,
            fraction = if (total <= 0) 1.0 else clamped / total,
            remainingMeters = remaining,
            remainingSeconds = remainingSeconds,
            passedIndex = passed,
            stopsRemaining = plan.stops.lastIndex - passed,
            confidence = confidence,
            lastFixAgeMs = fixAge,
            arrived = remaining <= arrivalRadius,
            awaitingFirstFix = s.lastGoodFixMs == null && nowMs - s.startMs < FRESH_FIX_MS,
        )
    }

    /** 경로상 지점 i까지 남은 예상 시간(초). */
    fun secondsUntil(index: Int, progress: TripProgress): Double =
        if (isSubway) plan.stops[index].cumSeconds - timeAtAlong(progress.alongMeters)
        else progress.remainingSeconds

    /**
     * 지하철에서 위치가 계속 들어오지만 한동안 앞으로 나아가지 않는 경우(같은 좌표 반복, 지하 네트워크 위치 등).
     * 이미 움직이는 것을 본 적이 있을 때만, 마지막으로 나아간 지점부터 예상 시간으로 추정한다. 늦은 알림 방지 목적.
     */
    private fun stuckEstimate(nowMs: Long): Double? {
        if (!isSubway) return null
        val s = state
        val advAlong = s.lastAdvanceAlong ?: return null
        val advMs = s.lastAdvanceMs ?: return null
        if (nowMs - advMs <= STUCK_MS) return null
        return alongAtTime(timeAtAlong(advAlong) + (nowMs - advMs) / 1000.0)
    }

    private fun pointAlong(p: GeoPoint): Double {
        val remaining = distanceMeters(p, plan.destination.point)
        return (plan.totalMeters - remaining).coerceIn(0.0, plan.totalMeters)
    }

    /** 현재 기준점 근처 구간부터 앞쪽 구간에만 투영한다(반대 방향 오인 방지). */
    private fun projectAlong(p: GeoPoint): Double? {
        val stops = plan.stops
        val startSeg = (stops.indexOfLast { it.cumMeters <= state.anchorAlong } - 1).coerceAtLeast(0)
        var best: Pair<Double, Double>? = null // along, crossDistance
        for (i in startSeg until stops.lastIndex) {
            val a = stops[i]; val b = stops[i + 1]
            val segLen = b.cumMeters - a.cumMeters
            if (segLen <= 0) continue
            val (t, cross) = projectOntoSegment(p, a.point, b.point)
            if (best == null || cross < best.second) best = (a.cumMeters + t * segLen) to cross
        }
        val b = best ?: return null
        return if (b.second > OFF_ROUTE_M) null else b.first
    }

    private fun timeAtAlong(along: Double): Double = interpolate(along, { it.cumMeters }, { it.cumSeconds })
    private fun alongAtTime(t: Double): Double = interpolate(t, { it.cumSeconds }, { it.cumMeters })

    private inline fun interpolate(x: Double, xs: (TripStop) -> Double, ys: (TripStop) -> Double): Double {
        val stops = plan.stops
        if (x <= xs(stops.first())) return ys(stops.first())
        for (i in 0 until stops.lastIndex) {
            val x0 = xs(stops[i]); val x1 = xs(stops[i + 1])
            if (x <= x1) {
                if (x1 == x0) return ys(stops[i + 1])
                val r = (x - x0) / (x1 - x0)
                return ys(stops[i]) + r * (ys(stops[i + 1]) - ys(stops[i]))
            }
        }
        return ys(stops.last())
    }

    companion object {
        const val FRESH_FIX_MS = 60_000L
        const val SUBWAY_MAX_ACCURACY_M = 300f
        const val POINT_MAX_ACCURACY_M = 150f
        const val MAX_PLAUSIBLE_SPEED_MPS = 50.0
        const val BACKTRACK_TOLERANCE_M = 400.0
        const val OFF_ROUTE_M = 1_500.0
        const val AT_STOP_RADIUS_M = 150.0
        const val POINT_ARRIVAL_RADIUS_M = 150.0
        const val MIN_ETA_SPEED_MPS = 3.0
        const val ADVANCE_M = 80.0
        const val STUCK_MS = 90_000L
    }
}
