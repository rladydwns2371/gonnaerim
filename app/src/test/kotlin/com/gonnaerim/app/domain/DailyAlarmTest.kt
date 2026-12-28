package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyAlarmTest {
    private val work = AlarmPlace("회사", 37.518, 127.0)
    private val home = AlarmPlace("집", 37.5, 127.0)
    private fun alarm(id: String, dest: AlarmPlace, origin: AlarmPlace? = null) = DailyAlarm(id, id, setOf(1, 2, 3, 4, 5), listOf(AlarmStop(dest)), origin)
    private val both = listOf(alarm("출근", work), alarm("퇴근", home))
    private fun left(weekday: Int, date: String = "d1", done: Set<String> = emptySet(), alarms: List<DailyAlarm> = both) = AlarmDay.left(alarms, weekday, date, done)

    @Test fun `알림 하나는 고른 요일에 하루 한 번이고 복제한 만큼 더 울린다`() {
        assertEquals(listOf("출근", "퇴근"), left(1).map { it.alarm.id })
        assertTrue(left(6).isEmpty())
        assertEquals(3, left(1, alarms = both + both[0].copy(id = "학원")).size)
        assertTrue(left(1, alarms = listOf(both[0].copy(enabled = false))).isEmpty())
    }

    @Test fun `울린 알림은 그날 끝나고 날짜가 바뀌면 다시 준비된다`() {
        val done = setOf(left(1).first().key)
        assertEquals(listOf("퇴근"), left(1, done = done).map { it.alarm.id })
        assertEquals(2, left(2, date = "d2", done = done).size)
    }

    @Test fun `오늘 것이 끝났거나 쉬는 날이면 내일 것을 미리 준비한다`() {
        fun next(weekday: Int, done: Set<String> = emptySet()) = AlarmDay.upcoming(both, weekday, "d1", done).map { it.id }
        assertEquals(listOf("출근", "퇴근"), next(1))
        assertEquals(listOf("퇴근"), next(1, setOf("출근:d1")))
        // 다 울린 저녁: 폰이 잠들기 전에 내일 것을 준비해 둔다
        assertEquals(listOf("출근", "퇴근"), next(1, setOf("출근:d1", "퇴근:d1")))
        assertEquals(listOf("출근", "퇴근"), next(7)) // 일요일 → 월요일
        assertTrue(next(6).isEmpty()) // 토요일 → 일요일도 쉼
        assertTrue(next(5, setOf("출근:d1", "퇴근:d1")).isEmpty())
    }

    @Test fun `지금 위치를 모르면 이미 쳐 둔 울타리를 걷지 않는다`() {
        val old = GeoPoint(37.49, 127.0)
        // 자정, 폰이 잠들어 위치를 못 받음: 집 둘레에 쳐 둔 것이 그대로 맞다
        val asleep = FencePlan.of(now = null, lastKnown = old, fenced = true, places = listOf(work.point))
        assertTrue(asleep.keepHere); assertNull(asleep.here); assertFalse(asleep.retry)
        // 쳐 둔 것이 없으면 마지막으로 알던 곳에라도 치고, 확인될 때까지 다시 해 본다
        val guess = FencePlan.of(null, old, fenced = false, places = listOf(work.point))
        assertEquals(old, guess.here); assertFalse(guess.keepHere); assertTrue(guess.retry)
        val blind = FencePlan.of(null, null, fenced = false, places = listOf(work.point))
        assertNull(blind.here); assertTrue(blind.retry); assertEquals(listOf(work.point), blind.places)
    }

    @Test fun `지금 위치를 알면 거기에 새로 치고 겹치는 곳은 뺀다`() {
        val p = FencePlan.of(home.point, null, fenced = true, places = listOf(home.point, work.point, work.point))
        assertEquals(home.point, p.here); assertFalse(p.keepHere); assertFalse(p.retry)
        assertEquals(listOf(work.point), p.places)
    }

    @Test fun `도착지 근처에서 나서면 그 알림이 아니고 출발지가 맞는 것이 먼저다`() {
        // 출발지를 정하지 않아도 집에서는 출근, 회사에서는 퇴근
        assertEquals("출근", AlarmDay.heading(left(1), home.point)!!.alarm.id)
        assertEquals("퇴근", AlarmDay.heading(left(1), GeoPoint(37.5185, 127.0))!!.alarm.id)
        assertNull(AlarmDay.heading(left(1, alarms = listOf(both[0])), GeoPoint(37.5185, 127.0)))
        val cafe = GeoPoint(37.6, 127.1)
        assertEquals("출근", AlarmDay.heading(left(1), cafe)!!.alarm.id)
        val here = AlarmPlace("카페", cafe.lat, cafe.lon)
        assertEquals("퇴근", AlarmDay.heading(left(1, alarms = listOf(both[0], alarm("퇴근", home, here))), cafe)!!.alarm.id)
        // 출발지가 다르면 뒤로 밀릴 뿐, 하나뿐이면 켠다
        assertEquals("퇴근", AlarmDay.heading(left(1, alarms = listOf(alarm("출근", work, home), both[1])), cafe)!!.alarm.id)
        assertEquals("출근", AlarmDay.heading(left(1, alarms = listOf(alarm("출근", work, home))), cafe)!!.alarm.id)
    }

    @Test fun `갈 때와 올 때가 함께 있던 예전 알림은 둘로 나눠 옮긴다`() {
        val old = LegacyAlarm("a", "출근", setOf(1), LegacyAlarm.Leg(work, byBus = true, vias = listOf(AlarmPlace("가까운 곳", 37.515, 127.0), AlarmPlace("먼 곳", 37.505, 127.0))), LegacyAlarm.Leg(home), enabled = false)
        val (go, back) = old.toAlarms()
        assertEquals(listOf("먼 곳", "가까운 곳", "회사"), go.stops.map { it.place.name })
        assertTrue(go.stops.all { it.byBus })
        assertEquals(listOf("집", "퇴근", "회사"), listOf(go.origin!!.name, back.name, back.origin!!.name))
        assertFalse(go.enabled || back.enabled)
        assertEquals(1, old.copy(back = null).toAlarms().size)
    }

    @Test fun `가는 쪽을 잘못 짚었으면 바꾼다`() {
        val (go, back) = left(1) // 회사는 북쪽 2km, 집은 출발한 곳
        val d = WrongWayDetector()
        val at = { km: Double, sec: Int -> d.onFix(fix(km, sec), back.dest.point, listOf(go)) }
        assertNull(at(0.2, 0)); assertNull(at(0.6, 30))
        assertEquals(go, at(0.8, 60))
        // 잠깐 멀어져도 다른 곳에 가까워지는 것이 아니면 그대로
        val e = WrongWayDetector()
        e.onFix(fix(0.0, 0), back.dest.point, listOf(go))
        assertNull(e.onFix(LocationFix(GeoPoint(37.49, 127.0), 20f, 60_000), back.dest.point, listOf(go)))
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
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.1), listOf(AlarmStop(place("b4"))), AlertSettings())
        assertEquals("사과", p.destination.name)
        assertEquals(listOf("다리역", "사과"), p.alertStopIndices.map { p.stops[it].name })
    }

    /** 다리역까지 지하철, 거기서 버스로 북동쪽 교회까지 */
    private val church = AlarmPlace("교회", TestFixtures.LAT0 + 2 * TestFixtures.STEP, 127.0 + 0.0339)
    private val railThenBus = listOf(AlarmStop(place("x")), AlarmStop(church, byBus = true))

    @Test fun `곳마다 지하철과 버스를 따로 정한다`() {
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), railThenBus, AlertSettings())
        assertEquals(listOf("다리역", "교회"), p.alertStopIndices.map { p.stops[it].name })
        assertEquals(listOf(false, false, true), (0 until p.stops.lastIndex).map { p.segmentIsFree(it) })
        val back = AlarmPlanner.plan(TestFixtures.network, church.point, listOf(AlarmStop(place("x"), byBus = true), AlarmStop(place("a1"))), AlertSettings())
        assertEquals(listOf("다리역", "가산"), back.alertStopIndices.map { back.stops[it].name })
        assertEquals(listOf(true, false, false), (0 until back.stops.lastIndex).map { back.segmentIsFree(it) })
    }

    @Test fun `지하철에서 버스로 갈아타며 두 곳 모두에서 울린다`() {
        val plan = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), railThenBus, AlertSettings())
        val e = ProgressEngine(plan, EngineState(startMs = 0, auto = true))
        val fired = mutableSetOf<String>()
        val rang = mutableListOf<String>()
        for (sec in 0..900 step 5) {
            // 지하철 2km → 5분 기다림 → 버스 3km
            val rail = (sec * 0.013).coerceAtMost(2.0)
            val bus = ((sec - 455) * 0.009).coerceIn(0.0, 3.0)
            val at = GeoPoint(TestFixtures.pointNorth(rail).lat, 127.0 + 0.0113 * bus)
            e.onFix(LocationFix(at, 10f, sec * 1000L, if (sec in 155..455) 0f else 10f))
            AlertPolicy.evaluate(e, e.progressAt(sec * 1000L), fired).forEach { fired += AlertPolicy.keysToRecord(it); if (it.type == AlertType.ARRIVE) rang += plan.stops[it.stopIndex].name }
        }
        assertEquals(listOf("다리역", "교회"), rang)
    }

    @Test fun `갈아타는 곳 바로 옆에서 나서면 그곳은 건너뛴다`() {
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(2.2), railThenBus, AlertSettings())
        assertEquals(listOf("교회"), p.alertStopIndices.map { p.stops[it].name })
    }

    @Test fun `노선을 벗어나 거리로 바꿔도 아직 안 지난 갈아타는 곳은 남는다`() {
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), railThenBus, AlertSettings())
        assertEquals(railThenBus, AlarmPlanner.remaining(p, 500.0, railThenBus))
        assertEquals(railThenBus.drop(1), AlarmPlanner.remaining(p, 2_500.0, railThenBus))
        val q = AlarmPlanner.byDistance(TestFixtures.pointNorth(0.5), railThenBus, AlertSettings())
        assertEquals(listOf("다리역", "교회"), q.alertStopIndices.map { q.stops[it].name })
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
        val plan = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.3), listOf(AlarmStop(place("a4"))), AlertSettings())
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
        val p = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), listOf(AlarmStop(via, byBus = true), AlarmStop(place("a4"), byBus = true)), AlertSettings())
        assertTrue((0 until p.stops.lastIndex).all { p.segmentIsFree(it) })
        assertEquals(listOf("시장", "라온"), p.alertStopIndices.map { p.stops[it].name })
    }

    @Test fun `노선에서 계속 멀리 떨어져 가면 알아챈다`() {
        val plan = AlarmPlanner.plan(TestFixtures.network, TestFixtures.pointNorth(0.0), listOf(AlarmStop(place("a4"))), AlertSettings())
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
