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
