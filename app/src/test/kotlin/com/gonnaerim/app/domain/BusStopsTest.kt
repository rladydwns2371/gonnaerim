package com.gonnaerim.app.domain

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BusStopsTest {
    private val here = GeoPoint(37.5, 127.0)
    private fun north(m: Double) = GeoPoint(37.5 + m / 111_195.0, 127.0)
    private fun stop(name: String, m: Double, no: String = "", region: String = "서울특별시") = BusStop(name, north(m), region, no)

    private val stops = BusStops.of(
        listOf(
            stop("시청", 300_000.0, "11111", "부산광역시"),
            stop("시청앞", 500.0, "02001"),
            stop("시청앞", 540.0, "02002"),
            stop("구 시청앞", 900.0, "02003"),
            stop("한빛 아파트.정문", 2_000.0),
            stop("시청앞", 30_000.0, "39001", "경기도 수원시"),
        ),
    )

    @Test fun `both sides of a road become one result, nearest first`() {
        val g = stops.search("시청앞", here)
        assertEquals("시청앞", g[0].name)
        assertEquals(listOf("02001", "02002"), g[0].stops.map { it.number })
        assertEquals("같은 이름이라도 멀면 다른 결과", 1, g.count { it.name == "시청앞" && it.stops.size == 1 })
    }

    @Test fun `a nearby partial match beats an exact match across the country`() {
        assertEquals("시청앞", stops.search("시청", here).first().name)
        assertEquals("시청", stops.search("시청", null).first().name)
    }

    @Test fun `spaces and punctuation do not matter`() {
        assertEquals("한빛 아파트.정문", stops.search("한빛아파트 정문", here).single().name)
        assertTrue(stops.search(" . ", here).isEmpty())
    }

    @Test fun `stop number finds the exact stop and keeps leading zeros`() {
        assertEquals("02002", stops.search("02-002", here).single().stops.single().number)
        assertTrue("짧은 숫자는 번호로 보지 않는다", stops.search("02", here).isEmpty())
    }

    @Test fun `stops in an area are limited to the ones nearest its centre`() {
        val all = stops.within(37.5, 126.9, 37.51, 127.1, limit = 10)
        assertEquals(3, all.size)
        val few = stops.within(37.5, 126.9, 37.51, 127.1, limit = 2)
        assertEquals(setOf("02001", "02002"), few.map { it.number }.toSet())
    }

    @Test fun `nearest respects the radius`() {
        assertEquals("02001", stops.nearest(here, 600.0)!!.number)
        assertNull(stops.nearest(here, 100.0))
    }

    @Test fun `bundled stops cover the whole country`() {
        val b = BusStops.parse(File("src/main/assets/busstops.bin").readBytes())
        assertTrue(b.size > 200_000)
        assertTrue(Regex("\\d{4}-\\d{2}-\\d{2}").matches(b.version))
        val seolleung = b.search("선릉역", GeoPoint(37.5045, 127.049))
        assertEquals("선릉역", seolleung.first().name)
        assertTrue(distanceMeters(seolleung.first().stops.first().point, GeoPoint(37.5045, 127.049)) < 500)
        assertEquals("선릉역", b.search("23218", null).first().name)
        // 올린 기관이 아니라 실제 위치의 지역이어야 한다
        assertEquals(setOf("서울특별시"), seolleung.first().stops.map { it.region }.toSet())
        for ((p, region) in listOf(GeoPoint(37.4979, 127.0276) to "서울특별시", GeoPoint(37.5665, 126.978) to "서울특별시", GeoPoint(37.4563, 126.7052) to "인천광역시",
            GeoPoint(37.3947, 127.1112) to "경기도 성남시", GeoPoint(37.2636, 127.0286) to "경기도 수원시", GeoPoint(35.1577, 129.0591) to "부산광역시"))
            assertEquals(region, b.nearest(p, 500.0)!!.region)
        // 서울·부산·제주 도심 어디서든 가까운 정류장이 있다
        for (p in listOf(GeoPoint(37.5665, 126.978), GeoPoint(35.1577, 129.0591), GeoPoint(33.4996, 126.5312), GeoPoint(37.2636, 127.0286)))
            assertTrue("$p", b.nearest(p, 500.0) != null)
        assertTrue("버스가 서지 않는 지점은 고를 수 없어야 한다", b.search("미정차", null).isEmpty())
        // 기관마다 따로 올린 같은 정류장이 겹쳐 보이지 않는다
        val shown = b.within(37.5000, 127.0450, 37.5090, 127.0550, limit = 500)
        val twins = shown.groupBy { it.number }.filter { (no, l) -> no.isNotEmpty() && l.size > 1 }
        assertTrue("$twins", twins.isEmpty())
    }
}
