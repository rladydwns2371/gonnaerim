package com.gonnaerim.app.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TripSuggesterTest {
    private val day = 86_400_000L
    private val hour = 3_600_000L
    /** 1970-01-05 월요일 0시(UTC 기준 시각대 0) */
    private val monday = 4 * day
    private val home = TestFixtures.pointNorth(0.0)
    private val work = TestFixtures.pointNorth(10.0)
    private val gym = TestFixtures.pointNorth(20.0)

    private fun habit(id: String, from: GeoPoint?, to: GeoPoint, hours: List<Double>, pinned: Boolean = false) =
        RouteHabit(id, from, to, pinned, hours.mapIndexed { i, h -> monday + i * day + (h * hour).toLong() })

    private val commute = habit("출근", home, work, listOf(8.0, 8.2, 7.9))
    private val back = habit("퇴근", work, home, listOf(18.5, 19.0, 18.2))
    private val thursday = monday + 3 * day

    @Test fun `morning suggests commute and evening suggests the way back without location`() {
        val all = listOf(commute, back)
        assertEquals("출근", TripSuggester.rank(all, thursday + 8 * hour, 0, null).first().id)
        assertEquals("퇴근", TripSuggester.rank(all, thursday + 18 * hour, 0, null).first().id)
    }

    @Test fun `time zone offset is applied`() {
        // 한국(+9시간) 기준 아침 8시 = UTC 전날 23시
        val kst = 9 * hour
        val shifted = listOf(commute, back).map { h -> h.copy(uses = h.uses.map { it - kst }) }
        assertEquals("출근", TripSuggester.rank(shifted, thursday + 8 * hour - kst, kst, null).first().id)
    }

    @Test fun `route to where I already am is never first`() {
        // 회사에 있는데 아침 시간대라고 출근길을 권하지 않는다
        val r = TripSuggester.rank(listOf(commute, back), thursday + 8 * hour, 0, work)
        assertEquals("퇴근", r.first().id)
        assertFalse(r.any { it.reversed })
    }

    @Test fun `reverse is suggested at the destination when no return route is saved`() {
        val r = TripSuggester.rank(listOf(commute), thursday + 18 * hour, 0, work)
        assertEquals("출근", r.first().id)
        assertTrue(r.first().reversed)
        assertTrue(TripSuggester.rank(listOf(commute), thursday + 8 * hour, 0, home).none { it.reversed })
    }

    @Test fun `weekend does not count weekday habits`() {
        val weekend = habit("운동", home, gym, emptyList()).copy(uses = listOf(monday - 2 * day + 8 * hour)) // 토요일
        val saturday = monday + 5 * day
        assertEquals("운동", TripSuggester.rank(listOf(commute, weekend), saturday + 8 * hour, 0, home).first().id)
    }
}
