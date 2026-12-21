package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressEngineTest {
    private val net = TestFixtures.network
    private val plan = net.toTripPlan(net.route("a1", "a4")!!) // 3km, 3구간
    private val t0 = 1_000_000L

    private fun engine() = ProgressEngine(plan, EngineState(startMs = t0))
    private fun fix(km: Double, sec: Int, acc: Float = 20f) =
        LocationFix(TestFixtures.pointNorth(km), acc, t0 + sec * 1000L)

    @Test fun `gps fix is projected along route`() {
        val e = engine()
        assertTrue(e.onFix(fix(1.5, 120)))
        val p = e.progressAt(t0 + 125_000)
        assertEquals(Confidence.GPS, p.confidence)
        assertEquals(0.5, p.fraction, 0.02)
        assertEquals(1, p.passedIndex) // 나루 통과
        assertEquals(2, p.stopsRemaining)
    }

    @Test fun `no signal falls back to time estimate`() {
        val e = engine()
        // 위치 신호 없이 첫 구간 예상시간만큼 경과
        val firstSegment = plan.stops[1].cumSeconds
        val p = e.progressAt(t0 + (firstSegment * 1000).toLong())
        assertEquals(Confidence.ESTIMATED, p.confidence)
        assertEquals(1, p.passedIndex)
    }

    @Test fun `estimate continues from last gps anchor after signal loss`() {
        val e = engine()
        e.onFix(fix(1.0, 100))
        val stale = e.progressAt(t0 + 100_000 + ProgressEngine.FRESH_FIX_MS + 1)
        assertEquals(Confidence.ESTIMATED, stale.confidence)
        assertTrue(stale.alongMeters > 1000.0)
    }

    @Test fun `inaccurate fix is rejected`() {
        val e = engine()
        assertFalse(e.onFix(fix(1.0, 60, acc = 900f)))
    }

    @Test fun `teleport jump is rejected`() {
        val e = engine()
        assertTrue(e.onFix(fix(0.2, 60)))
        assertFalse(e.onFix(fix(2.8, 62))) // 2.6km in 2s
    }

    @Test fun `small backward jitter does not move progress back`() {
        val e = engine()
        e.onFix(fix(2.0, 200))
        e.onFix(fix(1.9, 210))
        assertEquals(2000.0, e.progressAt(t0 + 211_000).alongMeters, 30.0)
    }

    @Test fun `gps corrects an estimate that ran ahead`() {
        val e = engine()
        e.progressAt(t0 + 600_000) // 추정상 이미 도착
        assertTrue(e.onFix(fix(1.0, 600)))
        assertEquals(1000.0, e.progressAt(t0 + 601_000).alongMeters, 30.0)
    }

    @Test fun `manual anchor moves to chosen stop`() {
        val e = engine()
        e.anchorAtStop(2, t0 + 10_000)
        val p = e.progressAt(t0 + 10_000)
        assertEquals(2, p.passedIndex)
    }

    @Test fun `state survives serialization roundtrip`() {
        val e = engine()
        e.onFix(fix(1.2, 100))
        val restored = ProgressEngine(plan, e.state)
        assertEquals(e.progressAt(t0 + 101_000), restored.progressAt(t0 + 101_000))
    }

    @Test fun `point mode uses straight distance and speed`() {
        val pp = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(2.0))
        val e = ProgressEngine(pp, EngineState(startMs = t0))
        assertEquals(Confidence.WAITING, e.progressAt(t0).confidence)
        e.onFix(LocationFix(TestFixtures.pointNorth(1.0), 15f, t0 + 100_000, speedMps = 10f))
        val p = e.progressAt(t0 + 100_500)
        assertEquals(0.5, p.fraction, 0.01)
        assertEquals(100.0, p.remainingSeconds, 5.0)
        assertFalse(p.arrived)
        e.onFix(LocationFix(TestFixtures.pointNorth(1.95), 15f, t0 + 200_000, speedMps = 10f))
        assertTrue(e.progressAt(t0 + 200_000).arrived)
    }
}

class StuckFixTest {
    private val net = TestFixtures.network
    private val plan = net.toTripPlan(net.route("a1", "a4")!!)
    private val t0 = 2_000_000L

    @Test fun `repeated identical fixes after moving switch to estimate`() {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        // 출발 후 움직임 확인
        e.onFix(LocationFix(TestFixtures.pointNorth(0.0), 20f, t0 + 10_000))
        e.onFix(LocationFix(TestFixtures.pointNorth(0.5), 20f, t0 + 60_000))
        // 지하: 같은 좌표만 계속 보고됨
        for (i in 1..30) e.onFix(LocationFix(TestFixtures.pointNorth(0.5), 20f, t0 + 60_000 + i * 10_000L))
        val p = e.progressAt(t0 + 360_000)
        assertEquals(Confidence.ESTIMATED, p.confidence)
        assertTrue(p.alongMeters > 1000.0)
    }

    @Test fun `fix far ahead after stale repeated fixes is accepted`() {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        e.onFix(LocationFix(TestFixtures.pointNorth(0.0), 20f, t0 + 10_000))
        e.onFix(LocationFix(TestFixtures.pointNorth(0.3), 20f, t0 + 40_000))
        // 터널: 같은 좌표가 120초 동안 반복
        for (i in 1..12) e.onFix(LocationFix(TestFixtures.pointNorth(0.3), 20f, t0 + 40_000 + i * 10_000L))
        // 신호 복귀: 10초 뒤 2km 앞(직전 반복 좌표 기준으론 200m/s지만, 마지막 실제 이동 기준으론 ~15m/s)
        assertTrue(e.onFix(LocationFix(TestFixtures.pointNorth(2.3), 20f, t0 + 170_000)))
        assertEquals(Confidence.GPS, e.progressAt(t0 + 171_000).confidence)
    }

    @Test fun `standing still before departure does not estimate`() {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        for (i in 1..40) e.onFix(LocationFix(TestFixtures.pointNorth(0.0), 20f, t0 + i * 10_000L))
        val p = e.progressAt(t0 + 401_000)
        assertEquals(Confidence.GPS, p.confidence)
        assertEquals(0, p.passedIndex)
    }

    @Test fun `first fix clears awaiting flag`() {
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        assertTrue(e.progressAt(t0 + 1_000).awaitingFirstFix)
        e.onFix(LocationFix(TestFixtures.pointNorth(0.0), 20f, t0 + 2_000))
        assertFalse(e.progressAt(t0 + 3_000).awaitingFirstFix)
    }
}
