package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SubwayNetworkTest {
    private val net = TestFixtures.network

    @Test fun `direct route has no transfer`() {
        val r = net.route("a1", "a4")!!
        assertEquals(1, r.legs.size)
        assertEquals(listOf("가산", "나루", "다리역", "라온"), r.legs[0].stations.map { it.name })
        assertEquals(3, r.stationCount)
    }

    @Test fun `route with one transfer`() {
        val r = net.route("a1", "b4")!!
        assertEquals(1, r.transferCount)
        assertEquals("A", r.legs[0].line.id)
        assertEquals("B", r.legs[1].line.id)
        assertEquals("다리역", r.legs[0].stations.last().name)
        assertEquals("다리역", r.legs[1].stations.first().name)
    }

    @Test fun `reverse direction works`() {
        val r = net.route("a4", "a1")!!
        assertEquals("라온", r.legs[0].stations.first().name)
        assertEquals("가산", r.legs[0].stations.last().name)
    }

    @Test fun `same or unknown station returns null`() {
        assertNull(net.route("a1", "a1"))
        assertNull(net.route("a1", "zzz"))
    }

    @Test fun `trip plan marks transfer and destination once`() {
        val plan = net.toTripPlan(net.route("a1", "b4")!!)
        assertEquals(listOf("가산", "나루", "다리역", "바다", "사과"), plan.stops.map { it.name })
        assertEquals(StopKind.BOARD, plan.stops[0].kind)
        assertEquals(StopKind.TRANSFER, plan.stops[2].kind)
        assertEquals(StopKind.DESTINATION, plan.stops[4].kind)
        assertEquals(listOf(2, 4), plan.alertStopIndices)
        // 누적 시간은 환승 비용을 포함하고 단조 증가
        assertTrue(plan.stops.zipWithNext().all { (a, b) -> b.cumSeconds > a.cumSeconds })
        assertTrue(plan.stops[3].cumSeconds - plan.stops[2].cumSeconds > SubwayNetwork.TRANSFER_SECONDS)
    }

    @Test fun `search matches name, suffix and chosung`() {
        assertEquals("다리역", net.search("다리")[0].name)
        assertEquals("다리역", net.search("다리역")[0].name)
        assertEquals("바다", net.search("ㅂㄷ")[0].name)
        assertTrue(net.search("").isEmpty())
    }

    @Test fun `transfer station lists both lines`() {
        val x = net.stations.getValue("x")
        assertEquals(setOf("A", "B"), x.lineIds.toSet())
    }

    @Test fun `nearest station`() {
        val n = net.nearest(TestFixtures.pointNorth(0.9), 1)[0]
        assertEquals("나루", n.first.name)
    }
}
