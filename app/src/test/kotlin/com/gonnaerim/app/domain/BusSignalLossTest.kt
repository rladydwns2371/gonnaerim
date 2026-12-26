package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 버스(좌표 구간)에서 위치 신호가 끊겼을 때. */
class BusSignalLossTest {
    private val t0 = 1_000_000L
    private fun plan(km: Double) = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(km))
    private fun fix(km: Double, sec: Int, speed: Float? = null, acc: Float = 15f) =
        LocationFix(TestFixtures.pointNorth(km), acc, t0 + sec * 1000L, speed)

    /** [speed](m/s)로 [untilSec]까지 5초마다 위치를 받으며 달린다. */
    private fun ride(e: ProgressEngine, speed: Double, untilSec: Int, fromSec: Int = 0) {
        for (s in fromSec..untilSec step 5) e.onFix(fix(speed * s / 1000, s, speed.toFloat()))
    }

    private class Alerts(val e: ProgressEngine, val t0: Long) {
        var fired = setOf<String>()
        val log = mutableListOf<Pair<Int, AlertEvent>>()
        fun at(sec: Int) {
            val p = e.progressAt(t0 + sec * 1000L)
            fired = AlertPolicy.rearm(e, p, fired)
            for (ev in AlertPolicy.evaluate(e, p, fired)) { fired = fired + AlertPolicy.keysToRecord(ev); log += sec to ev }
        }
        fun arrivals() = log.filter { it.second.type == AlertType.ARRIVE }
    }

    @Test fun `신호가 끊기면 확인된 위치라고 하지 않고 추정으로 이어 간다`() {
        val e = ProgressEngine(plan(10.0), EngineState(startMs = t0))
        ride(e, 10.0, 300)
        val p = e.progressAt(t0 + 420_000)
        assertEquals(Confidence.ESTIMATED, p.confidence)
        assertTrue(p.uncertaintySeconds > 0)
        assertTrue("${p.alongMeters}", p.alongMeters in 3_600.0..4_250.0)
    }

    @Test fun `끊긴 채 도착해도 도착 전에 울리고 추정만으로 도착이라고 하지 않는다`() {
        for (speed in listOf(6.0, 10.0, 20.0)) {
            val km = speed * 1200 / 1000 // 20분 거리
            val e = ProgressEngine(plan(km), EngineState(startMs = t0))
            val a = Alerts(e, t0)
            ride(e, speed, 800)
            for (s in 800..1500 step 5) a.at(s)
            val (at, ev) = a.arrivals().single()
            assertTrue("$speed m/s: $at", at in 950..1170)
            assertTrue(ev.estimated)
            assertFalse(e.progressAt(t0 + 3_000_000).arrived)
        }
    }

    @Test fun `신호대기 중에 끊겨도 멈춘 것으로 보지 않는다`() {
        val e = ProgressEngine(plan(6.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        ride(e, 10.0, 300)
        for (s in 305..330 step 5) e.onFix(fix(3.0, s, 0f))
        for (s in 330..1000 step 5) a.at(s)
        assertTrue(a.arrivals().single().first < 700)
    }

    @Test fun `알림 직전에 끊기면 1분을 기다리지 않고 울린다`() {
        val e = ProgressEngine(plan(5.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        ride(e, 10.0, 415) // 850m 전, 알림은 750m 전
        for (s in 415..480 step 5) a.at(s)
        val (at, ev) = a.arrivals().single()
        assertTrue("$at", at <= 435)
        assertTrue(ev.estimated)
    }

    @Test fun `멈춰 있을 때 잠깐 끊겨도 앞으로 가지 않는다`() {
        val e = ProgressEngine(plan(5.0), EngineState(startMs = t0))
        ride(e, 10.0, 300)
        for (s in 305..400 step 5) e.onFix(fix(3.0, s, 0f))
        val p = e.progressAt(t0 + 440_000)
        assertEquals(Confidence.GPS, p.confidence)
        assertEquals(3_000.0, p.alongMeters, 30.0)
    }

    @Test fun `타기 전에 끊기면 달린다고 보지 않는다`() {
        val e = ProgressEngine(plan(3.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        for (s in 0..60 step 5) e.onFix(fix(0.0012 * s, s, 1.2f))
        for (s in 60..2400 step 30) a.at(s)
        assertEquals(Confidence.WAITING, e.progressAt(t0 + 600_000).confidence)
        assertTrue(a.log.isEmpty())
    }

    @Test fun `추정이 빨랐으면 신호가 돌아왔을 때 제때 다시 울린다`() {
        val e = ProgressEngine(plan(10.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        ride(e, 10.0, 300)
        for (s in 300..1000 step 5) a.at(s)
        assertEquals(1, a.arrivals().size)
        // 길이 막혀 아직 4km 지점이었다
        e.onFix(fix(4.0, 1005, 5f)); a.at(1005)
        assertEquals(Confidence.GPS, e.progressAt(t0 + 1_005_000).confidence)
        assertEquals(1, a.arrivals().size)
        for (s in 1010..1600 step 5) { e.onFix(fix(4.0 + (s - 1005) * 0.01, s, 10f)); a.at(s) }
        assertEquals(2, a.arrivals().size)
        assertFalse(a.arrivals().last().second.estimated)
    }

    @Test fun `부정확한 위치로 추정이 너무 앞서는 것을 막는다`() {
        val e = ProgressEngine(plan(10.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        ride(e, 10.0, 300)
        // 막혀서 3.5km 부근에 있다는 기지국 위치
        for (s in 300..1000 step 5) { if (s % 60 == 0 && s > 360) e.onFix(fix(3.5 + s * 0.00001, s, acc = 800f)); a.at(s) }
        assertTrue(a.log.isEmpty())
        assertEquals(Confidence.ESTIMATED, e.progressAt(t0 + 1_000_000).confidence)
    }

    @Test fun `아직이에요를 누르면 바로 또 울리지 않고 몇 분 뒤 다시 울린다`() {
        val e = ProgressEngine(plan(5.0), EngineState(startMs = t0))
        val a = Alerts(e, t0)
        ride(e, 10.0, 200)
        for (s in 200..500 step 5) a.at(s)
        assertEquals(1, a.arrivals().size)
        AlertPolicy.postpone(e, 1, t0 + 500_000)
        a.fired = AlertPolicy.undoFinal(1, a.fired)
        for (s in 500..600 step 5) a.at(s)
        assertEquals(1, a.arrivals().size)
        for (s in 600..750 step 5) a.at(s)
        assertEquals(2, a.arrivals().size)
    }

    @Test fun `지하철에서 내려 버스를 타기 전에 끊기면 버스가 간다고 보지 않는다`() {
        val x = TestFixtures.pointNorth(2.0)
        val plan = TripPlan.join(listOf(
            TestFixtures.network.toTripPlan(TestFixtures.network.route("a1", "x")!!),
            TripPlan.toPoint("우체국", x, GeoPoint(x.lat, x.lon + 0.0339)),
        ))
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        for (s in 0..190 step 5) e.onFix(fix(s * 0.01, s, 10f))
        val p = e.progressAt(t0 + 900_000)
        assertTrue(p.onFreeLeg)
        assertEquals(Confidence.WAITING, p.confidence)
        assertEquals(3_000.0, p.legTargetMeters, 60.0)
    }
}
