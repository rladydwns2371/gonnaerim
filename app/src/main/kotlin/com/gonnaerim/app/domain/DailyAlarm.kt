package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable

/** 내릴 곳. 지하철역이면 [stationId]가 있다. */
@Serializable
data class AlarmPlace(val name: String, val lat: Double, val lon: Double, val stationId: String? = null) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
    val spot: Spot get() = Spot(name, point, stationId)
}

/** 울릴 곳 하나와, 거기까지 무엇을 타고 가는지. */
@Serializable
data class AlarmStop(val place: AlarmPlace, val byBus: Boolean = false)

/**
 * 하루 한 번 저절로 켜지는 알림. 시각은 정하지 않는다: 이동을 시작하면 켜지고, 다 울리면 자정까지 쉰다(D-042).
 * 하루에 여러 번 울리려면 알림을 복제한다. [days]는 월=1 … 일=7.
 */
@Serializable
data class DailyAlarm(
    val id: String,
    val name: String,
    val days: Set<Int>,
    /** 지나는 순서대로. 마지막이 도착지, 나머지는 갈아타는 곳. 모두 똑같이 울린다 */
    val stops: List<AlarmStop>,
    /** 보통 출발하는 곳. 없으면 어디서 출발하든 켜진다 */
    val origin: AlarmPlace? = null,
    val enabled: Boolean = true,
) {
    init { require(stops.isNotEmpty()) { "울릴 곳이 하나는 있어야 합니다" } }
    val dest: AlarmPlace get() = stops.last().place
}

/** 0.3.x까지의 형식: 알림 하나에 갈 때와 올 때가 함께 있었다. 읽어서 [toAlarms]로 옮기기만 한다. */
@Serializable
data class LegacyAlarm(val id: String, val name: String, val days: Set<Int>, val go: Leg, val back: Leg? = null, val enabled: Boolean = true) {
    @Serializable
    data class Leg(val dest: AlarmPlace, val byBus: Boolean = false, val vias: List<AlarmPlace> = emptyList()) {
        /** 더한 순서대로 저장돼 있었으므로 도착지에서 먼 곳부터 지난다고 본다 */
        fun stops() = (vias.sortedByDescending { distanceMeters(it.point, dest.point) } + dest).map { AlarmStop(it, byBus) }
    }

    fun toAlarms(): List<DailyAlarm> = listOfNotNull(
        DailyAlarm(id, name, days, go.stops(), back?.dest, enabled),
        back?.let { DailyAlarm("$id-back", if (name == "출근") "퇴근" else "$name 올 때", days, it.stops(), go.dest, enabled) },
    )
}

/** 오늘 아직 울리지 않은 알림. [key]가 같으면 같은 날 같은 알림이다. */
data class AlarmTurn(val alarm: DailyAlarm, val key: String) {
    val dest: AlarmPlace get() = alarm.dest
}

object AlarmDay {
    /** 이보다 가까운 곳으로 가는 것은 깨울 필요가 없다 */
    const val MIN_TRIP_M = 800.0
    private const val AT_ORIGIN_M = 1_000.0

    /** 오늘 남은 것. [date]는 자정에 바뀌는 날짜, [done]은 이미 울렸거나 끈 것. */
    fun left(alarms: List<DailyAlarm>, weekday: Int, date: String, done: Set<String>): List<AlarmTurn> =
        alarms.filter { it.enabled && weekday in it.days }.map { AlarmTurn(it, "${it.id}:$date") }.filter { it.key !in done }

    /**
     * 출발을 지켜볼 알림: 오늘 남은 것, 없으면 내일 것. 자정에는 폰이 잠들어 있어 지금 위치를 못 받을 수 있으므로
     * 전날부터 준비한다(F-044). [weekday]는 월=1 … 일=7.
     */
    fun upcoming(alarms: List<DailyAlarm>, weekday: Int, date: String, done: Set<String>): List<DailyAlarm> =
        left(alarms, weekday, date, done).map { it.alarm }.ifEmpty { alarms.filter { it.enabled && weekday % 7 + 1 in it.days } }

    /**
     * [from]을 나섰을 때 어느 알림을 켤지. 출발지가 맞는 것, 출발지를 정하지 않은 것, 출발지가 다른 것 순서.
     * 이미 도착지 근처면 그 알림은 아니다.
     */
    fun heading(left: List<AlarmTurn>, from: GeoPoint): AlarmTurn? =
        left.filter { distanceMeters(from, it.dest.point) > MIN_TRIP_M }
            .minByOrNull { t -> t.alarm.origin.let { if (it == null) 1 else if (distanceMeters(from, it.point) <= AT_ORIGIN_M) 0 else 2 } }
}

/**
 * 출발을 알아챌 울타리를 어디에 칠지. 지금 있는 곳의 울타리가 핵심이다: 출발지를 정하지 않은 알림은 이것이 없으면 켜지지 않는다.
 * @param keepHere 이미 쳐 둔 "지금 있는 곳" 울타리를 그대로 둔다(벗어난 적이 없으니 아직 그 안에 있다)
 * @param here 새로 칠 "지금 있는 곳"
 * @param retry 지금 있는 곳을 확인하지 못했다: 나중에 다시 해 봐야 한다
 */
data class FencePlan(val keepHere: Boolean, val here: GeoPoint?, val places: List<GeoPoint>, val retry: Boolean) {
    companion object {
        private const val SAME_M = 50.0

        /** @param fenced "지금 있는 곳" 울타리가 쳐져 있고 아직 벗어나지 않았다 */
        fun of(now: GeoPoint?, lastKnown: GeoPoint?, fenced: Boolean, places: List<GeoPoint>): FencePlan {
            val keep = now == null && fenced
            val here = if (keep) null else now ?: lastKnown
            val rest = places.fold(emptyList<GeoPoint>()) { acc, p -> if ((acc + listOfNotNull(here)).any { distanceMeters(it, p) < SAME_M }) acc else acc + p }
            return FencePlan(keep, here, rest, retry = now == null && !keep)
        }
    }
}

/**
 * 어느 쪽으로 가는지 잘못 짚었는지. 지금 고른 곳에서는 멀어지고 다른 곳에는 그만큼 가까워졌으면 그쪽으로 바꾼다.
 * 길이 휘어 잠깐 멀어지는 것과 헷갈리지 않게 둘 다 볼 때만.
 */
class WrongWayDetector {
    private var start: GeoPoint? = null

    /** @return 바꿔야 할 방향. 그대로면 null */
    fun onFix(fix: LocationFix, dest: GeoPoint, others: List<AlarmTurn>): AlarmTurn? {
        if (fix.accuracyM > 100f) return null
        val s = start ?: fix.point.also { start = it }
        fun closer(p: GeoPoint) = distanceMeters(s, p) - distanceMeters(fix.point, p)
        if (closer(dest) > -WRONG_M) return null
        return others.filter { closer(it.dest.point) >= WRONG_M }.maxByOrNull { closer(it.dest.point) }
    }

    companion object { const val WRONG_M = 500.0 }
}

/**
 * 저절로 켜졌지만 내릴 곳으로 가는 게 아니었는지(점심, 산책). 한곳에 오래 머물면 끄고 다시 나서기를 기다린다.
 * 위치가 안 잡히는 동안(지하)은 머문 것으로 치지 않는다.
 */
class StayDetector {
    private var anchor: LocationFix? = null
    private var lastMs = 0L

    fun onFix(fix: LocationFix): Boolean {
        if (fix.accuracyM > 150f) return false
        val a = anchor
        if (a == null || fix.timeMs - lastMs > GAP_MS || distanceMeters(a.point, fix.point) > STAY_M) anchor = fix
        lastMs = fix.timeMs
        return fix.timeMs - anchor!!.timeMs >= STAY_MS
    }

    companion object {
        const val STAY_M = 150.0
        const val STAY_MS = 15 * 60_000L
        const val GAP_MS = 3 * 60_000L
    }
}

/**
 * 켜진 뒤 실제로 출발했는지 본다. 집이나 회사에 머무는 동안에는 이동으로 치지 않는다:
 * 실내에서 위치가 끊긴 것을 지하철을 탄 것으로 보고 잘못 울리지 않게 하려는 것.
 */
class DepartureWatch {
    enum class Decision { WAIT, CHECK, DEPARTED }

    private var home: LocationFix? = null
    private var hits = 0
    /** 머물던 곳 */
    val origin: GeoPoint? get() = home?.point

    fun onFix(fix: LocationFix): Decision {
        if (fix.accuracyM > MAX_ACCURACY_M) return Decision.WAIT
        val h = home
        if (h == null) {
            home = fix
            return Decision.WAIT
        }
        val away = distanceMeters(h.point, fix.point)
        if (away <= AWAY_M + fix.accuracyM + h.accuracyM) {
            hits = 0
            // 처음 위치가 부정확했으면 더 정확한 값으로 바꾼다
            if (fix.accuracyM < h.accuracyM / 2) home = fix
            return Decision.WAIT
        }
        // 한 번 튄 위치로 출발했다고 하지 않는다
        return if (++hits >= 2) Decision.DEPARTED else Decision.CHECK
    }

    companion object {
        const val MAX_ACCURACY_M = 1_500f
        const val AWAY_M = 200.0
    }
}

/** 출발이 확인된 곳에서 내릴 곳까지의 계산용 길. 화면에 길을 안내하려는 것이 아니다. */
object AlarmPlanner {
    /** 출발한 곳에서 이보다 가까운 갈아타는 곳은 이미 지난 것으로 본다 */
    private const val PASSED_M = 500.0

    /** 곳마다 정한 대로 지하철은 역 순서로, 버스는 거리로 잇는다. */
    fun plan(net: SubwayNetwork, from: GeoPoint, stops: List<AlarmStop>, alerts: AlertSettings): TripPlan {
        val ahead = stops.dropLast(1).dropWhile { distanceMeters(from, it.place.point) < PASSED_M } + stops.last()
        var at = Spot("출발", from)
        return TripPlan.join(ahead.map { s ->
            val part = (if (s.byBus) null else JourneyPlanner(net).suggest(at, s.place.spot, alerts = alerts).firstOrNull { it.usesRail }?.plan)
                ?: TripPlan.toPoint(s.place.name, at.point, s.place.point, alerts)
            at = s.place.spot
            part
        }, alerts)
    }

    /** 노선을 따라가지 않을 때: 남은 곳을 모두 거리로 잇는다. */
    fun byDistance(from: GeoPoint, stops: List<AlarmStop>, alerts: AlertSettings): TripPlan {
        var at = from
        return TripPlan.join(stops.map { s -> TripPlan.toPoint(s.place.name, at, s.place.point, alerts).also { at = s.place.point } }, alerts)
    }

    /** [plan]을 [along]만큼 갔을 때 아직 남은 곳들. 도착지는 늘 남는다. */
    fun remaining(plan: TripPlan, along: Double, stops: List<AlarmStop>): List<AlarmStop> =
        stops.dropLast(1).dropWhile { s ->
            plan.stops[plan.alertStopIndices.minBy { distanceMeters(plan.stops[it].point, s.place.point) }].cumMeters <= along
        } + stops.last()
}

/**
 * 저절로 켜진 이동에서, 지하철로 간다고 봤는데 노선에서 멀리 떨어져 움직이면(버스·택시를 탄 날) 알아챈다.
 * 이때는 노선을 버리고 내릴 곳까지의 거리로 알린다.
 */
class OffRouteDetector(private val plan: TripPlan) {
    private var sinceMs: Long? = null
    private var hits = 0

    fun onFix(fix: LocationFix): Boolean {
        if (fix.accuracyM > 100f || (0 until plan.stops.lastIndex).all { plan.segmentIsFree(it) }) return false
        val cross = plan.stops.zipWithNext().minOf { (a, b) -> projectOntoSegment(fix.point, a.point, b.point).second }
        if (cross <= OFF_M) { sinceMs = null; hits = 0; return false }
        val since = sinceMs ?: fix.timeMs.also { sinceMs = it }
        hits++
        return hits >= 3 && fix.timeMs - since >= 45_000
    }

    companion object { const val OFF_M = 1_200.0 }
}
