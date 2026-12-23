package com.gonnaerim.app.notify

import com.gonnaerim.app.domain.Confidence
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

    /** 상태 표시줄 칩(7자 이하 권장). */
    fun chip(plan: TripPlan, p: TripProgress): String = when {
        p.arrived -> "도착"
        p.beforeDeparture -> "출발 전"
        plan.mode == TripMode.SUBWAY -> if (p.stopsRemaining <= 0) "곧" else "${p.stopsRemaining}역"
        plan.mode == TripMode.MIXED && !p.onFreeLeg -> legStopsLeft(p).let { if (it <= 0) "곧" else "${it}역" }
        plan.mode == TripMode.MIXED -> distance(p.legTargetMeters)
        else -> distance(p.remainingMeters)
    }

    /** 이어 붙인 이동에서 지금 구간의 내릴 곳까지 남은 역 수. */
    fun legStopsLeft(p: TripProgress): Int = (p.legTargetIndex - p.passedIndex).coerceAtLeast(0)

    /** 알림 제목: 가장 중요한 한 가지. 이어 붙인 이동이면 지금 구간에서 내릴 곳 기준. */
    fun headline(plan: TripPlan, p: TripProgress): String {
        if (p.arrived) return "${plan.destination.name} 도착"
        return when (plan.mode) {
            TripMode.SUBWAY -> {
                val next = plan.stops.getOrNull(p.passedIndex + 1)?.name ?: plan.destination.name
                if (p.stopsRemaining <= 1) "다음 역에서 내려요 · ${plan.destination.name}"
                else "${plan.destination.name}까지 ${p.stopsRemaining}역 · 다음 $next"
            }
            TripMode.POINT -> "${plan.destination.name}까지 ${distance(p.remainingMeters)}"
            TripMode.MIXED -> {
                val target = plan.stops[p.legTargetIndex]
                if (p.onFreeLeg) return "${target.name}까지 ${distance(p.legTargetMeters)}"
                val left = legStopsLeft(p)
                val getOff = p.legTargetIndex == plan.stops.lastIndex || plan.segmentIsFree(p.legTargetIndex)
                val next = plan.stops.getOrNull(p.passedIndex + 1)?.name ?: target.name
                when {
                    left <= 1 && getOff -> "다음 역에서 내려요 · ${target.name}"
                    left <= 1 -> "다음 역에서 환승 · ${target.name}"
                    else -> "${target.name}까지 ${left}역 · 다음 $next"
                }
            }
        }
    }

    fun detail(plan: TripPlan, p: TripProgress, nowMs: Long): String {
        if (p.arrived) return "이동을 마쳤어요"
        if (p.awaitingFirstFix) return "현재 위치 확인 중"
        if (p.beforeDeparture) return "${plan.stops[0].name}에서 타면 자동으로 이어져요 · 타고 나서 ${roughMinutes(p.remainingSeconds, 0.0)}"
        val dest = if (plan.mode == TripMode.MIXED && p.legTargetIndex != plan.stops.lastIndex) "${plan.destination.name} " else ""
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
}
