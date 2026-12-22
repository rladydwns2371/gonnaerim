package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 지하철 구간과 좌표 구간(버스·도보)을 이어 붙인 이동. */
class MixedTripTest {
    private val net = TestFixtures.network
    private val t0 = 1_000_000L
    private val lat0 = TestFixtures.LAT0
    private val lon0 = TestFixtures.LON0
    private val step = TestFixtures.STEP
    private val x = GeoPoint(lat0 + 2 * step, lon0) // 다리역

    /** 동쪽으로 km만큼(위도 37.5 기준 경도 0.0113 ≈ 1km) */
    private fun eastOfX(km: Double) = GeoPoint(x.lat, x.lon + 0.0113 * km)

    /** 가산 → 다리역(지하철 2km) → 다리역 동쪽 [km] 지점(버스) */
    private fun subwayThenBus(km: Double = 2.0): TripPlan = TripPlan.join(listOf(
        net.toTripPlan(net.route("a1", "x")!!),
        TripPlan.toPoint("우체국", x, eastOfX(km)),
    ))

    private fun fixAt(p: GeoPoint, sec: Int, acc: Float = 20f) = LocationFix(p, acc, t0 + sec * 1000L)

    /** 서비스처럼 틱마다 알림을 평가하고, 울린 알림 키를 순서대로 돌려준다. */
    private class Runner(val engine: ProgressEngine) {
        val fired = mutableSetOf<String>()
        val rung = mutableListOf<String>()
        fun at(ms: Long): TripProgress {
            val p = engine.progressAt(ms)
            val events = AlertPolicy.evaluate(engine, p, fired)
            events.forEach { fired += AlertPolicy.keysToRecord(it) }
            if (events.isNotEmpty()) rung += AlertPolicy.mostUrgent(events).key
            return p
        }
    }

    @Test fun `join keeps stations and marks the leg change`() {
        val plan = subwayThenBus()
        assertEquals(TripMode.MIXED, plan.mode)
        assertEquals(listOf("가산", "나루", "다리역", "우체국"), plan.stops.map { it.name })
        assertEquals(listOf(StopKind.BOARD, StopKind.PASS, StopKind.TRANSFER, StopKind.DESTINATION), plan.stops.map { it.kind })
        assertFalse(plan.segmentIsFree(0)); assertFalse(plan.segmentIsFree(1)); assertTrue(plan.segmentIsFree(2))
        assertEquals(listOf(2, 3), plan.alertStopIndices)
        assertEquals(listOf(2, 3), plan.legEnds)
        val busSeconds = plan.stops[3].cumSeconds - plan.stops[2].cumSeconds
        assertEquals(TripPlan.LEG_CHANGE_SECONDS + 2000.0 / TripPlan.POINT_MODE_DEFAULT_SPEED_MPS, busSeconds, 20.0)
    }

    @Test fun `far apart legs get a walking connector`() {
        // 버스로 나루역 동쪽 400m에 내린 뒤 나루역에서 지하철
        val busStop = GeoPoint(lat0 + step, lon0 + 0.0113 * 0.4)
        val plan = TripPlan.join(listOf(
            TripPlan.toPoint("정류장", TestFixtures.pointNorth(-1.0), busStop),
            net.toTripPlan(net.route("a2", "a4")!!),
        ))
        assertEquals(listOf("출발", "정류장", "나루", "다리역", "라온"), plan.stops.map { it.name })
        assertEquals(StopKind.TRANSFER, plan.stops[1].kind)
        assertEquals(StopKind.PASS, plan.stops[2].kind)
        assertTrue(plan.segmentIsFree(0)); assertTrue(plan.segmentIsFree(1)); assertFalse(plan.segmentIsFree(2))
    }

    @Test fun `subway leg hands off to bus leg near the transfer station`() {
        val plan = subwayThenBus()
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        e.onFix(fixAt(TestFixtures.pointNorth(1.0), 100))
        val onSubway = e.progressAt(t0 + 101_000)
        assertFalse(onSubway.onFreeLeg)
        assertEquals(2, onSubway.legTargetIndex)

        e.onFix(fixAt(TestFixtures.pointNorth(1.9), 200)) // 다리역 100m 앞
        val atTransfer = e.progressAt(t0 + 201_000)
        assertTrue(atTransfer.onFreeLeg)
        assertEquals(3, atTransfer.legTargetIndex)

        e.onFix(fixAt(eastOfX(0.5), 400))
        val onBus = e.progressAt(t0 + 401_000)
        assertEquals(Confidence.GPS, onBus.confidence)
        assertEquals(1500.0, onBus.legTargetMeters, 40.0)
        assertFalse(onBus.arrived)

        e.onFix(fixAt(eastOfX(1.95), 700))
        assertTrue(e.progressAt(t0 + 701_000).arrived)
    }

    @Test fun `alerts ring for the transfer station and then the bus stop`() {
        val r = Runner(ProgressEngine(subwayThenBus(), EngineState(startMs = t0)))
        val path = listOf(0.3 to 30, 0.8 to 80, 1.2 to 120, 1.7 to 170, 1.95 to 200)
        path.forEach { (km, s) -> r.engine.onFix(fixAt(TestFixtures.pointNorth(km), s)); r.at(t0 + s * 1000L + 500) }
        listOf(0.3 to 300, 0.9 to 420, 1.4 to 520, 1.8 to 600).forEach { (km, s) ->
            r.engine.onFix(fixAt(eastOfX(km), s)); r.at(t0 + s * 1000L + 500)
        }
        assertEquals(listOf("2:PREPARE", "2:ARRIVE", "3:PREPARE", "3:ARRIVE"), r.rung)
    }

    @Test fun `short bus leg after subway skips the early prepare alert`() {
        val r = Runner(ProgressEngine(subwayThenBus(km = 0.6), EngineState(startMs = t0)))
        listOf(0.5 to 50, 1.0 to 100, 1.6 to 160, 1.95 to 200).forEach { (km, s) ->
            r.engine.onFix(fixAt(TestFixtures.pointNorth(km), s)); r.at(t0 + s * 1000L + 500)
        }
        // 지하철 구간에서는 버스 목적지가 직선 600m 안이어도 미리 울리지 않는다
        assertFalse(r.rung.any { it.startsWith("3:") })
        listOf(0.2 to 260, 0.45 to 330).forEach { (km, s) -> r.engine.onFix(fixAt(eastOfX(km), s)); r.at(t0 + s * 1000L + 500) }
        assertEquals(listOf("2:PREPARE", "2:ARRIVE", "3:ARRIVE"), r.rung)
    }

    @Test fun `signal lost at the station after a bus leg switches to time estimate`() {
        // 버스로 나루역 근처에 내려 지하로 들어감 → 위치 끊김
        val plan = TripPlan.join(listOf(
            TripPlan.toPoint("나루 정류장", TestFixtures.pointNorth(-2.0), GeoPoint(lat0 + step, lon0 + 0.0113 * 0.1)),
            net.toTripPlan(net.route("a2", "a4")!!),
        ))
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        e.onFix(fixAt(TestFixtures.pointNorth(-1.0), 100))
        e.onFix(fixAt(TestFixtures.pointNorth(0.7), 400)) // 정류장 300m 전, 마지막 위치
        val later = e.progressAt(t0 + 400_000 + ProgressEngine.FRESH_FIX_MS + 240_000)
        assertEquals(Confidence.ESTIMATED, later.confidence)
        assertFalse(later.onFreeLeg)
        assertTrue(later.alongMeters > plan.stops[1].cumMeters)
    }

    @Test fun `estimate does not run past the end of the subway leg`() {
        val plan = subwayThenBus()
        val e = ProgressEngine(plan, EngineState(startMs = t0))
        val p = e.progressAt(t0 + 60 * 60_000L) // 위치 없이 한 시간
        assertEquals(plan.stops[2].cumMeters, p.alongMeters, 1.0)
        assertFalse(p.arrived)
    }

    @Test fun `point at along interpolates on the route`() {
        val plan = subwayThenBus()
        val mid = plan.pointAtAlong(plan.stops[2].cumMeters + 1000.0)
        assertEquals(1000.0, distanceMeters(x, mid), 30.0)
    }
}
