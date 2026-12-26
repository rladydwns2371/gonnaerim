package com.gonnaerim.app.domain

import kotlin.math.abs
import kotlin.math.cos

/** [number]는 정류장 표지판의 번호. 없는 지역도 있어 비어 있을 수 있다. */
data class BusStop(val name: String, val point: GeoPoint, val region: String, val number: String)

/** 검색 결과 하나: 이름이 같고 가까이 모인 정류장들(대개 길 양쪽). 가까운 순. */
data class StopGroup(val name: String, val region: String, val stops: List<BusStop>)

/**
 * 번들된 전국 버스정류장. 약 21만 개라 객체 대신 배열로 들고, 보여줄 것만 [BusStop]으로 꺼낸다.
 * 형식은 scripts/build_bus_stops.py 참고. 노선·정차 순서는 들어 있지 않다.
 */
class BusStops private constructor(
    val version: String,
    private val regions: List<String>,
    private val names: List<String>,
    private val lat: IntArray,
    private val lon: IntArray,
    private val nameOf: IntArray,
    private val regionOf: IntArray,
    private val numberOf: IntArray,
) {
    val size: Int get() = lat.size
    private val keys: List<String> by lazy { names.map(::normalize) }

    private fun point(i: Int) = GeoPoint(lat[i] / SCALE, lon[i] / SCALE)
    private fun number(i: Int) = if (numberOf[i] == 0) "" else numberOf[i].toString().substring(1)
    private fun stop(i: Int) = BusStop(names[nameOf[i]], point(i), regions[regionOf[i]], number(i))

    /** 이름의 일부나 정류장 번호로 찾는다. [near]가 있으면 가까운 곳을 앞에 둔다. */
    fun search(query: String, near: GeoPoint?, limit: Int = 20): List<StopGroup> {
        val q = normalize(query)
        if (q.isEmpty()) return emptyList()
        val byNumber = q.length >= MIN_NUMBER_DIGITS && q.all { it in '0'..'9' }
        val tiers = IntArray(names.size) { i ->
            val k = keys[i]
            when {
                k == q -> 0
                k.startsWith(q) -> 1
                k.contains(q) -> 2
                else -> -1
            }
        }
        val packed = if (byNumber) "1$q".toIntOrNull() else null
        val hits = ArrayList<Pair<Int, Double>>()
        for (i in lat.indices) {
            val tier = if (packed != null && numberOf[i] == packed) 0 else tiers[nameOf[i]]
            if (tier < 0) continue
            // 전국에서 이름이 똑같은 곳보다 근처에서 비슷한 곳이 찾던 곳일 때가 많다
            val cost = if (near != null) tier * TIER_METERS + distanceMeters(near, point(i)) else tier * 1_000.0 + names[nameOf[i]].length
            hits += i to cost
        }
        hits.sortBy { it.second }
        val groups = LinkedHashMap<Int, MutableList<MutableList<Int>>>()
        val ordered = ArrayList<MutableList<Int>>()
        for ((i, _) in hits) {
            val same = groups.getOrPut(nameOf[i]) { mutableListOf() }
            val home = same.firstOrNull { distanceMeters(point(it[0]), point(i)) <= GROUP_METERS }
            when {
                home != null -> home += i
                ordered.size < limit -> mutableListOf(i).let { same += it; ordered += it }
            }
        }
        return ordered.map { g -> StopGroup(names[nameOf[g[0]]], regions[regionOf[g[0]]], g.map(::stop)) }
    }

    /** 사각형 안의 정류장. 너무 많으면 가운데에서 가까운 것부터 [limit]개. */
    fun within(south: Double, west: Double, north: Double, east: Double, limit: Int): List<BusStop> {
        val s = (south * SCALE).toInt(); val n = (north * SCALE).toInt()
        val w = (west * SCALE).toInt(); val e = (east * SCALE).toInt()
        val found = lat.indices.filter { lat[it] in s..n && lon[it] in w..e }
        val shown = if (found.size <= limit) found else {
            val c = GeoPoint((south + north) / 2, (west + east) / 2)
            found.sortedBy { distanceMeters(c, point(it)) }.take(limit)
        }
        return shown.map(::stop)
    }

    fun nearest(p: GeoPoint, maxMeters: Double): BusStop? {
        val dLat = maxMeters / METERS_PER_DEGREE * SCALE
        val dLon = dLat / cos(toRad(p.lat))
        val la = p.lat * SCALE; val lo = p.lon * SCALE
        return lat.indices.filter { abs(lat[it] - la) <= dLat && abs(lon[it] - lo) <= dLon }
            .map { it to distanceMeters(p, point(it)) }
            .filter { it.second <= maxMeters }.minByOrNull { it.second }?.let { stop(it.first) }
    }

    companion object {
        private const val SCALE = 1e5
        private const val METERS_PER_DEGREE = 111_000.0
        private const val MIN_NUMBER_DIGITS = 4
        /** 길 양쪽·교차로 모퉁이의 같은 이름 정류장을 한 줄로 묶는 거리 */
        private const val GROUP_METERS = 400.0
        /** 이름이 한 단계 덜 맞는 것은 이만큼 더 먼 것과 같게 본다 */
        private const val TIER_METERS = 30_000.0

        internal fun normalize(s: String): String = s.lowercase().filter { it.isLetterOrDigit() }

        fun of(stops: List<BusStop>, version: String = ""): BusStops {
            val regions = stops.map { it.region }.distinct()
            val names = stops.map { it.name }.distinct()
            val r = regions.withIndex().associate { it.value to it.index }
            val n = names.withIndex().associate { it.value to it.index }
            fun ints(f: (BusStop) -> Int) = IntArray(stops.size) { f(stops[it]) }
            return BusStops(version, regions, names, ints { (it.point.lat * SCALE).toInt() }, ints { (it.point.lon * SCALE).toInt() },
                ints { n.getValue(it.name) }, ints { r.getValue(it.region) }, ints { if (it.number.isEmpty()) 0 else "1${it.number}".toInt() })
        }

        fun parse(bytes: ByteArray): BusStops {
            require(bytes.decodeToString(0, 4) == "GBS1") { "unknown bus stop format" }
            var at = 4
            fun int(): Int {
                var v = 0; var shift = 0
                while (true) {
                    val b = bytes[at++].toInt()
                    v = v or ((b and 0x7F) shl shift)
                    if (b >= 0) return v
                    shift += 7
                }
            }
            fun signed(): Int = int().let { (it ushr 1) xor -(it and 1) }
            fun text(): String { val len = int(); return bytes.decodeToString(at, at + len).also { at += len } }
            val version = text()
            val regions = List(int()) { text() }
            val names = List(int()) { text() }
            val size = int()
            val lat = IntArray(size); val lon = IntArray(size); val name = IntArray(size); val region = IntArray(size); val number = IntArray(size)
            var la = 0; var lo = 0
            for (i in 0 until size) {
                la += signed(); lo += signed()
                lat[i] = la; lon[i] = lo; name[i] = int(); region[i] = int(); number[i] = int()
            }
            return BusStops(version, regions, names, lat, lon, name, region, number)
        }
    }
}
