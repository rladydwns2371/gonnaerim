package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyAlarmTest {
    private val work = AlarmPlace("회사", 37.518, 127.0)
    private val home = AlarmPlace("집", 37.5, 127.0)
    private val commute = DailyAlarm("a", "출근", setOf(1, 2, 3, 4, 5), AlarmLeg(work), AlarmLeg(home))
    private fun left(weekday: Int, date: String = "d1", done: Set<String> = emptySet(), alarms: List<DailyAlarm> = listOf(commute)) = AlarmDay.left(alarms, weekday, date, done)

    @Test fun `고른 요일에 정한 횟수만큼 켜진다`() {
        assertEquals(listOf(Direction.GO, Direction.BACK), left(1).map { it.direction })
        assertEquals(2, commute.timesPerDay)
        assertTrue(left(6).isEmpty())
        assertEquals(1, left(1, alarms = listOf(commute.copy(back = null))).size)
        assertTrue(left(1, alarms = listOf(commute.copy(enabled = false))).isEmpty())
    }

    @Test fun `한 번 울린 방향은 그날 끝나고 다음 날 다시 켜진다`() {
        val done = setOf(left(1).first().key)
        assertEquals(listOf(Direction.BACK), left(1, done = done).map { it.direction })
        assertEquals(2, left(2, date = "d2", done = done).size)
    }

    @Test fun `집을 나서면 회사로 회사를 나서면 집으로 본다`() {
        assertEquals("회사", AlarmDay.heading(left(1), home.point)!!.leg.dest.name)
        // 아침 알림을 놓친 날에도 퇴근은 집으로
        assertEquals("집", AlarmDay.heading(left(1), GeoPoint(37.5185, 127.0))!!.leg.dest.name)
        // 다른 곳에서 나서면 아직 안 울린 것 중 갈 때 먼저
        assertEquals("회사", AlarmDay.heading(left(1), GeoPoint(37.6, 127.1))!!.leg.dest.name)
        val onlyGo = left(1, alarms = listOf(commute.copy(back = null)))
        assertNull(AlarmDay.heading(onlyGo, GeoPoint(37.5185, 127.0)))
    }

    @Test fun `가는 쪽을 잘못 짚었으면 바꾼다`() {
        val (go, back) = left(1) // 회사는 북쪽 2km, 집은 출발한 곳
        val d = WrongWayDetector()
        val at = { km: Double, sec: Int -> d.onFix(fix(km, sec), back.leg.dest.point, listOf(go)) }
        assertNull(at(0.2, 0)); assertNull(at(0.6, 30))
        assertEquals(go, at(0.8, 60))
        // 잠깐 멀어져도 다른 곳에 가까워지는 것이 아니면 그대로
        val e = WrongWayDetector()
        e.onFix(fix(0.0, 0), back.leg.dest.point, listOf(go))
        assertNull(e.onFix(LocationFix(GeoPoint(37.49, 127.0), 20f, 60_000), back.leg.dest.point, listOf(go)))
    }

    @Test fun `한곳에 오래 머물면 가는 길이 아니었다고 본다`() {
        val d = StayDetector()
        assertFalse((0..600 step 10).any { d.onFix(fix(it * 0.001, it)) })
        assertFalse((610..1400 step 10).any { d.onFix(fix(0.6, it)) })
        assertTrue((1410..1600 step 10).any { d.onFix(fix(0.62, it)) })
        // 지하에서 끊긴 시간은 치지 않는다
        val u = StayDetector()
        u.onFix(fix(0.0, 0))
        assertFalse(u.onFix(fix(0.0, 2_000)))
    }

    private fun fix(km: Double, sec: Int, acc: Float = 20f) = LocationFix(TestFixtures.pointNorth(km), acc, sec * 1000L)
    private fun watch() = DepartureWatch()

    @Test fun `집에 머무는 동안에는 출발로 보지 않는다`() {
        val w = watch()
        for (s in 0..3600 step 60) assertEquals(DepartureWatch.Decision.WAIT, w.onFix(fix(if (s % 120 == 0) 0.0 else 0.08, s, 60f)))
        // 한 번 튄 위치
        assertEquals(DepartureWatch.Decision.CHECK, w.onFix(fix(0.9, 3660)))
        assertEquals(DepartureWatch.Decision.WAIT, w.onFix(fix(0.0, 3720)))
    }

    @Test fun `집에서 멀어지면 출발로 본다`() {
        val w = watch()
        w.onFix(fix(0.0, 0)); w.onFix(fix(0.1, 60))
        assertEquals(DepartureWatch.Decision.CHECK, w.onFix(fix(0.3, 120)))
        assertEquals(DepartureWatch.Decision.DEPARTED, w.onFix(fix(0.35, 130)))
    }

    @Test fun `부정확한 위치는 그만큼 더 멀어져야 믿는다`() {
        val w = watch()
        w.onFix(fix(0.0, 0))
        assertEquals(DepartureWatch.Decision.WAIT, w.onFix(fix(0.8, 60, 900f)))
        assertEquals(DepartureWatch.Decision.CHECK, w.onFix(fix(1.4, 120, 900f)))
        assertEquals(DepartureWatch.Decision.WAIT, w.onFix(fix(3.0, 180, 3000f)))
    }

    private fun place(id: String) = TestFixtures.network.stations.getValue(id).let { AlarmPlace(it.name, it.point.lat, it.point.lon, it.id) }

    @Test fun `지하철로 가면 환승역도 알림 지점이 된다`() {
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.1), AlarmLeg(place("b4")), AlertSettings())
        assertEquals("사과", p.destination.name)
        assertEquals(listOf("다리역", "사과"), p.alertStopIndices.map { p.stops[it].name })
    }

    @Test fun `울릴 곳을 더한 순서가 뒤바뀌어도 지나는 순서대로 알린다`() {
        fun at(name: String, km: Double) = AlarmPlace(name, TestFixtures.pointNorth(km).lat, 127.0)
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), AlarmLeg(place("a4"), byBus = true, vias = listOf(at("둘째", 2.0), at("첫째", 1.0))), AlertSettings())
        assertEquals(listOf("첫째", "둘째", "라온"), p.alertStopIndices.map { p.stops[it].name })
    }

    /** 역에서 [startSouthKm]만큼 떨어진 곳에서 켜져, 역 지점을 지나지 않고 노선을 따라 북쪽으로 달린다. 울린 곳들을 돌려준다. */
    private fun rideNorth(plan: TripPlan, fromKm: Double): List<String> {
        val e = ProgressEngine(plan, EngineState(startMs = 0, auto = true))
        val fired = mutableSetOf<String>()
        val rang = mutableListOf<String>()
        for (sec in 0..600 step 5) {
            val km = fromKm + sec * 0.013
            if (km > 3.0) break
            e.onFix(LocationFix(TestFixtures.pointNorth(km), 10f, sec * 1000L, 13f))
            AlertPolicy.evaluate(e, e.progressAt(sec * 1000L), fired).forEach { fired += it.key; if (it.type == AlertType.ARRIVE) rang += plan.stops[it.stopIndex].name }
        }
        return rang
    }

    @Test fun `역까지 걷는 구간은 넣지 않아서 첫 역에 멈춰 있지 않는다`() {
        val plan = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.3), AlarmLeg(place("a4")), AlertSettings())
        assertFalse(plan.segmentIsFree(0))
        assertEquals(listOf("라온"), rideNorth(plan, 0.3))
    }

    @Test fun `역까지 타고 가는 길이어도 노선을 따라가고 있으면 지하철로 넘어간다`() {
        // 첫 역에서 2km 떨어진 곳에서 출발해 역 앞을 지나지 않고 노선 위에서 다시 잡힌다
        val plan = TripPlan.join(listOf(
            TripPlan.toPoint("가람", GeoPoint(TestFixtures.LAT0, 126.977), TestFixtures.pointNorth(0.0), AlertSettings()),
            TestFixtures.network.toTripPlan(TestFixtures.network.route("a1", "a4")!!)), AlertSettings())
        assertTrue(plan.segmentIsFree(0))
        assertEquals("라온", rideNorth(plan, 0.6).last())
    }

    @Test fun `버스로 가면 갈아타는 곳과 내릴 곳을 거리로 알린다`() {
        val via = AlarmPlace("시장", TestFixtures.pointNorth(1.5).lat, 127.0)
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), AlarmLeg(place("a4"), byBus = true, vias = listOf(via)), AlertSettings())
        assertTrue((0 until p.stops.lastIndex).all { p.segmentIsFree(it) })
        assertEquals(listOf("시장", "라온"), p.alertStopIndices.map { p.stops[it].name })
    }

    @Test fun `노선에서 계속 멀리 떨어져 가면 알아챈다`() {
        val plan = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), AlarmLeg(place("a4")), AlertSettings())
        fun at(sec: Int, eastKm: Double) = LocationFix(GeoPoint(TestFixtures.LAT0 + 0.009, 127.0 + 0.0113 * eastKm), 20f, sec * 1000L)
        val d = OffRouteDetector(plan)
        assertFalse((0..300 step 10).any { d.onFix(at(it, 0.5)) })
        assertFalse(d.onFix(at(310, 2.0)))
        assertFalse(d.onFix(at(320, 0.2)))
        assertTrue((330..400 step 10).any { d.onFix(at(it, 2.0)) })
    }

    private val rail = TestFixtures.network.toTripPlan(TestFixtures.network.route("a1", "a4")!!)
    private fun lostAt(southKm: Double, auto: Boolean): ProgressEngine = ProgressEngine(rail, EngineState(startMs = 0, auto = auto)).also {
        it.onFix(LocationFix(TestFixtures.pointNorth(-southKm), 20f, 1_000, 1f))
    }
    private fun rings(e: ProgressEngine, ms: Long) = AlertPolicy.evaluate(e, e.progressAt(ms), emptySet()).map { it.type }

    @Test fun `저절로 켜진 이동은 역에서 먼 곳에서 끊기면 지하철을 탔다고 보지 않는다`() {
        assertEquals(listOf(AlertType.ARRIVE), rings(lostAt(1.2, auto = false), 3_600_000))
        assertTrue(rings(lostAt(1.2, auto = true), 3_600_000).isEmpty())
    }

    @Test fun `저절로 켜진 이동은 탄 것이 확인돼야 크게 울린다`() {
        // 역 근처 식당에서 신호만 끊긴 것일 수 있다 → 조용한 알림만
        assertEquals(listOf(AlertType.PREPARE), rings(lostAt(0.2, auto = true), 3_600_000))
        // 지하의 부정확한 위치라도 노선을 따라 멀어졌으면 탄 것이다
        val e = lostAt(0.2, auto = true)
        e.onFix(LocationFix(TestFixtures.pointNorth(1.8), 700f, 300_000))
        assertTrue(e.state.departed)
        assertEquals(listOf(AlertType.ARRIVE), rings(e, 3_600_000))
        val near = lostAt(0.2, auto = true)
        near.onFix(LocationFix(TestFixtures.pointNorth(0.5), 700f, 300_000))
        assertFalse(near.state.departed)
    }
}
