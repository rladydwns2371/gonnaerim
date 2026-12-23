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

    @Test fun `subway alerts prepare two stops before then ring once just after the previous station`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!)
        val log = simulate(plan, listOf(0.3, 0.8, 1.2, 1.6, 2.0, 2.2, 2.5, 2.7, 2.9, 3.0, 3.0, 3.0))
        assertEquals(listOf("라온:PREPARE", "라온:ARRIVE"), log)
    }

    @Test fun `transfer station gets its own alerts before destination`() {
        val plan = net.toTripPlan(net.route("a1", "b4")!!)
        val total = plan.totalMeters / 1000
        val kms = (1..40).map { total * it / 40 }
        val log = simulate(plan, kms)
        // 두 역짜리 구간에서 '2역 전'은 타자마자이므로 미리 알림을 생략한다
        assertEquals(listOf("다리역:ARRIVE", "사과:ARRIVE"), log)
        val oneStop = simulate(plan.copy(alerts = AlertSettings(earlyStops = 1)), kms)
        assertEquals(listOf("다리역:PREPARE", "다리역:ARRIVE", "사과:PREPARE", "사과:ARRIVE"), oneStop)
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

    @Test fun `early alert can be turned off`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!).copy(alerts = AlertSettings(earlyStops = 0))
        assertEquals(listOf("라온:ARRIVE"), simulate(plan, (1..30).map { it * 0.1 }))
    }

    /** 처음으로 ARRIVE가 울린 때 남은 거리(m) */
    private fun ringDistance(plan: TripPlan, speed: Float, stepM: Int = 20): Double {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        var m = 0
        while (m <= plan.totalMeters) {
            val now = t0 + 1000 + (m / speed * 1000).toLong()
            e.onFix(LocationFix(pointOnPlan(plan, m / 1000.0), 15f, now, speed))
            val p = e.progressAt(now)
            if (AlertPolicy.evaluate(e, p, emptySet()).any { it.type == AlertType.ARRIVE }) return plan.totalMeters - m
            m += stepM
        }
        return -1.0
    }

    @Test fun `subway final alert rings after leaving previous station and not before`() {
        val left = ringDistance(net.toTripPlan(net.route("a1", "a4")!!), 15f)
        assertTrue("$left", left in 500.0..900.0)
    }

    @Test fun `roomy final alert rings while entering the previous station`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!).copy(alerts = AlertSettings(roomy = true))
        val left = ringDistance(plan, 15f)
        assertTrue("$left", left in 1000.0..1500.0)
    }

    @Test fun `bus final alert distance widens with speed but stays bounded`() {
        val plan = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(6.0))
        val slow = ringDistance(plan, 4f)
        val fast = ringDistance(plan, 11f)
        val bus = ringDistance(plan, 25f)
        assertEquals(400.0, slow, 40.0)
        assertEquals(825.0, fast, 50.0)
        assertEquals(1000.0, bus, 50.0)
    }

    @Test fun `bus waiting in traffic far away does not ring`() {
        // 예전에는 예상 시간(거리÷속도)이 출렁여 멀리서도 울렸다
        val plan = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(6.0))
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        for (i in 0..40) {
            val now = t0 + 1000 + i * 5000L
            e.onFix(LocationFix(TestFixtures.pointNorth(3.0 + i * 0.001), 15f, now, if (i % 8 == 0) 20f else 0.2f))
            assertTrue(AlertPolicy.evaluate(e, e.progressAt(now), emptySet()).isEmpty())
        }
    }

    @Test fun `estimated final alert is rearmed when real location shows we are still far`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!)
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        val now = t0 + (plan.totalSeconds * 1000).toLong()
        val ev = AlertPolicy.evaluate(e, e.progressAt(now), emptySet()).single()
        assertTrue(ev.estimated)
        var fired = AlertPolicy.keysToRecord(ev).toSet()
        // 신호가 돌아와 보니 아직 1km 지점
        e.onFix(LocationFix(TestFixtures.pointNorth(1.0), 20f, now + 5_000))
        val p = e.progressAt(now + 5_000)
        fired = AlertPolicy.rearm(e, p, fired)
        assertTrue(AlertPolicy.evaluate(e, p, fired).none { it.type == AlertType.ARRIVE })
        // 실제로 가까워지면 다시 울린다
        e.onFix(LocationFix(TestFixtures.pointNorth(2.4), 20f, now + 120_000))
        val again = AlertPolicy.evaluate(e, e.progressAt(now + 120_000), fired)
        assertEquals(listOf(AlertType.ARRIVE), again.map { it.type })
        assertTrue(!again.single().estimated)
    }

    @Test fun `confirmed final alert is not rearmed after reaching the stop`() {
        val plan = net.toTripPlan(net.route("a1", "a4")!!)
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        e.onFix(LocationFix(TestFixtures.pointNorth(2.95), 20f, t0 + 300_000))
        val p = e.progressAt(t0 + 300_000)
        val fired = AlertPolicy.rearm(e, p, AlertPolicy.evaluate(e, p, emptySet()).flatMap { AlertPolicy.keysToRecord(it) }.toSet())
        assertTrue(AlertPolicy.reached(3, fired))
        assertEquals(fired, AlertPolicy.rearm(e, p.copy(alongMeters = 500.0), fired))
    }

    @Test fun `not yet lets the final alert ring again`() {
        val fired = setOf("3:ARRIVE", "3:EST", "3:PREPARE")
        assertEquals(setOf("3:PREPARE"), AlertPolicy.undoFinal(3, fired))
    }

    @Test fun `overshoot is detected only after passing close and driving away`() {
        fun run(kms: List<Double>, speed: Float): Boolean {
            val d = OvershootDetector(TestFixtures.pointNorth(3.0))
            return kms.mapIndexed { i, km -> d.onFix(LocationFix(TestFixtures.pointNorth(km), 20f, t0 + i * 20_000L, speed)) }.any { it }
        }
        assertTrue(run(listOf(2.0, 2.6, 3.0, 3.4, 3.7, 3.9), 14f))
        // 내려서 걸어가는 중
        assertTrue(!run(listOf(2.0, 2.6, 3.0, 3.4, 3.7, 3.9), 1.3f))
        // 아직 도착 전
        assertTrue(!run(listOf(0.5, 1.0, 1.5, 2.0), 14f))
        // 한 번 튄 위치
        assertTrue(!run(listOf(2.8, 3.0, 3.9, 3.0, 3.0), 14f))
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
