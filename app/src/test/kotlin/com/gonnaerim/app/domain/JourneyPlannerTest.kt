package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class JourneyPlannerTest {
    private val net = TestFixtures.network
    private val planner = JourneyPlanner(net)
    private fun station(id: String) = net.stations.getValue(id).let { Spot(it.name, it.point, it.id) }
    private fun near(id: String, dLat: Double, dLon: Double) = net.stations.getValue(id).point.let { Spot("여기", GeoPoint(it.lat + dLat, it.lon + dLon)) }

    @Test fun `transfer is filled in automatically`() {
        val best = planner.suggest(near("a1", -0.002, 0.0), station("b4")).first()
        assertEquals(listOf("가산", "나루", "다리역", "바다", "사과"), best.plan.stops.map { it.name })
        assertEquals(1, best.transfers)
        assertTrue(best.usesRail)
    }

    @Test fun `station destination prefers rail but still offers direct`() {
        val o = planner.suggest(near("a1", 0.0, 0.0), station("a4"))
        assertTrue(o.first().usesRail)
        assertEquals(RouteKind.DIRECT, o.last().kind)
        assertFalse(o.last().usesRail)
        assertEquals(1, o.count { it.kind == RouteKind.DIRECT })
    }

    @Test fun `place near a station ends at that station with a walk note`() {
        val place = near("a4", 0.0, 0.006) // 라온역에서 약 530m
        val rail = planner.suggest(near("a1", 0.0, 0.0), place).first { it.usesRail }
        assertEquals("라온", rail.plan.destination.name)
        assertEquals(530.0, rail.walkToDestMeters, 30.0)
    }

    @Test fun `place a bus ride away from the station offers a bus leg next to walking`() {
        val place = near("a4", 0.0, 0.0102) // 라온역에서 약 900m
        val o = planner.suggest(near("a1", 0.0, 0.0), place)
        val bus = o.single { it.kind == RouteKind.RAIL_BUS }
        assertEquals(listOf("가산", "나루", "다리역", "라온", "여기"), bus.plan.stops.map { it.name })
        assertEquals(StopKind.TRANSFER, bus.plan.stops[3].kind)
        assertTrue(bus.plan.segmentIsFree(3))
        assertFalse(bus.plan.segmentIsFree(2))
        assertEquals(900.0, bus.plan.totalMeters - bus.plan.stops[3].cumMeters, 30.0)
        assertEquals(0.0, bus.walkToDestMeters, 0.0)
        // 꽤 걸어야 하면 버스를 먼저, 걷는 길도 남긴다
        val walk = o.first { it.usesRail && it.walkToDestMeters > 0 }
        assertTrue(o.indexOf(bus) < o.indexOf(walk))
        assertTrue(bus.totalSeconds < walk.totalSeconds)
    }

    @Test fun `short walk stays first and very short walk has no bus option`() {
        val middle = planner.suggest(near("a1", 0.0, 0.0), near("a4", 0.0, 0.006)).filter { it.usesRail } // 약 530m
        assertTrue(middle.first().walkToDestMeters > 0)
        assertTrue(middle.any { it.kind == RouteKind.RAIL_BUS })
        val close = planner.suggest(near("a1", 0.0, 0.0), near("a4", 0.0, 0.0034)) // 약 300m
        assertTrue(close.none { it.kind == RouteKind.RAIL_BUS })
        assertTrue(planner.suggest(station("a1"), station("a4")).none { it.kind == RouteKind.RAIL_BUS })
    }

    @Test fun `place far from stations continues by bus`() {
        val place = near("a4", 0.03, 0.0) // 라온역에서 북쪽 약 3.3km
        val rail = planner.suggest(near("a1", 0.0, 0.0), place).first { it.usesRail }
        assertEquals("여기", rail.plan.destination.name)
        assertEquals(TripMode.MIXED, rail.plan.mode)
        assertTrue(rail.plan.segmentIsFree(rail.plan.stops.lastIndex - 1))
    }

    @Test fun `chosen transfer point is respected`() {
        val o = planner.suggest(station("a1"), station("b4"), vias = listOf(station("a4")))
        val stops = o.first().plan.stops
        assertTrue(stops.first { it.name == "라온" }.kind == StopKind.TRANSFER)
        assertEquals("사과", stops.last().name)
        assertTrue(o.none { it.kind == RouteKind.DIRECT })
    }

    @Test fun `no pointless ride when walking is as short`() {
        // 가산역에서 500m 떨어진 곳 → 가산역에서 반대로 700m 떨어진 장소: 한 역 타고 돌아올 이유가 없다
        val o = planner.suggest(near("a1", 0.0045, 0.0), near("a1", 0.0045, 0.008))
        assertTrue(o.none { it.usesRail })
        assertTrue(planner.suggest(near("a1", 0.0, 0.0), near("a1", 0.001, 0.0)).isEmpty())
    }

    @Test fun `already at the destination gives no route`() {
        assertTrue(planner.suggest(station("a1"), station("a1")).isEmpty())
    }
}
