package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable
import kotlin.math.exp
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
    /** 지금 지나고 있는 구간 인덱스와 그 구간이 좌표 구간(버스·도보)인지 */
    val segment: Int = 0,
    val onFreeLeg: Boolean = false,
    /** 다음에 내리거나 갈아탈 지점(환승·목적지)과 그곳까지 남은 거리·시간 */
    val legTargetIndex: Int = 0,
    val legTargetMeters: Double = remainingMeters,
    val legTargetSeconds: Double = remainingSeconds,
    /** 첫 열차를 아직 타지 않은 것으로 보는 상태(역으로 가는 중이거나 승강장에서 기다리는 중) */
    val beforeDeparture: Boolean = false,
    /** 추정의 불확실한 정도(초). 알림을 그만큼 앞당기고, 화면에는 범위로 보여준다. */
    val uncertaintySeconds: Double = 0.0,
    /** 위치가 잠깐 끊겨 달리던 대로 이어 본 값인지. 화면은 그대로 두되, 알림 문구는 단정하지 않는다. */
    val deadReckoned: Boolean = false,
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
    /** 첫 열차가 출발한 것을 확인했는지(실제 이동 또는 사용자가 "방금 탔어요") */
    val departed: Boolean = false,
    /** 기준점보다 뒤쪽 위치가 연달아 들어온 횟수. 계속되면 기준점이 틀린 것으로 본다. */
    val backwardFixes: Int = 0,
    /** 마지막으로 받은 부정확한 위치(기지국 등). 같은 값이 반복되면 새 정보가 아니다. */
    val lastCoarseLat: Double? = null,
    val lastCoarseLon: Double? = null,
    /** 위치 튐으로 보고 버린 마지막 위치와, 버린 위치들이 서로 이어진 횟수. */
    val jumpLat: Double? = null,
    val jumpLon: Double? = null,
    val jumpMs: Long? = null,
    val jumpMoves: Int = 0,
    /** 지금 좌표 구간에서 차를 타고 움직이는 것을 본 적이 있는지. 없으면 신호가 끊겨도 앞으로 간다고 보지 않는다. */
    val ridingFree: Boolean = false,
    /** 좌표 구간의 끝에 가까워지는 평균 속도(최근 몇 분, 정차·우회 포함). 신호가 끊겼을 때 추정에 쓴다. */
    val freePaceMps: Double? = null,
    /** 저절로 켜진 이동인지. 사용자가 "출발"을 누른 것이 아니라서, 역에서 먼 곳에서 끊기면 열차를 탔다고 보지 않는다. */
    val auto: Boolean = false,
)

/**
 * 위치 신호와 시간 경과로 이동 진행 상황을 계산한다. Android 의존성이 없어 단위 테스트가 가능하다.
 * 판단은 지금 지나는 구간의 종류에 따라 달라진다.
 *
 * - 노선 구간(지하철): 위치 신호가 있으면 역 사이 선분에 투영하고, 끊기면 마지막 기준점에서 예상 소요 시간으로 추정한다.
 *   첫 역에서 신호가 끊기면 승강장까지 걷고 기다리는 시간을 더한다(기다리는 동안 열차가 달린다고 보지 않는다).
 *   지하의 부정확한 위치(기지국·와이파이)는 추정이 그 범위를 벗어났을 때만 범위 안으로 끌어오는 데 쓴다.
 * - 좌표 구간(버스·도보 등): 구간 끝 지점까지 직선 거리 기준. 차를 타고 움직이던 중에 끊기면 최근 평균 속도로 추정한다.
 *   움직이는 것을 본 적이 없으면(타기 전) 마지막 위치에서 기다린다.
 *   단, 다음이 지하철이고 마지막 위치가 역 근처였다면 지하로 들어갔다고 보고 시간 추정으로 넘어간다.
 */
class ProgressEngine(val plan: TripPlan, initial: EngineState) {
    var state: EngineState = initial
        private set

    private val stops = plan.stops

    /** @return 위치가 반영되었으면 true, 필터링으로 버렸으면 false */
    fun onFix(fix: LocationFix): Boolean {
        skipToRail(fix)
        val s = state
        val seg = plan.segmentAt(s.anchorAlong)
        val free = plan.segmentIsFree(seg)
        if (fix.accuracyM > (if (free) POINT_MAX_ACCURACY_M else SUBWAY_MAX_ACCURACY_M)) return onCoarseFix(fix, seg)
        val prevPoint = if (s.lastFixLat != null && s.lastFixLon != null) GeoPoint(s.lastFixLat, s.lastFixLon) else null
        var observedSpeed: Double? = null
        var movedBeyondError = false
        if (prevPoint != null && s.lastGoodFixMs != null) {
            if (fix.timeMs <= s.lastGoodFixMs) return false
            // 같은 좌표가 반복 보고되는 동안(지하 등)에는 시계를 리셋하지 않는다: 마지막으로 실제 이동한 시각 기준.
            if (!free && s.anchorFromFix && prevPoint == fix.point) {
                // 완전히 같은 좌표는 새 위치가 아니라 마지막 값의 반복이다: 받은 시각만 남기고 기준점은 그대로 둔다
                state = s.copy(lastGoodFixMs = fix.timeMs)
                return true
            }
            val since = minOf(s.lastGoodFixMs, s.lastAdvanceMs ?: s.lastGoodFixMs, if (s.anchorFromFix) s.anchorTimeMs else s.lastGoodFixMs)
            val dt = (fix.timeMs - since) / 1000.0
            val d = distanceMeters(prevPoint, fix.point)
            observedSpeed = d / dt
            // 위치 튐: 오차 범위를 넘어선 비현실적 속도
            movedBeyondError = d > fix.accuracyM + (s.lastAccuracyM ?: 0f)
            if (movedBeyondError && observedSpeed > MAX_PLAUSIBLE_SPEED_MPS) {
                val moves = jumpMoves(s, fix)
                if (moves < JUMP_ACCEPT_MOVES) {
                    state = s.copy(jumpLat = fix.point.lat, jumpLon = fix.point.lon, jumpMs = fix.timeMs, jumpMoves = moves)
                    return false
                }
                // 버린 위치들이 서로 자연스럽게 이어지면 그쪽이 진짜다. 계산할 수 없는 속도는 쓰지 않는다
                observedSpeed = null
            }
        }

        val along = if (free) freeAlong(seg, fix.point) else {
            val candidate = projectAlong(fix.point, seg) ?: return false
            val a = when {
                // 출발 전에는 역으로 걸어가는 중이라 앞뒤로 움직일 수 있다
                beforeDeparture(seg) -> candidate
                // 직전 기준점이 실측이면 소폭 역행은 오차로 보고 무시. 큰 역행이 계속되면 기준점이 틀린 것이므로 따라간다.
                s.anchorFromFix && candidate < s.anchorAlong ->
                    if (s.anchorAlong - candidate <= BACKTRACK_TOLERANCE_M) s.anchorAlong
                    else if (s.backwardFixes + 1 >= BACKWARD_ACCEPT_COUNT) candidate
                    else { state = s.copy(backwardFixes = s.backwardFixes + 1); return false }
                // 직전이 추정이면 실측으로 교정(뒤로 가도 허용)
                else -> candidate
            }
            handoffFromRail(seg, a)
        }
        // 기기가 멈췄다고(0에 가깝게) 보고해도 오차를 넘게 움직였으면 실제 이동량을 믿는다
        val reported = fix.speedMps?.toDouble()?.takeIf { it >= STILL_SPEED_MPS || (it > 0 && !movedBeyondError) }
        val speed = reported ?: observedSpeed
        // 이동 수단이 바뀌면(지하철→버스 등) 이전 속도는 버린다
        val modeChanged = plan.segmentIsFree(plan.segmentAt(along)) != free
        val ema = when {
            modeChanged -> null
            speed == null -> s.speedEmaMps
            s.speedEmaMps == null -> speed
            else -> s.speedEmaMps * 0.7 + speed * 0.3
        }
        // 좌표 구간이 새로 시작되면 '타고 있음'과 평균 속도도 새로 센다
        val sameFreeLeg = free && plan.segmentAt(along) == seg
        val pace = if (!sameFreeLeg) null else if (prevPoint == null || s.lastGoodFixMs == null) s.freePaceMps else {
            val end = stops[seg + 1].point
            val dt = (fix.timeMs - s.lastGoodFixMs) / 1000.0
            val closing = (distanceMeters(prevPoint, end) - distanceMeters(fix.point, end)) / dt
            val old = s.freePaceMps ?: floorPace(seg)
            old + (closing.coerceIn(-MAX_PLAUSIBLE_SPEED_MPS, MAX_PLAUSIBLE_SPEED_MPS) - old) * (1 - exp(-dt / PACE_WINDOW_S))
        }
        val jumpedBack = !free && s.lastAdvanceAlong != null && s.lastAdvanceAlong - along > BACKTRACK_TOLERANCE_M
        val baseline = if (jumpedBack) null else s.lastAdvanceAlong
        val departed = s.departed || free || (along >= DEPART_M && (speed ?: 0.0) >= DEPART_SPEED_MPS) ||
            (along >= AT_STOP_RADIUS_M && (speed ?: 0.0) >= 2 * DEPART_SPEED_MPS) || along >= stops[1].cumMeters - AT_STOP_RADIUS_M ||
            // 이미 열차를 타고 가다가 앱을 켠 경우: 첫 역 근처라도 열차 속도면 기다리는 중이 아니다
            (ema ?: 0.0) >= RIDING_SPEED_MPS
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
            departed = departed,
            backwardFixes = 0,
            ridingFree = sameFreeLeg && (s.ridingFree || (ema ?: 0.0) >= RIDING_FREE_MPS),
            freePaceMps = pace,
            jumpLat = null, jumpLon = null, jumpMs = null, jumpMoves = 0,
        )
        return true
    }

    /**
     * 저절로 켜진 이동: 역까지 가는 구간인데 그 역에서 멀어지면서 노선을 따라가고 있으면 이미 열차를 탄 것이다.
     * 역 지점을 지나는 것이 잡히지 않아도(지하 역) 지하철 구간으로 넘어간다.
     */
    private fun skipToRail(fix: LocationFix) {
        val s = state
        val seg = plan.segmentAt(s.anchorAlong)
        if (!s.auto || !plan.segmentIsFree(seg) || seg + 1 >= stops.lastIndex || plan.segmentIsFree(seg + 1) || fix.accuracyM > SUBWAY_MAX_ACCURACY_M) return
        if ((s.freePaceMps ?: 0.0) >= 0) return
        val run = plan.railRun(seg + 1)
        val (at, cross) = projectOnRun(fix.point, run.first, run.last) ?: return
        if (cross > ON_LINE_M || at - stops[run.first].cumMeters < COARSE_RIDING_M) return
        state = s.copy(anchorAlong = at, anchorTimeMs = fix.timeMs, anchorFromFix = false, departed = true, lastAdvanceAlong = at, lastAdvanceMs = fix.timeMs, ridingFree = false, freePaceMps = null)
    }

    /** 튐으로 버린 직전 위치에서 이 위치까지 실제로 이동한 것처럼 이어지면 이어진 횟수를 하나 늘린다. 같은 자리 반복은 세지 않는다. */
    private fun jumpMoves(s: EngineState, fix: LocationFix): Int {
        val prev = GeoPoint(s.jumpLat ?: return 0, s.jumpLon ?: return 0)
        val dt = (fix.timeMs - (s.jumpMs ?: return 0)) / 1000.0
        val d = distanceMeters(prev, fix.point)
        return when {
            dt <= 0 || d / dt > MAX_PLAUSIBLE_SPEED_MPS -> 0
            d <= fix.accuracyM -> s.jumpMoves
            else -> s.jumpMoves + 1
        }
    }

    /** 사용자가 "지금 여기"라고 알려준 지점으로 기준점을 옮긴다. */
    fun anchorAtStop(index: Int, nowMs: Long) {
        val i = index.coerceIn(0, stops.lastIndex)
        state = state.copy(
            anchorAlong = stops[i].cumMeters, anchorTimeMs = nowMs, anchorFromFix = false, departed = true,
            lastAdvanceAlong = stops[i].cumMeters, lastAdvanceMs = nowMs, backwardFixes = 0,
            ridingFree = false, freePaceMps = null,
        )
    }

    /** 좌표 구간에서 사용자가 아직 멀었다고 알려줬다: 구간 끝 [index]에서 [metersBefore] 앞에 있는 것으로 보고 다시 추정한다. */
    fun holdBack(index: Int, metersBefore: Double, nowMs: Long) {
        val along = maxOf(stops[index].cumMeters - metersBefore, stops[index - 1].cumMeters)
        state = state.copy(anchorAlong = along, anchorTimeMs = nowMs, anchorFromFix = false, ridingFree = true)
    }

    /** 첫 노선 구간에서 아직 열차가 출발하지 않은 것으로 보는 상태인지. 역에 있다는 위치 근거가 있을 때만 그렇게 본다. */
    private fun beforeDeparture(seg: Int): Boolean =
        !state.departed && state.lastFixLat != null && !plan.segmentIsFree(seg) && plan.railRun(seg).first == 0

    /** 부정확한 위치(지하, 신호가 끊긴 버스): 지금 추정이 오차 범위 밖일 때만 범위의 가까운 끝으로 옮긴다. */
    private fun onCoarseFix(fix: LocationFix, seg: Int): Boolean {
        val s = state
        if (fix.accuracyM > COARSE_MAX_ACCURACY_M) return false
        if (beforeDeparture(seg)) {
            // 저절로 켜진 이동: 부정확해도 노선을 따라 첫 역에서 확실히 멀어졌으면 탄 것으로 본다
            if (!s.auto) return false
            val run = plan.railRun(seg)
            val (at, cross) = projectOnRun(fix.point, run.first, run.last) ?: return false
            if (cross > fix.accuracyM + 500 || at - stops[run.first].cumMeters < fix.accuracyM + COARSE_RIDING_M) return false
            state = s.copy(departed = true, anchorAlong = at, anchorTimeMs = fix.timeMs, anchorFromFix = false,
                lastAdvanceAlong = at, lastAdvanceMs = fix.timeMs, lastCoarseLat = fix.point.lat, lastCoarseLon = fix.point.lon)
            return true
        }
        val free = plan.segmentIsFree(seg)
        // 버스는 추정 중일 때만 쓴다. 신호가 살아 있는 동안에는 정확한 위치가 우선이다
        if (free && (!s.ridingFree || s.lastGoodFixMs == null || fix.timeMs - s.lastGoodFixMs <= FRESH_FIX_MS)) return false
        if (s.lastGoodFixMs != null && fix.timeMs - s.lastGoodFixMs < COARSE_AFTER_MS) return false
        if (s.lastCoarseLat == fix.point.lat && s.lastCoarseLon == fix.point.lon) return false
        state = s.copy(lastCoarseLat = fix.point.lat, lastCoarseLon = fix.point.lon)
        val run = if (free) seg..seg else plan.railRun(seg)
        val (at, cross) = if (free) stops[seg + 1].cumMeters - distanceMeters(fix.point, stops[seg + 1].point) to 0.0
        else projectOnRun(fix.point, run.first, run.last) ?: return false
        if (cross > fix.accuracyM + 500) return false
        val now = progressAt(fix.timeMs).alongMeters
        val lo = at - fix.accuracyM
        val hi = at + fix.accuracyM
        val fixed = when {
            now < lo -> lo
            now > hi -> hi
            else -> return false
        }.coerceAtMost(stops[run.last + 1].cumMeters - AT_STOP_RADIUS_M - 1).coerceAtLeast(stops[run.first].cumMeters)
        state = state.copy(
            anchorAlong = fixed, anchorTimeMs = fix.timeMs, anchorFromFix = false,
            lastAdvanceAlong = fixed, lastAdvanceMs = fix.timeMs,
        )
        return true
    }

    fun progressAt(nowMs: Long): TripProgress {
        val s = state
        val fixAge = s.lastGoodFixMs?.let { nowMs - it }
        val fresh = fixAge != null && fixAge <= FRESH_FIX_MS
        val total = plan.totalMeters
        val anchorSeg = plan.segmentAt(s.anchorAlong)
        val anchorFree = plan.segmentIsFree(anchorSeg)
        val before = beforeDeparture(anchorSeg)
        val anchorAge = nowMs - s.anchorTimeMs
        val stuckAlong = if (anchorFree || before) null else stuckEstimate(nowMs, anchorSeg)
        // 출발 전: 신호가 끊겼거나(지하 진입) 역 앞에서 같은 좌표만 반복되면, 걷고 기다린 뒤 출발했다고 추정한다
        val waitMs = if (before) boardingWaitMs(s) else 0L
        val lostBefore = before && (!fresh || (anchorAge > FROZEN_MS && boardingDistance(s) <= NEAR_BOARDING_M))
        val (along, confidence) = when {
            before && !lostBefore -> s.anchorAlong to Confidence.GPS
            before && s.auto && boardingDistance(s) > AUTO_BOARDING_M -> s.anchorAlong to Confidence.WAITING
            before -> (if (anchorAge <= waitMs) stops[0].cumMeters else estimate(stops[0].cumMeters, s.anchorTimeMs + waitMs, nowMs, 0)) to Confidence.ESTIMATED
            // 마지막 위치 이후 잠깐은 달리던 대로 이어 본다. 신호가 끊긴 직후의 최대 1분이 알림을 늦추지 않게 한다.
            fresh && !anchorFree && anchorAge > FRESH_FIX_MS && stuckAlong == null -> estimate(s.anchorAlong, s.anchorTimeMs, nowMs, anchorSeg) to Confidence.ESTIMATED
            fresh && !anchorFree && anchorAge > DEAD_RECKON_MS && s.departed && stuckAlong == null -> estimate(s.anchorAlong, s.anchorTimeMs, nowMs, anchorSeg) to Confidence.GPS
            fresh && stuckAlong != null && stuckAlong > s.anchorAlong -> stuckAlong to Confidence.ESTIMATED
            fresh && anchorFree && s.ridingFree && anchorAge > DEAD_RECKON_MS -> estimateFree(nowMs, anchorSeg) to Confidence.GPS
            fresh -> s.anchorAlong to Confidence.GPS
            !anchorFree -> estimate(s.anchorAlong, s.anchorTimeMs, nowMs, anchorSeg) to Confidence.ESTIMATED
            s.lastGoodFixMs == null -> s.anchorAlong to Confidence.WAITING
            else -> undergroundHandoff(anchorSeg, nowMs)?.let { it to Confidence.ESTIMATED }
                ?: if (s.ridingFree) estimateFree(nowMs, anchorSeg) to Confidence.ESTIMATED else s.anchorAlong to Confidence.WAITING
        }
        val clamped = along.coerceIn(0.0, total)
        val remaining = total - clamped
        val seg = plan.segmentAt(clamped)
        val passed = stops.indexOfLast { it.cumMeters <= clamped + AT_STOP_RADIUS_M }.coerceAtLeast(0)
        val arrivalRadius = if (plan.segmentIsFree(stops.lastIndex - 1)) POINT_ARRIVAL_RADIUS_M else AT_STOP_RADIUS_M
        val speed = if (confidence == Confidence.ESTIMATED && s.ridingFree) freePace(seg) else freeSpeed()
        val target = plan.alertStopIndices.firstOrNull { it > seg } ?: stops.lastIndex
        return TripProgress(
            alongMeters = clamped,
            fraction = if (total <= 0) 1.0 else clamped / total,
            remainingMeters = remaining,
            remainingSeconds = max(0.0, secondsToStop(stops.lastIndex, clamped, speed)),
            passedIndex = passed,
            stopsRemaining = stops.lastIndex - passed,
            confidence = confidence,
            lastFixAgeMs = fixAge,
            // 추정만으로 '도착'이라고 하지 않는다: 실제 위치나 사용자가 알려준 지점 기준
            arrived = total - s.anchorAlong <= arrivalRadius,
            awaitingFirstFix = s.lastGoodFixMs == null && nowMs - s.startMs < FRESH_FIX_MS,
            segment = seg,
            onFreeLeg = plan.segmentIsFree(seg),
            legTargetIndex = target,
            legTargetMeters = max(0.0, stops[target].cumMeters - clamped),
            legTargetSeconds = max(0.0, secondsToStop(target, clamped, speed)),
            beforeDeparture = before && (!lostBefore || anchorAge <= waitMs),
            uncertaintySeconds = if (confidence == Confidence.ESTIMATED) minOf(MAX_UNCERTAINTY_S, 20.0 + anchorAge / 1000.0 * 0.1) else 0.0,
            deadReckoned = confidence == Confidence.GPS && !before && clamped - s.anchorAlong > 1.0,
        )
    }

    /** 경로상 지점 i까지 남은 예상 시간(초). */
    fun secondsUntil(index: Int, progress: TripProgress): Double = secondsToStop(index, progress.alongMeters)

    private fun secondsToStop(index: Int, along: Double, freeSpeed: Double = freeSpeed()): Double {
        val seg = plan.segmentAt(along)
        if (index <= seg) return stops[index].cumSeconds - timeAtAlong(along)
        val next = seg + 1
        val inSegment = if (plan.segmentIsFree(seg)) (stops[next].cumMeters - along) / freeSpeed
        else max(0.0, stops[next].cumSeconds - timeAtAlong(along))
        return inSegment + (stops[index].cumSeconds - stops[next].cumSeconds)
    }

    private fun freeSpeed() = max(state.speedEmaMps ?: TripPlan.POINT_MODE_DEFAULT_SPEED_MPS, MIN_ETA_SPEED_MPS)

    /** 좌표 구간 [seg]의 추정 속도. 신호대기 중에 끊겨도 멈춘 것으로 보지 않도록 바닥값을 둔다(늦기보다 이르게). */
    fun freePace(seg: Int): Double = max(state.freePaceMps ?: 0.0, floorPace(seg))

    private fun floorPace(seg: Int) =
        if (stops[seg + 1].kind == StopKind.PASS) TripPlan.WALK_SPEED_MPS else TripPlan.POINT_MODE_DEFAULT_SPEED_MPS

    /**
     * 좌표 구간에서 신호가 끊긴 뒤의 추정 위치. 처음 1분은 달리던 속도, 그 뒤는 최근 평균 속도로 민다.
     * 도착은 실제 위치로만 판단하므로 구간 끝 바로 앞에서 멈춘다.
     */
    private fun estimateFree(nowMs: Long, seg: Int): Double {
        val s = state
        val age = (nowMs - s.anchorTimeMs) / 1000.0
        val first = if (s.anchorFromFix) minOf(age, FRESH_FIX_MS / 1000.0) else 0.0
        val moved = (s.speedEmaMps ?: freePace(seg)) * first + freePace(seg) * (age - first)
        return maxOf(s.anchorAlong, minOf(s.anchorAlong + moved, stops[seg + 1].cumMeters - AT_STOP_RADIUS_M - 1))
    }

    /** 노선 구간에서 예상 소요 시간으로 앞으로 민다. 이어진 노선의 끝(갈아타는 곳)을 넘지 않는다. */
    private fun estimate(fromAlong: Double, fromMs: Long, nowMs: Long, seg: Int): Double {
        val t = timeAtAlong(fromAlong) + (nowMs - fromMs) / 1000.0
        return minOf(alongAtTime(t), stops[plan.railRun(seg).last + 1].cumMeters)
    }

    /**
     * 지하철에서 위치가 계속 들어오지만 한동안 앞으로 나아가지 않는 경우(같은 좌표 반복, 지하 네트워크 위치 등).
     * 이미 움직이는 것을 본 적이 있을 때만, 마지막으로 나아간 지점부터 예상 시간으로 추정한다. 늦은 알림 방지 목적.
     */
    private fun stuckEstimate(nowMs: Long, seg: Int): Double? {
        val s = state
        val advAlong = s.lastAdvanceAlong ?: return null
        val advMs = s.lastAdvanceMs ?: return null
        if (nowMs - advMs <= STUCK_MS) return null
        return estimate(advAlong, advMs, nowMs, seg)
    }

    /** 좌표 구간 끝이 지하철역이고 마지막 위치가 그 근처였다면, 지하로 들어가 위치가 끊긴 것으로 보고 시간으로 추정한다. */
    private fun undergroundHandoff(seg: Int, nowMs: Long): Double? {
        val s = state
        val next = seg + 1
        if (next >= stops.lastIndex || plan.segmentIsFree(next)) return null
        val lat = s.lastFixLat ?: return null
        val lon = s.lastFixLon ?: return null
        val lastMs = s.lastGoodFixMs ?: return null
        if (distanceMeters(GeoPoint(lat, lon), stops[next].point) > UNDERGROUND_HANDOFF_M) return null
        return estimate(stops[next].cumMeters, lastMs, nowMs, next)
    }

    /** 좌표 구간: 구간 끝까지 남은 직선 거리로 진행을 잡는다. 끝 지점 가까이 오면 다음 구간으로 넘긴다. */
    private fun freeAlong(seg: Int, p: GeoPoint): Double {
        val a = stops[seg]; val b = stops[seg + 1]
        val len = b.cumMeters - a.cumMeters
        val d = distanceMeters(p, b.point)
        if (seg + 1 < stops.lastIndex && d <= LEG_HANDOFF_M) return b.cumMeters
        return a.cumMeters + (len - d).coerceIn(0.0, len)
    }

    /** 노선 구간 끝(다음이 좌표 구간)에 거의 왔으면 다음 구간으로 넘긴다. 역 출구로 나가며 선로에서 멀어져도 이어가기 위함. */
    private fun handoffFromRail(seg: Int, along: Double): Double {
        val end = plan.railRun(seg).last + 1
        return if (end < stops.lastIndex && stops[end].cumMeters - along <= AT_STOP_RADIUS_M) stops[end].cumMeters else along
    }

    private fun boardingDistance(s: EngineState): Double =
        if (s.lastFixLat == null || s.lastFixLon == null) 0.0 else distanceMeters(GeoPoint(s.lastFixLat, s.lastFixLon), stops[0].point)

    private fun boardingWaitMs(s: EngineState): Long =
        ((BOARD_WAIT_S + boardingDistance(s) / TripPlan.WALK_SPEED_MPS).coerceAtMost(MAX_BOARD_WAIT_S) * 1000).toLong()

    /** 현재 기준점 근처 구간부터 같은 노선 구간 안에서 앞쪽에만 투영한다(반대 방향 오인 방지). */
    private fun projectAlong(p: GeoPoint, seg: Int): Double? {
        val run = plan.railRun(seg)
        // 기준점이 틀렸다는 신호(연속 역행)가 있으면 구간 처음부터 다시 찾는다
        val from = if (state.backwardFixes > 0) run.first else maxOf(run.first, seg - 1)
        val b = projectOnRun(p, from, run.last) ?: return null
        return if (b.second > OFF_ROUTE_M) null else b.first
    }

    private fun projectOnRun(p: GeoPoint, first: Int, last: Int): Pair<Double, Double>? {
        var best: Pair<Double, Double>? = null // along, crossDistance
        for (i in first..last) {
            val a = stops[i]; val b = stops[i + 1]
            val segLen = b.cumMeters - a.cumMeters
            if (segLen <= 0) continue
            val (t, cross) = projectOntoSegment(p, a.point, b.point)
            if (best == null || cross < best.second) best = (a.cumMeters + t * segLen) to cross
        }
        return best
    }

    private fun timeAtAlong(along: Double): Double = interpolate(along, { it.cumMeters }, { it.cumSeconds })
    private fun alongAtTime(t: Double): Double = interpolate(t, { it.cumSeconds }, { it.cumMeters })

    private inline fun interpolate(x: Double, xs: (TripStop) -> Double, ys: (TripStop) -> Double): Double {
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
        /** GTX-A 최고 속도(시속 180km = 50m/s)에 측정 시각 오차를 더한 여유 */
        const val MAX_PLAUSIBLE_SPEED_MPS = 65.0
        const val JUMP_ACCEPT_MOVES = 3
        const val BACKTRACK_TOLERANCE_M = 400.0
        const val OFF_ROUTE_M = 1_500.0
        const val AT_STOP_RADIUS_M = 150.0
        const val POINT_ARRIVAL_RADIUS_M = 150.0
        const val LEG_HANDOFF_M = 150.0
        const val UNDERGROUND_HANDOFF_M = 500.0
        const val MIN_ETA_SPEED_MPS = 3.0
        const val ADVANCE_M = 80.0
        const val STUCK_MS = 90_000L
        /** 신호가 이만큼 비면 예상 속도로 이어 본다 */
        const val DEAD_RECKON_MS = 12_000L
        /** 첫 역에서 신호가 끊긴 뒤 승강장까지 내려가 열차를 기다리는 시간 근사치(배차 간격 절반 + 계단) */
        const val BOARD_WAIT_S = 120.0
        const val MAX_BOARD_WAIT_S = 900.0
        const val NEAR_BOARDING_M = 300.0
        /** 저절로 켜진 이동에서, 끊기기 직전 위치가 이 안이어야 역으로 들어갔다고 본다 */
        const val AUTO_BOARDING_M = 800.0
        const val FROZEN_MS = 120_000L
        const val DEPART_M = 350.0
        const val DEPART_SPEED_MPS = 5.0
        /** 이보다 느린 보고값은 '멈춤'과 구별되지 않는다 */
        const val STILL_SPEED_MPS = 0.5
        /** 시내버스로 역에 가는 중과 헷갈리지 않을 만큼 빠른 속도(약 43km/h) */
        const val RIDING_SPEED_MPS = 12.0
        const val BACKWARD_ACCEPT_COUNT = 4
        const val COARSE_MAX_ACCURACY_M = 2_000f
        const val COARSE_RIDING_M = 700.0
        const val ON_LINE_M = 150.0
        const val COARSE_AFTER_MS = 20_000L
        const val MAX_UNCERTAINTY_S = 60.0
        /** 걷기·뛰기가 아니라 차를 탔다고 볼 속도(약 14km/h) */
        const val RIDING_FREE_MPS = 4.0
        /** 좌표 구간 평균 속도에 반영하는 최근 시간 */
        const val PACE_WINDOW_S = 300.0
    }
}
