package com.gonnaerim.app.domain

import kotlin.math.abs

/** 추천 계산에 필요한 저장 경로 정보. [uses]는 최근 이용 시각(ms). */
data class RouteHabit(
    val id: String,
    val origin: GeoPoint?,
    val destination: GeoPoint,
    val pinned: Boolean,
    val uses: List<Long>,
)

/** [reversed]: 저장된 경로를 거꾸로 가는 제안(출근길 → 퇴근길) */
data class Suggestion(val id: String, val reversed: Boolean, val score: Double)

/**
 * "지금 갈 만한 길"을 고른다. 이 기기에 저장된 이용 시각과 지금 위치만 쓴다.
 * 위치가 가장 강한 근거(출발지에 있으면 +, 이미 목적지면 -), 다음이 평소 이용 시간대.
 */
object TripSuggester {
    private const val NEAR_M = 1_500.0
    private const val WINDOW_MIN = 90
    private const val DAY_MS = 86_400_000L

    fun rank(habits: List<RouteHabit>, nowMs: Long, utcOffsetMs: Long, here: GeoPoint?): List<Suggestion> {
        val forward = habits.map { Suggestion(it.id, false, score(it.origin, it.destination, here) + habitScore(it, nowMs, utcOffsetMs)) }
        // 목적지 근처에 있고 출발지와는 떨어져 있을 때만 반대 방향을 제안한다
        val backward = habits.filter { h ->
            here != null && h.origin != null && near(h.destination, here) && !near(h.origin, here) &&
                habits.none { o -> o.origin != null && near(o.origin, h.destination) && near(o.destination, h.origin) }
        }.map { Suggestion(it.id, true, 2.5 + if (it.pinned) 0.3 else 0.0) }
        return (forward + backward).sortedByDescending { it.score }
    }

    private fun near(a: GeoPoint, b: GeoPoint) = distanceMeters(a, b) <= NEAR_M

    private fun score(origin: GeoPoint?, dest: GeoPoint, here: GeoPoint?): Double = when {
        here == null -> 0.0
        near(dest, here) -> -5.0
        origin != null && near(origin, here) -> 2.0
        else -> 0.0
    }

    private fun habitScore(h: RouteHabit, nowMs: Long, offsetMs: Long): Double {
        val now = minuteOfDay(nowMs, offsetMs)
        val weekend = isWeekend(nowMs, offsetMs)
        val byTime = h.uses.filter { isWeekend(it, offsetMs) == weekend }.sumOf {
            val diff = abs(minuteOfDay(it, offsetMs) - now).let { d -> minOf(d, 1440 - d) }
            if (diff <= WINDOW_MIN) 1.0 - diff.toDouble() / (WINDOW_MIN * 2) else 0.0
        }.coerceAtMost(3.0)
        val recent = h.uses.maxOrNull()?.let { if (nowMs - it < 7 * DAY_MS) 0.4 * (1 - (nowMs - it).toDouble() / (7 * DAY_MS)) else 0.0 } ?: 0.0
        return byTime + recent + if (h.pinned) 0.3 else 0.0
    }

    private fun minuteOfDay(ms: Long, offsetMs: Long): Int = ((ms + offsetMs).mod(DAY_MS) / 60_000).toInt()

    /** 1970-01-01은 목요일. */
    private fun isWeekend(ms: Long, offsetMs: Long): Boolean = ((ms + offsetMs).floorDiv(DAY_MS) + 3).mod(7L) >= 5
}
