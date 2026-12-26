package com.gonnaerim.app.notify

import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.StopKind
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/** 알림과 화면이 같은 문구를 쓰도록 표현을 한곳에 모은다. */
object TripFormat {
    private val clock = DateTimeFormatter.ofPattern("a h:mm", Locale.KOREAN)

    fun minutes(seconds: Double): String {
        val m = ceil(seconds / 60.0).toInt()
        return when {
            m <= 0 -> "곧"
            m < 60 -> "${m}분"
            else -> "${m / 60}시간 ${m % 60}분"
        }
    }

    fun distance(meters: Double): String =
        if (meters < 1000) "${(meters / 10).roundToInt() * 10}m" else String.format(Locale.KOREA, "%.1fkm", meters / 1000)

    /** 도착 시각은 5분 단위로만 말한다. 분 단위까지 맞는 정보가 아니다. */
    fun arrivalClock(nowMs: Long, remainingSeconds: Double): String {
        val step = 5 * 60_000L
        val at = (nowMs + (remainingSeconds * 1000).toLong() + step / 2) / step * step
        return clock.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
    }

    /** 남은 시간. 위치로 확인된 상태면 "약 N분", 추정이면 범위로. */
    fun roughMinutes(seconds: Double, uncertaintySeconds: Double): String {
        if (uncertaintySeconds <= 0) return minutes(seconds).let { if (it == "곧") it else "약 $it" }
        // 오래 남을수록 더 벌어진다
        val spread = uncertaintySeconds + seconds * 0.1
        val lo = floor((seconds - spread) / 60).toInt().coerceAtLeast(1)
        val hi = ceil((seconds + spread) / 60).toInt().coerceAtLeast(lo + 1)
        return "$lo~${hi}분"
    }

    /** 상태 표시줄 칩(7자 이하 권장). 환승이 있으면 다음에 갈아탈 곳까지. */
    fun chip(plan: TripPlan, p: TripProgress): String = when {
        p.arrived -> "도착"
        p.beforeDeparture -> "출발 전"
        p.onFreeLeg || plan.mode == TripMode.POINT -> distance(p.legTargetMeters)
        else -> legStopsLeft(p).let { if (it <= 0) "곧" else "${it}역" }
    }

    /** 이어 붙인 이동에서 지금 구간의 내릴 곳까지 남은 역 수. */
    fun legStopsLeft(p: TripProgress): Int = (p.legTargetIndex - p.passedIndex).coerceAtLeast(0)

    /**
     * 이동 화면 맨 위에 보일 한 가지. 멀 때는 남은 역·거리, [near]가 되면 내릴 곳 이름이 주인공이 된다.
     * 환승이 남아 있으면 최종 목적지가 아니라 다음에 갈아탈 곳이 기준이다.
     */
    data class Hero(val lead: String, val big: String, val sub: String?, val near: Boolean)

    fun hero(plan: TripPlan, p: TripProgress): Hero {
        val k = p.legTargetIndex
        val target = plan.stops[k]
        val estimated = p.confidence == Confidence.ESTIMATED && !p.awaitingFirstFix
        val boarding = if (p.beforeDeparture) "${plan.stops[0].name}에서 타면 저절로 시작해요" else null
        if (p.onFreeLeg) {
            val left = (if (estimated) "약 " else "") + distance(p.legTargetMeters)
            // 걸어서 역으로 가는 구간은 내릴 준비가 필요 없다
            val near = !p.beforeDeparture && target.kind != StopKind.PASS && p.legTargetMeters <= maxOf(plan.alerts.earlyMeters, NEAR_M)
            return if (near) Hero("$left 남았어요", target.name, "내릴 준비를 해 주세요", true)
            else Hero("${target.name}까지", left, boarding, false)
        }
        val stops = legStopsLeft(p)
        val getOff = getsOff(plan, k)
        if (riding(p) && stops <= 1)
            return Hero((if (estimated) "아마 " else "") + if (stops == 0) "이번 역" else "다음 역", target.name, if (getOff) "여기서 내려요" else "여기서 갈아타요", true)
        val next = plan.stops.getOrNull(p.passedIndex + 1)?.name
        return Hero(target.name + if (getOff) "까지" else " 환승까지", (if (estimated) "약 " else "") + "${stops}역", boarding ?: next?.let { "다음 역 $it" }, false)
    }

    /** 탄 것이 확인됐는지. 아니면 한 역 거리여도 "여기서 내려요"라고 말하지 않는다. */
    private fun riding(p: TripProgress) = !p.beforeDeparture && !p.awaitingFirstFix

    /** [k]번째 지점에서 열차 밖으로 나가는지(목적지이거나 버스·도보로 이어짐). 아니면 노선만 갈아탄다. */
    private fun getsOff(plan: TripPlan, k: Int) = k == plan.stops.lastIndex || plan.segmentIsFree(k)

    /** 목적지에 닿을 때까지 남은 시간. 추정이면 범위로만, 아직 모르면 null. */
    fun eta(plan: TripPlan, p: TripProgress, nowMs: Long): String? {
        if (p.arrived || p.awaitingFirstFix || p.confidence == Confidence.WAITING) return null
        val dest = if (p.legTargetIndex != plan.stops.lastIndex) "${plan.destination.name}까지 " else ""
        if (p.beforeDeparture) return "$dest${roughMinutes(p.remainingSeconds, 0.0)} 걸려요"
        val left = dest + roughMinutes(p.remainingSeconds, p.uncertaintySeconds)
        return if (p.confidence == Confidence.GPS) "$left · ${arrivalClock(nowMs, p.remainingSeconds)}쯤 도착" else left
    }

    /** 알림 제목: 가장 중요한 한 가지. 지금 구간에서 내리거나 갈아탈 곳 기준. */
    fun headline(plan: TripPlan, p: TripProgress): String {
        if (p.arrived) return "${plan.destination.name} 도착"
        val target = plan.stops[p.legTargetIndex]
        if (p.onFreeLeg || plan.mode == TripMode.POINT) return "${target.name}까지 ${if (p.confidence == Confidence.ESTIMATED) "약 " else ""}${distance(p.legTargetMeters)}"
        val left = legStopsLeft(p)
        val getOff = getsOff(plan, p.legTargetIndex)
        val next = plan.stops.getOrNull(p.passedIndex + 1)?.name ?: target.name
        return when {
            !riding(p) && left <= 1 -> "${target.name}${if (getOff) "" else " 환승"}까지 ${left}역"
            left <= 1 && getOff -> "다음 역에서 내려요 · ${target.name}"
            left <= 1 -> "다음 역에서 환승 · ${target.name}"
            else -> "${target.name}${if (getOff) "" else " 환승"}까지 ${left}역 · 다음 $next"
        }
    }

    fun detail(plan: TripPlan, p: TripProgress, nowMs: Long): String {
        if (p.arrived) return "이동을 마쳤어요"
        if (p.awaitingFirstFix) return "현재 위치 확인 중"
        if (p.beforeDeparture) return "${plan.stops[0].name}에서 타면 자동으로 이어져요 · 타고 나서 ${roughMinutes(p.remainingSeconds, 0.0)}"
        val dest = if (p.legTargetIndex != plan.stops.lastIndex) "${plan.destination.name} " else ""
        val eta = "$dest${roughMinutes(p.remainingSeconds, p.uncertaintySeconds)}"
        return when (p.confidence) {
            Confidence.GPS -> "$eta · ${arrivalClock(nowMs, p.remainingSeconds)}쯤 도착"
            Confidence.ESTIMATED -> "$eta · 위치가 안 잡혀 추정 중"
            Confidence.WAITING -> "현재 위치를 찾는 중"
        }
    }

    fun confidenceLabel(c: Confidence): String = when (c) {
        Confidence.GPS -> "위치 확인됨"
        Confidence.ESTIMATED -> "시간으로 추정 중"
        Confidence.WAITING -> "위치 찾는 중"
    }

    /** 버스 등 좌표 구간에서 이 거리 안이면 미리 알림을 꺼 두었어도 화면은 하차 준비로 바꾼다 */
    private const val NEAR_M = 500.0
}
