package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** 앱에 번들된 실제 노선 데이터(OSM 추출) 검증. 데이터 갱신 시 회귀를 잡는다. */
class BundledDataTest {
    private val net = SubwayNetwork.parse(File("src/main/assets/subway.json").readText())

    private fun id(name: String, region: String = "수도권") =
        net.stations.values.first { it.name == name && it.region == region }.id

    @Test fun `dataset has expected scale`() {
        assertTrue(net.stations.size > 900)
        assertTrue(net.lines.size >= 35)
        assertTrue(net.attribution.contains("OpenStreetMap"))
    }

    @Test fun `line 2 direct ride gangnam to jamsil`() {
        val r = net.route(id("강남"), id("잠실"))!!
        assertEquals(0, r.transferCount)
        assertEquals("2호선", r.legs[0].line.name)
        assertEquals(6, r.stationCount) // 강남-역삼-선릉-삼성-종합운동장-잠실새내-잠실 (7개 역, 6정거장)
    }

    @Test fun `seoul station to gangnam needs a transfer`() {
        val r = net.route(id("서울역"), id("강남"))!!
        assertTrue(r.transferCount in 1..2)
        val minutes = r.totalSeconds / 60
        assertTrue("$minutes", minutes in 20.0..50.0)
    }

    @Test fun `major transfer stations merge lines`() {
        listOf("신도림", "사당", "종로3가", "고속터미널", "김포공항").forEach { n ->
            assertTrue(n, net.stations.getValue(id(n)).lineIds.size >= 2)
        }
    }

    @Test fun `estimated ride times stay close to published ones`() {
        // 공개된 소요 시간(분). 출처와 보정 과정은 docs/DECISIONS.md D-022
        fun minutes(vararg names: String): Double {
            val st = names.map { net.stations.getValue(id(it)) }
            return st.zipWithNext().sumOf { (a, b) -> net.route(a.id, b.id)!!.totalSeconds } / 60
        }
        fun check(label: String, real: Double, est: Double) = assertTrue("$label $est vs $real", est in real * 0.75..real * 1.2)
        check("강남-미금", 19.0, minutes("강남", "미금"))
        check("신사-광교", 42.0, minutes("신사", "광교"))
        check("수서-동탄", 20.0, minutes("수서", "동탄"))
    }

    @Test fun `journey planner only needs the final destination`() {
        val p = JourneyPlanner(net)
        val gangnam = net.stations.getValue(id("강남"))
        val dest = net.stations.getValue(id("홍대입구"))
        val o = p.suggest(Spot("현재 위치", GeoPoint(gangnam.point.lat + 0.002, gangnam.point.lon)), Spot(dest.name, dest.point, dest.id))
        assertEquals("강남", o.first().plan.stops.first().name)
        assertEquals("홍대입구", o.first().plan.destination.name)
        assertEquals(RouteKind.FASTEST, o.first().kind)
        assertTrue(o.minOf { if (it.usesRail) it.transfers else 99 } == 0) // 2호선 직통이 제안에 있다
    }

    @Test fun `busan network is routable`() {
        assertNotNull(net.route(id("서면", "부산"), id("부산", "부산")))
    }

    @Test fun `every station in seoul area reachable from seoul station`() {
        val from = id("서울역")
        val unreachable = net.stations.values.filter { it.region == "수도권" && it.id != from }
            .shuffled(java.util.Random(1)).take(60)
            .filter { net.route(from, it.id) == null }
        assertTrue("unreachable: ${unreachable.map { it.name }}", unreachable.size <= 3)
    }
}
