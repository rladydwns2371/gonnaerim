package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AlertPolicyTest {
    private val net = TestFixtures.network
    private val t0 = 5_000_000L

    /** 이동을 시뮬레이션하면서 울린 알림을 순서대로 기록한다(서비스와 같은 방식으로 fired 기록). */
    private fun simulate(plan: TripPlan, kms: List<Double>, stepSec: Int = 30): List<String> {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        val fired = linkedSetOf<String>()
        val log = mutableListOf<String>()
        kms.forEachIndexed { i, km ->
            val now = t0 + (i + 1) * stepSec * 1000L
            e.onFix(LocationFix(pointOnPlan(plan, km), 20f, now))
            val p = e.progressAt(now)
            for (ev in AlertPolicy.evaluate(e, p, fired)) {
                fired += AlertPolicy.keysToRecord(ev)
                log += "${ev.stop.name}:${ev.type}"
            }
        }
        return log
    }

    /** 경로를 따라 km 지점의 좌표 */
    private fun pointOnPlan(plan: TripPlan, km: Double): GeoPoint {
        val m = km * 1000
        val s = plan.stops
        for (i in 0 until s.lastIndex) {
            if (m <= s[i + 1].cumMeters) {
                val r = (m - s[i].cumMeters) / (s[i + 1].cumMeters - s[i].cumMeters)
                return GeoPoint(s[i].lat + (s[i + 1].lat - s[i].lat) * r, s[i].lon + (s[i + 1].lon - s[i].lon) * r)
            }
        }
        return s.last().point
    }

    @Test fun `subway alerts prepare one stop before then arrive, each once`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!)
        val log = simulate(plan, listOf(0.3, 0.8, 1.2, 1.6, 2.0, 2.2, 2.5, 2.7, 2.9, 3.0, 3.0, 3.0))
        assertEquals(listOf("라온:PREPARE", "라온:ARRIVE"), log)
    }

    @Test fun `transfer station gets its own alerts before destination`() {
        val plan = net.toTripPlan(net.route("a1", "b4")!!)
        val total = plan.totalMeters / 1000
        val kms = (1..40).map { total * it / 40 }
        val log = simulate(plan, kms)
        assertEquals(listOf("다리역:PREPARE", "다리역:ARRIVE", "사과:PREPARE", "사과:ARRIVE"), log)
    }

    @Test fun `jumping straight to destination fires arrive only`() {
        val plan = net.toTripPlan(net.route("a1", "a2")!!)
        val log = simulate(plan, listOf(0.95), stepSec = 200)
        assertEquals(listOf("나루:ARRIVE"), log)
    }

    @Test fun `estimated mode alerts without any gps`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!)
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        val fired = linkedSetOf<String>()
        val log = mutableListOf<String>()
        var sec = 0
        while (sec < plan.totalSeconds + 120) {
            val p = e.progressAt(t0 + sec * 1000L)
            assertEquals(Confidence.ESTIMATED, p.confidence)
            for (ev in AlertPolicy.evaluate(e, p, fired)) { fired += AlertPolicy.keysToRecord(ev); log += "${ev.type}@$sec" }
            sec += 10
        }
        assertEquals(2, log.size)
        assertTrue(log[0].startsWith("PREPARE"))
        assertTrue(log[1].startsWith("ARRIVE"))
        // 추정 도착 알림은 예상 도착 시각보다 먼저 울려야 한다
        val arriveAt = log[1].substringAfter("@").toInt()
        assertTrue(arriveAt < plan.totalSeconds)
    }

    @Test fun `point mode prepare and arrive`() {
        val plan = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(5.0))
        val log = simulate(plan, (1..50).map { it * 0.1 })
        assertEquals(listOf("집:PREPARE", "집:ARRIVE"), log)
    }

    @Test fun `already fired alerts are not repeated after restore`() {
        val plan = net.toTripPlan(net.route("a1", "a2")!!)
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        e.onFix(LocationFix(TestFixtures.pointNorth(0.95), 20f, t0 + 60_000))
        val p = e.progressAt(t0 + 60_000)
        val fired = setOf(AlertEvent.key(1, AlertType.ARRIVE), AlertEvent.key(1, AlertType.PREPARE))
        assertTrue(AlertPolicy.evaluate(ProgressEngine(plan, e.state), p, fired).isEmpty())
    }
}
