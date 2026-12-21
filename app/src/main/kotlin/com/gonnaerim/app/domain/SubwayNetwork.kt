package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.PriorityQueue

@Serializable
data class StationDto(val id: String, val name: String, val lat: Double, val lon: Double, val region: String = "")

@Serializable
data class LineDto(
    val id: String,
    val name: String,
    val color: String = "#888888",
    val region: String = "",
    /** 운행 계통(방향·지선)별 역 순서. 연속한 두 역이 인접 구간이 된다. */
    val patterns: List<List<String>>,
)

@Serializable
data class SubwayDataDto(
    val version: String,
    val attribution: String,
    val stations: List<StationDto>,
    val lines: List<LineDto>,
)

data class Station(val id: String, val name: String, val point: GeoPoint, val region: String, val lineIds: List<String>)
data class SubwayLine(val id: String, val name: String, val color: String, val region: String)

data class RouteLeg(val line: SubwayLine, val stations: List<Station>)

data class SubwayRoute(val legs: List<RouteLeg>, val totalSeconds: Double) {
    val transferCount: Int get() = legs.size - 1
    val stationCount: Int get() = legs.sumOf { it.stations.size - 1 }
}

class SubwayNetwork(data: SubwayDataDto) {
    val attribution: String = data.attribution
    val version: String = data.version
    val lines: Map<String, SubwayLine> = data.lines.associate { it.id to SubwayLine(it.id, it.name, it.color, it.region) }

    private data class Edge(val to: String, val lineId: String, val meters: Double)

    private val adjacency = HashMap<String, MutableList<Edge>>()
    val stations: Map<String, Station>

    init {
        val raw = data.stations.associateBy { it.id }
        val linesOf = HashMap<String, MutableSet<String>>()
        for (line in data.lines) {
            for (pattern in line.patterns) {
                for (i in 0 until pattern.size - 1) {
                    val a = raw[pattern[i]] ?: continue
                    val b = raw[pattern[i + 1]] ?: continue
                    if (a.id == b.id) continue
                    val m = distanceMeters(GeoPoint(a.lat, a.lon), GeoPoint(b.lat, b.lon))
                    addEdge(a.id, Edge(b.id, line.id, m))
                    addEdge(b.id, Edge(a.id, line.id, m))
                }
                pattern.forEach { linesOf.getOrPut(it) { linkedSetOf() }.add(line.id) }
            }
        }
        stations = raw.values
            .filter { linesOf.containsKey(it.id) }
            .associate { it.id to Station(it.id, it.name, GeoPoint(it.lat, it.lon), it.region, linesOf.getValue(it.id).toList()) }
    }

    private fun addEdge(from: String, e: Edge) {
        val list = adjacency.getOrPut(from) { mutableListOf() }
        if (list.none { it.to == e.to && it.lineId == e.lineId }) list += e
    }

    /** 이름·초성 검색. 정확히 일치 → 접두 일치 → 부분 일치 순. */
    fun search(query: String, limit: Int = 30): List<Station> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val isChosung = q.all { it in CHOSUNG }
        return stations.values
            .mapNotNull { s ->
                val n = normalize(s.name)
                val score = when {
                    isChosung -> { val c = toChosung(n); if (c.startsWith(q)) 2 else if (c.contains(q)) 3 else null }
                    n == q -> 0
                    n.startsWith(q) -> 1
                    n.contains(q) -> 3
                    else -> null
                }
                score?.let { it to s }
            }
            .sortedWith(compareBy({ it.first }, { it.second.name.length }, { it.second.name }))
            .take(limit)
            .map { it.second }
    }

    fun nearest(p: GeoPoint, limit: Int = 5): List<Pair<Station, Double>> =
        stations.values.map { it to distanceMeters(p, it.point) }.sortedBy { it.second }.take(limit)

    /**
     * 소요 시간 최소 경로(다익스트라). 상태 = (역, 노선). 노선이 바뀌면 환승 비용을 더한다.
     * 운행 시간표 없이 거리 기반으로 추정하므로 결과 시간은 "예상"이다.
     */
    fun route(fromId: String, toId: String): SubwayRoute? {
        if (fromId == toId || fromId !in stations || toId !in stations) return null
        data class State(val station: String, val line: String)
        val dist = HashMap<State, Double>()
        val prev = HashMap<State, State>()
        val pq = PriorityQueue<Pair<Double, State>>(compareBy { it.first })
        for (lineId in stations.getValue(fromId).lineIds) {
            val s = State(fromId, lineId); dist[s] = 0.0; pq += 0.0 to s
        }
        var goal: State? = null
        while (pq.isNotEmpty()) {
            val (d, s) = pq.poll()!!
            if (d > (dist[s] ?: Double.MAX_VALUE)) continue
            if (s.station == toId) { goal = s; break }
            // 같은 역에서 다른 노선으로 환승
            for (other in stations.getValue(s.station).lineIds) {
                if (other == s.line) continue
                val n = State(s.station, other); val nd = d + TRANSFER_SECONDS
                if (nd < (dist[n] ?: Double.MAX_VALUE)) { dist[n] = nd; prev[n] = s; pq += nd to n }
            }
            for (e in adjacency[s.station].orEmpty()) {
                if (e.lineId != s.line) continue
                val n = State(e.to, e.lineId); val nd = d + segmentSeconds(e.meters)
                if (nd < (dist[n] ?: Double.MAX_VALUE)) { dist[n] = nd; prev[n] = s; pq += nd to n }
            }
        }
        val end = goal ?: return null
        val path = generateSequence(end) { prev[it] }.toList().reversed()
        val legs = mutableListOf<RouteLeg>()
        var curLine = path.first().line
        var curStations = mutableListOf<Station>()
        for (st in path) {
            if (st.line != curLine) {
                legs += RouteLeg(lines.getValue(curLine), curStations)
                curLine = st.line
                curStations = mutableListOf()
            }
            val station = stations.getValue(st.station)
            if (curStations.lastOrNull()?.id != station.id) curStations += station
        }
        legs += RouteLeg(lines.getValue(curLine), curStations)
        return SubwayRoute(legs.filter { it.stations.size >= 2 }, dist.getValue(end))
    }

    fun toTripPlan(route: SubwayRoute, alerts: AlertSettings = AlertSettings()): TripPlan {
        val stops = mutableListOf<TripStop>()
        var meters = 0.0
        var seconds = 0.0
        route.legs.forEachIndexed { legIndex, leg ->
            leg.stations.forEachIndexed { i, s ->
                if (legIndex > 0 && i == 0) {
                    // 환승역: 이전 구간 마지막 역과 같은 역이므로 시간만 더한다
                    seconds += TRANSFER_SECONDS
                    return@forEachIndexed
                }
                stops.lastOrNull()?.let { prevStop ->
                    val m = distanceMeters(prevStop.point, s.point)
                    meters += m; seconds += segmentSeconds(m)
                }
                val isLastOfLeg = i == leg.stations.lastIndex
                val kind = when {
                    stops.isEmpty() -> StopKind.BOARD
                    isLastOfLeg && legIndex == route.legs.lastIndex -> StopKind.DESTINATION
                    isLastOfLeg -> StopKind.TRANSFER
                    else -> StopKind.PASS
                }
                stops += TripStop(s.name, s.point.lat, s.point.lon, kind, leg.line.id, meters, seconds)
            }
        }
        val first = route.legs.first().stations.first().name
        val last = route.legs.last().stations.last().name
        return TripPlan(TripMode.SUBWAY, "$first → $last", stops, alerts)
    }

    companion object {
        /** 환승 도보 + 대기 평균 근사치 */
        const val TRANSFER_SECONDS = 300.0
        /** 정차 시간 */
        const val DWELL_SECONDS = 30.0
        /** 역간 평균 주행 속도(가감속 포함) 약 40km/h */
        const val RUN_SPEED_MPS = 11.0

        fun segmentSeconds(meters: Double) = DWELL_SECONDS + meters / RUN_SPEED_MPS

        private val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = SubwayNetwork(json.decodeFromString(SubwayDataDto.serializer(), text))

        private const val CHOSUNG = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"

        fun normalize(s: String): String =
            s.lowercase().replace(Regex("\\(.*?\\)"), "").replace(" ", "").removeSuffix("역")

        fun toChosung(s: String): String = buildString {
            for (c in s) {
                if (c in '가'..'힣') append(CHOSUNG[(c - '가') / 588]) else append(c)
            }
        }
    }
}
