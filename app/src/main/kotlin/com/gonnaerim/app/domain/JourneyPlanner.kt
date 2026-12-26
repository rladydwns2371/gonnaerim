package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable

/** 가려는 곳·거쳐 갈 곳. 지하철역이면 [stationId]가 있다. */
data class Spot(val name: String, val point: GeoPoint, val stationId: String? = null)

@Serializable
enum class RouteKind {
    /** 지하철 중심, 예상 시간이 가장 짧은 길 */
    FASTEST,
    /** 지하철 중심, 환승이 가장 적은 길 */
    FEWEST_TRANSFERS,
    /** 지하철에서 내려, 걸을 수도 있는 거리를 버스로 */
    RAIL_BUS,
    /** 버스·택시 등으로 목적지까지 바로 */
    DIRECT,
}

/**
 * 제안하는 이동 방법 하나.
 * [totalSeconds]는 역까지 가고 역에서 나가 걷는 시간까지 더한 비교용 예상 시간.
 */
data class JourneyOption(val kind: RouteKind, val plan: TripPlan, val totalSeconds: Double, val walkToDestMeters: Double = 0.0,
    /** 길이 목적지 앞 역에서 끝날 때([walkToDestMeters] > 0) 실제로 가려는 곳 */
    val dest: Spot? = null,
) {
    val transfers: Int get() = plan.alertStopIndices.size - 1
    val usesRail: Boolean get() = (0 until plan.stops.lastIndex).any { !plan.segmentIsFree(it) }
}

/**
 * 최종 목적지만 알면 되는 경로 제안. 번들된 노선망만 쓰므로 인터넷·키가 필요 없고, 목적지가 밖으로 나가지 않는다.
 * 버스 노선 정보는 없으므로 버스 구간은 "여기까지 버스로"라는 좌표 구간으로만 넣는다.
 */
class JourneyPlanner(private val net: SubwayNetwork) {

    /** @return 좋은 순서대로. 첫 번째가 추천. 비어 있으면 만들 수 있는 길이 없다. */
    fun suggest(origin: Spot, dest: Spot, vias: List<Spot> = emptyList(), alerts: AlertSettings = AlertSettings()): List<JourneyOption> {
        val straight = distanceMeters(origin.point, dest.point)
        if (vias.isEmpty() && straight < TripPlan.SAME_PLACE_M) return emptyList()
        val direct = if (vias.isEmpty()) direct(origin, dest, alerts) else null
        val rails = listOf(RouteKind.FASTEST, RouteKind.FEWEST_TRANSFERS)
            .mapNotNull { kind -> chain(origin, vias + dest, kind, alerts) }
            // 역까지 오가는 걸음이 목적지까지의 거리만큼이면 탈 이유가 없다
            .filter { o -> vias.isNotEmpty() || distanceMeters(origin.point, o.plan.stops.first().point) + o.walkToDestMeters < straight * 0.9 }
            .distinctBy { o -> o.plan.stops.map { it.name to it.lineId } }
            .let(::withBusEnding)
        val rail = rails.firstOrNull()
        // 역을 골랐으면 지하철이 우선. 장소면 더 빨라 보이는 쪽을 먼저 보여준다.
        val directFirst = direct != null && (rail == null || (dest.stationId == null && direct.totalSeconds < rail.totalSeconds))
        return if (directFirst) listOfNotNull(direct) + rails else rails + listOfNotNull(direct)
    }

    /** 역에서 내려 꽤 걸어야 하는 길이면 버스로 마저 가는 길도 함께 낸다. 많이 빨라 보이면 버스를 먼저 놓는다. */
    private fun withBusEnding(rails: List<JourneyOption>): List<JourneyOption> {
        val walk = rails.firstOrNull { it.walkToDestMeters >= BUS_INSTEAD_OF_WALK_M } ?: return rails
        val dest = walk.dest ?: return rails
        val off = walk.plan.destination
        val bus = JourneyOption(
            RouteKind.RAIL_BUS,
            TripPlan.join(listOf(walk.plan, TripPlan.toPoint(dest.name, off.point, dest.point)), walk.plan.alerts),
            walk.totalSeconds - walk.walkToDestMeters * WALK_DETOUR / TripPlan.WALK_SPEED_MPS + rideSeconds(walk.walkToDestMeters),
        )
        val at = rails.indexOf(walk) + if (walk.totalSeconds - bus.totalSeconds >= BUS_FIRST_SAVING_S) 0 else 1
        return rails.toMutableList().apply { add(at, bus) }
    }

    private fun chain(origin: Spot, targets: List<Spot>, kind: RouteKind, alerts: AlertSettings): JourneyOption? {
        val parts = mutableListOf<TripPlan>()
        var at = origin
        var seconds = 0.0
        var walkOut = 0.0
        for (t in targets) {
            val hop = railHop(at, t, kind, alerts) ?: directHop(at, t, alerts) ?: return null
            parts += hop.parts
            seconds += hop.seconds
            walkOut = hop.walkOut
            at = hop.end
        }
        if (parts.isEmpty()) return null
        val plan = TripPlan.join(parts, alerts)
        // 지하철을 한 번도 타지 않는 길은 DIRECT와 같다
        if ((0 until plan.stops.lastIndex).all { plan.segmentIsFree(it) } && targets.size == 1) return null
        return JourneyOption(kind, plan, seconds, walkOut, targets.last())
    }

    private class Hop(val parts: List<TripPlan>, val seconds: Double, val end: Spot, val walkOut: Double)

    private fun railHop(from: Spot, to: Spot, kind: RouteKind, alerts: AlertSettings): Hop? {
        val (sources, rideIn) = access(from, WALK_TO_STATION_M)
        val (targets, rideOut) = access(to, WALK_FROM_STATION_M)
        if (sources.isEmpty() || targets.isEmpty()) return null
        val cost = if (kind == RouteKind.FEWEST_TRANSFERS) FEWEST_TRANSFER_COST else SubwayNetwork.TRANSFER_SECONDS
        val route = net.routeBetween(sources, targets, cost) ?: return null
        val board = route.legs.first().stations.first()
        val off = route.legs.last().stations.last()
        val parts = buildList {
            if (rideIn) add(TripPlan.toPoint("${board.name}역".fixStation(), from.point, board.point, alerts))
            add(net.toTripPlan(route, alerts))
            if (rideOut) add(TripPlan.toPoint(to.name, off.point, to.point, alerts))
        }
        val end = if (rideOut) to else Spot(off.name, off.point, off.id)
        val seconds = sources.getValue(board.id) + route.totalSeconds + targets.getValue(off.id)
        return Hop(parts, seconds, end, if (rideOut || to.stationId != null) 0.0 else distanceMeters(off.point, to.point))
    }

    private fun directHop(from: Spot, to: Spot, alerts: AlertSettings): Hop? {
        val d = distanceMeters(from.point, to.point)
        if (d < TripPlan.SAME_PLACE_M) return null
        return Hop(listOf(TripPlan.toPoint(to.name, from.point, to.point, alerts)), rideSeconds(d), to, 0.0)
    }

    private fun direct(from: Spot, to: Spot, alerts: AlertSettings): JourneyOption? =
        directHop(from, to, alerts)?.let { JourneyOption(RouteKind.DIRECT, it.parts.single(), it.seconds) }

    /** 걸어갈 만한 역들(→ false) 또는 없으면 버스로 갈 만한 역들(→ true)과 거기까지 드는 시간. */
    private fun access(s: Spot, walkM: Double): Pair<Map<String, Double>, Boolean> {
        s.stationId?.takeIf { it in net.stations }?.let { return mapOf(it to 0.0) to false }
        val near = net.nearest(s.point, 6)
        val walk = near.filter { it.second <= walkM }
        if (walk.isNotEmpty()) return walk.associate { (st, m) -> st.id to m * WALK_DETOUR / TripPlan.WALK_SPEED_MPS } to false
        return near.filter { it.second <= RIDE_TO_STATION_M }.associate { (st, m) -> st.id to rideSeconds(m) } to true
    }

    private fun rideSeconds(straightM: Double) = TripPlan.LEG_CHANGE_SECONDS + straightM * RIDE_DETOUR / TripPlan.POINT_MODE_DEFAULT_SPEED_MPS

    private fun String.fixStation() = replace("역역", "역")

    companion object {
        /** 출발지에서 걸어갈 만한 역 거리 */
        const val WALK_TO_STATION_M = 1_500.0
        const val WALK_FROM_STATION_M = 1_200.0
        /** 이만큼 넘게 걸어야 하면 버스로 가는 길도 보여준다 */
        const val BUS_INSTEAD_OF_WALK_M = 400.0
        /** 버스가 이만큼 빨라 보이면 걷는 길보다 먼저 놓는다 */
        const val BUS_FIRST_SAVING_S = 300.0
        /** 버스로 이어 줄 만한 역 거리 */
        const val RIDE_TO_STATION_M = 8_000.0
        const val WALK_DETOUR = 1.25
        const val RIDE_DETOUR = 1.3
        const val FEWEST_TRANSFER_COST = 1_800.0
    }
}
