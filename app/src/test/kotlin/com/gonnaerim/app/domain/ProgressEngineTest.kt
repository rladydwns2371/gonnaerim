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
        // 지상 승강장에서 기다리는 중: 좌표가 조금씩 흔들린다
        for (i in 1..40) e.onFix(LocationFix(TestFixtures.pointNorth(0.005 * (i % 3)), 20f, t0 + i * 10_000L))
        val p = e.progressAt(t0 + 401_000)
        assertTrue(p.beforeDeparture)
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

/** 1차 실사용에서 드러난 문제: 승강장 대기, 지하 신호 끊김, 부정확한 위치. */
class UndergroundTest {
    private val net = TestFixtures.network
    private val plan = net.toTripPlan(net.route("a1", "a4")!!)
    private val t0 = 3_000_000L
    private val first = plan.stops[1].cumSeconds
    private fun engine() = ProgressEngine(plan, EngineState(startMs = t0))
    private fun fix(km: Double, sec: Int, acc: Float = 20f) = LocationFix(TestFixtures.pointNorth(km), acc, t0 + sec * 1000L)
    private fun at(sec: Number) = t0 + (sec.toDouble() * 1000).toLong()

    @Test fun `waiting on the platform is not counted as riding`() {
        val e = engine()
        e.onFix(fix(0.0, 0))
        // 신호가 끊긴 지 100초: 아직 승강장
        val waiting = e.progressAt(at(100))
        assertTrue(waiting.beforeDeparture)
        assertEquals(0.0, waiting.alongMeters, 1.0)
        // 기다린 뒤 한 역 시간이 지나야 첫 역
        val rode = e.progressAt(at(ProgressEngine.BOARD_WAIT_S + first + 1))
        assertFalse(rode.beforeDeparture)
        assertEquals(1, rode.passedIndex)
    }

    @Test fun `setting a destination while already riding does not wait on the platform`() {
        val e = engine()
        // 앞 역에서 달려와 첫 역에 들어서는 중에 앱을 켰고, 곧 신호가 끊겼다
        e.onFix(LocationFix(TestFixtures.pointNorth(-0.4), 20f, at(0), 16f))
        e.onFix(LocationFix(TestFixtures.pointNorth(-0.1), 20f, at(20), 14f))
        val p = e.progressAt(at(20 + first + 5))
        assertFalse(p.beforeDeparture)
        assertEquals(1, p.passedIndex)
        // 걸어서 역으로 가는 중이면 여전히 기다리는 상태
        val w = engine()
        w.onFix(LocationFix(TestFixtures.pointNorth(-0.3), 20f, at(0), 1.4f))
        assertTrue(w.progressAt(at(30)).beforeDeparture)
    }

    @Test fun `near zero reported speed does not hide real movement`() {
        // 융합 위치는 크게 움직이면서도 속도를 0에 가깝게 보고할 때가 있다: 그래도 출발을 알아채야 첫 역 알림이 늦지 않는다
        val e = engine()
        for (i in 0..3) e.onFix(LocationFix(TestFixtures.pointNorth(i * 0.2), 5f, at(i * 6L), 6e-8f))
        assertFalse(e.progressAt(at(18)).beforeDeparture)
    }

    @Test fun `express train at 180 kmh is not treated as a location jump`() {
        val e = engine()
        for (i in 0..8) assertTrue("fix $i", e.onFix(LocationFix(TestFixtures.pointNorth(i * 0.21), 10f, at(i * 4L), null)))
    }

    @Test fun `consistent movement is believed again after a jump is rejected`() {
        val e = engine()
        e.onFix(LocationFix(TestFixtures.pointNorth(0.0), 10f, at(0), null))
        // 먼 곳으로 튄 한 점은 버린다
        assertFalse(e.onFix(LocationFix(TestFixtures.pointNorth(3.0), 10f, at(4), null)))
        // 같은 자리만 반복되는 틀린 위치는 계속 버린다
        assertFalse(e.onFix(LocationFix(TestFixtures.pointNorth(3.0), 10f, at(8), null)))
        // 그 근처에서 자연스럽게 이어 달리면 그쪽이 진짜다
        val used = (1..4).map { e.onFix(LocationFix(TestFixtures.pointNorth(3.0 + it * 0.08), 10f, at(8 + it * 4L), null)) }
        assertTrue(used.last())
    }

    @Test fun `just boarded button starts the ride clock right away`() {
        val e = engine()
        e.onFix(fix(0.0, 0))
        e.anchorAtStop(0, at(30))
        val p = e.progressAt(at(30 + first + 1))
        assertFalse(p.beforeDeparture)
        assertEquals(1, p.passedIndex)
    }

    @Test fun `position keeps moving during the first minute without signal`() {
        val e = engine()
        e.onFix(fix(0.0, 0)); e.onFix(fix(0.5, 40)); e.onFix(fix(1.0, 80))
        val p = e.progressAt(at(120))
        assertTrue("${p.alongMeters}", p.alongMeters > 1150.0)
    }

    @Test fun `alert during a short signal gap is marked as estimated`() {
        val e = engine()
        e.onFix(fix(0.0, 0)); e.onFix(fix(1.0, 60)); e.onFix(fix(2.0, 120))
        val p = e.progressAt(at(175))
        assertTrue(p.deadReckoned)
        val ev = AlertPolicy.evaluate(e, p, emptySet()).single { it.type == AlertType.ARRIVE }
        assertTrue(ev.estimated)
        assertFalse(e.progressAt(at(121)).deadReckoned)
    }

    @Test fun `coarse fix pulls a wrong estimate into its range only`() {
        val e = engine()
        e.onFix(fix(0.0, 0)); e.onFix(fix(0.5, 40)); e.onFix(fix(1.0, 80))
        // 범위 안: 아무것도 바꾸지 않는다
        val before = e.progressAt(at(140)).alongMeters
        e.onFix(fix(before / 1000, 140, acc = 800f))
        assertEquals(before, e.progressAt(at(140)).alongMeters, 1.0)
        // 추정은 거의 도착인데 기지국은 1km 지점(±500m) → 늦춘다
        val far = at(400)
        assertTrue(e.progressAt(far).alongMeters > 2500)
        e.onFix(LocationFix(TestFixtures.pointNorth(1.01), 500f, far))
        assertEquals(1510.0, e.progressAt(far).alongMeters, 40.0)
        assertEquals(Confidence.ESTIMATED, e.progressAt(far).confidence)
    }

    @Test fun `repeated backward fixes correct a wrong anchor`() {
        val e = engine()
        e.onFix(fix(2.5, 100))
        val real = listOf(0.8, 0.85, 0.9, 0.95)
        real.forEachIndexed { i, km -> e.onFix(fix(km, 160 + i * 10)) }
        assertEquals(950.0, e.progressAt(at(191)).alongMeters, 40.0)
    }

    @Test fun `estimate alone never claims arrival`() {
        val e = engine()
        e.onFix(fix(0.0, 0))
        val p = e.progressAt(at(3600))
        assertEquals(Confidence.ESTIMATED, p.confidence)
        assertFalse(p.arrived)
        assertTrue(p.uncertaintySeconds > 0)
    }

    @Test fun `fully underground ride rings before the real arrival even when the train runs early or late`() {
        // 승강장 대기 0~4분, 운행 속도 ±15%: 실제 도착 전에 울려야 하고, 너무 일찍(3분 초과) 울리지 않아야 한다
        for (wait in listOf(0, 60, 120)) for (pace in listOf(0.9, 1.0, 1.1)) {
            val e = engine()
            e.onFix(fix(0.0, 0))
            if (wait == 0) e.anchorAtStop(0, t0) // 방금 탔어요
            var s = 0
            while (true) {
                val p = e.progressAt(at(s))
                if (AlertPolicy.evaluate(e, p, emptySet()).any { it.type == AlertType.ARRIVE }) break
                s += 2
            }
            val real = wait + plan.totalSeconds * pace
            assertTrue("wait=$wait pace=$pace rang=$s real=$real", s < real + 1)
        }
    }
}
