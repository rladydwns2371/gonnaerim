package com.gonnaerim.app.domain.metrics

import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.TripMode

/**
 * 사업 검증용 이벤트(docs/ANALYTICS.md, docs/BUSINESS_KPI.md).
 * 값은 정해진 범주·구간 문자열만 담는다. 좌표·역/장소 이름·시각·검색어는 타입상 넣을 수 없고,
 * [EventPrivacy]가 한 번 더 막는다. 이동 기록을 재구성할 수 없게 하는 것이 목적.
 */
sealed class AppEvent(val name: String) {
    abstract val params: Map<String, String>

    data object OnboardingComplete : AppEvent("onboarding_complete") {
        override val params: Map<String, String> = emptyMap()
    }

    data class TripStart(val mode: TripMode, val legs: Int, val stops: Int, val from: StartSource) : AppEvent("trip_start") {
        override val params get() = mapOf("mode" to mode.key(), "legs" to Buckets.legs(legs), "stops" to Buckets.stops(stops), "from" to from.key)
    }

    /** 알림 1회. kind=arrive·target=destination 이 KPI의 '하차 알림'. */
    data class AlertFired(val type: AlertType, val target: Target, val freeLeg: Boolean, val estimated: Boolean) : AppEvent("alert_fired") {
        enum class Target(val key: String) { TRANSFER("transfer"), DESTINATION("destination") }
        override val params get() = mapOf(
            "kind" to if (type == AlertType.ARRIVE) "arrive" else "prepare",
            "target" to target.key,
            "leg" to if (freeLeg) "free" else "rail",
            "source" to if (estimated) "estimated" else "gps",
        )
    }

    data class TripEnd(val reason: EndReason, val durationMinutes: Long, val reachedDestination: Boolean) : AppEvent("trip_end") {
        override val params get() = mapOf("reason" to reason.key, "duration" to Buckets.minutes(durationMinutes), "reached" to reachedDestination.toString())
    }

    data class MapOpen(val from: MapSource) : AppEvent("map_open") {
        override val params get() = mapOf("from" to from.key)
    }

    data object FavoriteSaved : AppEvent("favorite_saved") { override val params: Map<String, String> = emptyMap() }
    data object FeedbackOpen : AppEvent("feedback_open") { override val params: Map<String, String> = emptyMap() }
    data object IosInterestOpen : AppEvent("ios_interest_open") { override val params: Map<String, String> = emptyMap() }
}

enum class StartSource(val key: String) { NEW("new"), FAVORITE("favorite"), RECENT("recent") }
enum class EndReason(val key: String) { MANUAL("manual"), AUTO_AFTER_ARRIVAL("auto_arrived"), TIME_LIMIT("time_limit") }
enum class MapSource(val key: String) { TRIP_SCREEN("trip_screen"), NOTIFICATION("notification") }

fun TripMode.key(): String = when (this) { TripMode.SUBWAY -> "subway"; TripMode.POINT -> "point"; TripMode.MIXED -> "mixed" }

/** 숫자는 구간으로만 보낸다(정확한 값은 이동을 특정하는 단서가 될 수 있음). */
object Buckets {
    fun legs(n: Int) = when { n <= 1 -> "1"; n == 2 -> "2"; else -> "3+" }
    fun stops(n: Int) = when { n <= 3 -> "1-3"; n <= 7 -> "4-7"; n <= 15 -> "8-15"; else -> "16+" }
    fun minutes(m: Long) = when { m < 10 -> "0-10"; m < 20 -> "10-20"; m < 40 -> "20-40"; m < 60 -> "40-60"; else -> "60+" }
}
