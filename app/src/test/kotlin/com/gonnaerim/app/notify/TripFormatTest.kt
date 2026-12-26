package com.gonnaerim.app.notify

import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.LineLabel
import com.gonnaerim.app.domain.TestFixtures
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 화면·알림이 함께 쓰는 "지금 가장 중요한 한 가지" 문구. */
class TripFormatTest {
    private val net = TestFixtures.network
    /** 가산 → 나루 → 다리역(환승) → 바다 → 사과 */
    private val transfer = net.toTripPlan(net.route("a1", "b4")!!)

    private fun progress(plan: TripPlan, passed: Int, target: Int, confidence: Confidence = Confidence.GPS, before: Boolean = false,
                         free: Boolean = false, targetM: Double = 1_000.0, arrived: Boolean = false, uncertainty: Double = 0.0) = TripProgress(
        alongMeters = plan.stops[passed].cumMeters, fraction = 0.0, remainingMeters = plan.totalMeters - plan.stops[passed].cumMeters,
        remainingSeconds = 600.0, passedIndex = passed, stopsRemaining = plan.stops.lastIndex - passed, confidence = confidence,
        lastFixAgeMs = 0, arrived = arrived, segment = passed.coerceAtMost(plan.stops.lastIndex - 1), onFreeLeg = free, legTargetIndex = target,
        legTargetMeters = targetM, beforeDeparture = before, uncertaintySeconds = uncertainty,
    )

    @Test fun `환승이 남았으면 최종 목적지가 아니라 환승역까지 남은 역을 말한다`() {
        val p = progress(transfer, passed = 0, target = 2)
        val h = TripFormat.hero(transfer, p)
        assertEquals("다리역 환승까지", h.lead)
        assertEquals("2역", h.big)
        assertEquals("다음 역 나루", h.sub)
        assertFalse(h.near)
        assertEquals("다리역 환승까지 2역 · 다음 나루", TripFormat.headline(transfer, p))
        assertEquals("2역", TripFormat.chip(transfer, p))
        assertTrue(TripFormat.eta(transfer, p, 0L)!!.startsWith("사과까지 약 10분"))
    }

    @Test fun `한 역 남으면 숫자 대신 내릴 역과 할 일을 보여준다`() {
        val change = TripFormat.hero(transfer, progress(transfer, passed = 1, target = 2))
        assertEquals(listOf("다음 역", "다리역", "여기서 갈아타요"), listOf(change.lead, change.big, change.sub))
        assertTrue(change.near)
        val off = TripFormat.hero(transfer, progress(transfer, passed = 3, target = 4))
        assertEquals(listOf("다음 역", "사과", "여기서 내려요"), listOf(off.lead, off.big, off.sub))
    }

    @Test fun `추정이면 단정하지 않는다`() {
        val far = progress(transfer, passed = 0, target = 2, confidence = Confidence.ESTIMATED, uncertainty = 60.0)
        assertEquals("약 2역", TripFormat.hero(transfer, far).big)
        assertEquals("첫 위치를 기다리는 동안은 출발점 그대로", "2역", TripFormat.hero(transfer, far.copy(awaitingFirstFix = true)).big)
        assertFalse(TripFormat.eta(transfer, far, 0L)!!.contains("도착"))
        assertEquals("아마 다음 역", TripFormat.hero(transfer, progress(transfer, passed = 3, target = 4, confidence = Confidence.ESTIMATED)).lead)
    }

    @Test fun `버스에서 위치가 끊기면 남은 거리도 약으로 말한다`() {
        val bus = TripPlan.toPoint("집", TestFixtures.pointNorth(0.0), TestFixtures.pointNorth(5.0))
        val p = progress(bus, passed = 0, target = 1, confidence = Confidence.ESTIMATED, free = true, targetM = 2_000.0, uncertainty = 30.0)
        assertEquals("약 2.0km", TripFormat.hero(bus, p).big)
        assertEquals("집까지 약 2.0km", TripFormat.headline(bus, p))
        assertEquals("약 800m 남았어요", TripFormat.hero(bus, p.copy(legTargetMeters = 800.0)).lead)
    }

    @Test fun `타기 전에는 한 역 거리여도 하차 준비로 바꾸지 않는다`() {
        val h = TripFormat.hero(transfer, progress(transfer, passed = 1, target = 2, before = true))
        assertFalse(h.near)
        assertEquals("가산에서 타면 저절로 시작해요", h.sub)
        assertEquals("다리역 환승까지 1역", TripFormat.headline(transfer, progress(transfer, passed = 1, target = 2, before = true)))
        val waiting = progress(transfer, passed = 3, target = 4).copy(awaitingFirstFix = true)
        assertFalse(TripFormat.hero(transfer, waiting).near)
        assertEquals("사과까지 1역", TripFormat.headline(transfer, waiting))
    }

    @Test fun `버스 구간은 남은 거리, 가까워지면 내릴 곳 이름`() {
        val bus = TripPlan.toPoint("우체국", GeoPoint(37.5, 127.0), GeoPoint(37.6, 127.0), AlertSettings(earlyStops = 0))
        val far = TripFormat.hero(bus, progress(bus, 0, 1, free = true, targetM = 3_200.0))
        assertEquals(listOf("우체국까지", "3.2km"), listOf(far.lead, far.big))
        assertNull(far.sub)
        val near = TripFormat.hero(bus, progress(bus, 0, 1, free = true, targetM = 380.0))
        assertTrue(near.near)
        assertEquals(listOf("380m 남았어요", "우체국", "내릴 준비를 해 주세요"), listOf(near.lead, near.big, near.sub))
    }

    @Test fun `노선 표식은 짧고 다른 지역 노선과 헷갈리지 않는다`() {
        assertEquals("2", LineLabel.short("2호선"))
        assertEquals("3", LineLabel.short("부산 3호선"))
        assertEquals("인천1", LineLabel.short("인천1호선"))
        assertEquals("신분당", LineLabel.short("신분당선"))
        assertEquals("수인분당", LineLabel.short("수인·분당선"))
        assertEquals("공항철도", LineLabel.short("인천국제공항철도"))
        assertEquals("김포골드", LineLabel.short("김포 골드라인"))
        assertEquals("GTX-A", LineLabel.short("GTX-A"))
        assertTrue(LineLabel.isNumber("2")); assertFalse(LineLabel.isNumber("인천1"))
    }
}
