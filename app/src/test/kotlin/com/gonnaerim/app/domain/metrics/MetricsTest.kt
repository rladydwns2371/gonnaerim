package com.gonnaerim.app.domain.metrics

import com.gonnaerim.app.domain.AlertType
import com.gonnaerim.app.domain.TripMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class MetricsTest {
    private fun allEvents(): List<AppEvent> = buildList {
        add(AppEvent.OnboardingComplete); add(AppEvent.FavoriteSaved); add(AppEvent.FeedbackOpen); add(AppEvent.IosInterestOpen)
        for (m in TripMode.entries) for (legs in 0..5) for (stops in listOf(0, 3, 4, 7, 8, 15, 16, 60)) for (s in StartSource.entries)
            add(AppEvent.TripStart(m, legs, stops, s))
        for (t in AlertType.entries) for (tg in AppEvent.AlertFired.Target.entries) for (f in listOf(true, false)) for (e in listOf(true, false))
            add(AppEvent.AlertFired(t, tg, f, e))
        for (r in EndReason.entries) for (min in listOf(0L, 9, 10, 19, 20, 39, 40, 59, 60, 300)) for (a in listOf(true, false))
            add(AppEvent.TripEnd(r, min, a))
        MapSource.entries.forEach { add(AppEvent.MapOpen(it)) }
    }

    @Test fun everyEventPassesPrivacyCheck() {
        val bad = allEvents().flatMap { EventPrivacy.violations(it) }
        assertEquals(emptyList<String>(), bad)
    }

    @Test fun everyEventNameIsRegistered() {
        assertEquals(EventPrivacy.ALLOWED.keys, allEvents().map { it.name }.toSet())
    }

    @Test fun rejectsCoordinatesNamesAndUnknownKeys() {
        assertFalse(EventPrivacy.violations("trip_start", mapOf("mode" to "37.4979,127.0276")).isEmpty())
        assertFalse(EventPrivacy.violations("trip_start", mapOf("dest" to "subway")).isEmpty())
        assertFalse(EventPrivacy.violations("trip_start", mapOf("stops" to "6")).isEmpty())
        assertFalse(EventPrivacy.violations("search", emptyMap()).isEmpty())
    }

    @Test fun valuesFitAnalyticsLimits() {
        // Firebase 기준: 이벤트 이름 40자, 매개변수 25개, 값 100자 이하
        allEvents().forEach { e ->
            assertTrue(e.name.length <= 40 && e.params.size <= 25)
            assertTrue(e.params.values.all { it.length <= 100 } && e.params.keys.all { it.length <= 40 })
        }
    }

    @Test fun adsNeverDuringTripOrOnTripScreens() {
        for (s in AdPolicy.Screen.entries) assertFalse(AdPolicy.bannerAllowed(s, tripActive = true))
        assertFalse(AdPolicy.bannerAllowed(AdPolicy.Screen.TRIP, false))
        assertFalse(AdPolicy.bannerAllowed(AdPolicy.Screen.PLAN, false))
        assertFalse(AdPolicy.bannerAllowed(AdPolicy.Screen.ONBOARDING, false))
        assertTrue(AdPolicy.bannerAllowed(AdPolicy.Screen.HOME, false))
        assertFalse(AdPolicy.INTERSTITIAL_ALLOWED || AdPolicy.APP_OPEN_ALLOWED || AdPolicy.IN_NOTIFICATION_ALLOWED)
    }

    /** iOS 확장 대비: domain은 Kotlin Multiplatform으로 옮길 수 있게 Android·JVM API를 쓰지 않는다(ARCHITECTURE.md). */
    @Test fun domainIsPlatformFree() {
        val dir = File("src/main/kotlin/com/gonnaerim/app/domain")
        assertTrue("domain dir not found from ${File(".").absolutePath}", dir.isDirectory)
        val offenders = dir.walkTopDown().filter { it.extension == "kt" }.flatMap { f ->
            f.readLines().withIndex().filter { (_, l) -> l.trimStart().let { t -> !t.startsWith("//") && !t.startsWith("/*") && !t.startsWith("*") } }.filter { (_, l) ->
                l.trimStart().startsWith("import android") || l.trimStart().startsWith("import java") ||
                    Regex("""\b(java|javax|android)\.""").containsMatchIn(l) || "Math." in l || "System." in l
            }.map { (i, l) -> "${f.name}:${i + 1}: ${l.trim()}" }
        }.toList()
        assertEquals(emptyList<String>(), offenders)
    }
}
