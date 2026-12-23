package com.gonnaerim.app.data

import com.gonnaerim.app.domain.RouteKind
import com.gonnaerim.app.domain.TripMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 1차 버전에서 저장한 즐겨찾기·최근 기록이 업데이트 뒤에도 남아야 한다. */
class SavedRouteTest {
    @Test fun `old subway favourite keeps origin and becomes pinned`() {
        val r = SavedRoute.fromLegacy(SavedTrip("1", "강남 → 잠실", TripMode.SUBWAY, fromStationId = "g", toStationId = "j", lastUsedMs = 5), pinned = true)!!
        assertEquals("g", r.from?.stationId)
        assertEquals("j", r.dest.stationId)
        assertTrue(r.pinned)
        assertEquals(listOf(5L), r.uses)
        assertEquals(RouteKind.FASTEST, r.kind)
    }

    @Test fun `old transfer trip becomes final destination with a via`() {
        val old = SavedTrip("2", "x", TripMode.SUBWAY, "a", "b", next = listOf(SavedLeg(name = "회사", lat = 37.5, lon = 127.0)))
        val r = SavedRoute.fromLegacy(old, false)!!
        assertEquals("회사", r.dest.name)
        assertEquals(listOf("b"), r.vias.map { it.stationId })
    }

    @Test fun `old bus trip stays direct and broken records are dropped`() {
        assertEquals(RouteKind.DIRECT, SavedRoute.fromLegacy(SavedTrip("3", "x", TripMode.POINT, destName = "집", destLat = 37.0, destLon = 127.0), false)!!.kind)
        assertNull(SavedRoute.fromLegacy(SavedTrip("4", "x", TripMode.POINT, destName = "집"), false))
    }

    @Test fun `same way is recognised regardless of its name`() {
        val a = SavedRoute("1", from = SavedLeg("g"), dest = SavedLeg("j"))
        assertEquals(a.key, a.copy(id = "2", name = "출근길", pinned = true).key)
        assertNotEquals(a.key, a.copy(from = SavedLeg("h")).key)
        assertNotEquals(a.key, a.copy(vias = listOf(SavedLeg("k"))).key)
    }
}
