package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable

/** 내릴 곳. 지하철역이면 [stationId]가 있다. */
@Serializable
data class AlarmPlace(val name: String, val lat: Double, val lon: Double, val stationId: String? = null) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
    val spot: Spot get() = Spot(name, point, stationId)
}

/** 한 방향(갈 때 또는 올 때): [dest]에서 울린다. */
@Serializable
data class AlarmLeg(
    val dest: AlarmPlace,
    val byBus: Boolean = false,
    /** 갈아타느라 여기서도 울려야 하는 곳(지하철 환승은 저절로 울리므로 넣지 않아도 된다) */
    val vias: List<AlarmPlace> = emptyList(),
)

/** 매일 저절로 켜지는 알림. 시각은 정하지 않는다: 집이나 회사를 나서면 켜진다(D-038). [days]는 월=1 … 일=7. */
@Serializable
data class DailyAlarm(
    val id: String,
    val name: String,
    val days: Set<Int>,
    val go: AlarmLeg,
    /** 있으면 하루 두 번(갈 때와 올 때) */
    val back: AlarmLeg? = null,
    val enabled: Boolean = true,
) {
    val timesPerDay: Int get() = if (back == null) 1 else 2
}

enum class Direction { GO, BACK }

/** 오늘 아직 울리지 않은 한 번. [key]가 같으면 같은 날 같은 방향이다. */
data class AlarmTurn(val alarm: DailyAlarm, val direction: Direction, val key: String) {
    val leg: AlarmLeg get() = if (direction == Direction.GO) alarm.go else alarm.back!!
    /** 보통 출발하는 곳: 올 때의 도착지에서 가고, 갈 때의 도착지에서 온다 */
    val usualOrigin: AlarmPlace? get() = if (direction == Direction.GO) alarm.back?.dest else alarm.go.dest
}

object AlarmDay {
    /** 자정을 넘겨 집에 오는 날도 전날로 친다 */
    const val DAY_STARTS_AT_HOUR = 4
    /** 이보다 가까운 곳으로 가는 것은 깨울 필요가 없다 */
    const val MIN_TRIP_M = 800.0
    private const val AT_ORIGIN_M = 1_000.0

    /** 오늘 남은 것. [weekday]·[date]는 새벽 4시에 바뀌는 날짜, [done]은 이미 울렸거나 끈 것. */
    fun left(alarms: List<DailyAlarm>, weekday: Int, date: String, done: Set<String>): List<AlarmTurn> =
        alarms.filter { it.enabled && weekday in it.days }.flatMap { a ->
            listOfNotNull(Direction.GO, Direction.BACK.takeIf { a.back != null }).map { AlarmTurn(a, it, "${a.id}:$it:$date") }
        }.filter { it.key !in done }

    /**
     * [from]을 나섰을 때 어디로 가는 것으로 볼지. 회사를 나섰으면 집으로, 집을 나섰으면 회사로.
     * 둘 다 아니면 아직 안 울린 것 중 앞의 것(갈 때 먼저).
     */
    fun heading(left: List<AlarmTurn>, from: GeoPoint): AlarmTurn? =
        left.filter { distanceMeters(from, it.leg.dest.point) > MIN_TRIP_M }
            .minByOrNull { t -> if (t.usualOrigin?.let { distanceMeters(from, it.point) <= AT_ORIGIN_M } == true) 0 else if (t.direction == Direction.GO) 1 else 2 }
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
        return others.filter { closer(it.leg.dest.point) >= WRONG_M }.maxByOrNull { closer(it.leg.dest.point) }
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
    fun plan(net: SubwayNetwork, from: GeoPoint, leg: AlarmLeg, alerts: AlertSettings): TripPlan {
        // 더한 순서와 상관없이 가까운 곳부터 지난다고 본다(순서가 뒤바뀌면 먼저 지나는 곳에서 울리지 않는다)
        val vias = leg.vias.sortedBy { distanceMeters(from, it.point) }
        if (leg.byBus) {
            val points = vias + leg.dest
            var at = from
            val parts = points.map { p -> TripPlan.toPoint(p.name, at, p.point, alerts).also { at = p.point } }
            return TripPlan.join(parts, alerts)
        }
        return JourneyPlanner(net).suggest(Spot("출발", from), leg.dest.spot, vias.map { it.spot }, alerts).firstOrNull { it.usesRail }?.plan
            ?: TripPlan.toPoint(leg.dest.name, from, leg.dest.point, alerts)
    }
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
