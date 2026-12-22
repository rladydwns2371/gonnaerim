package com.gonnaerim.app.domain.metrics

/**
 * 광고를 둘 수 있는 곳(docs/BUSINESS_KPI.md "광고 원칙", FEATURES R3).
 * 이동 중·하차 알림·출발 직전 화면에는 어떤 광고도 두지 않는다. 전면·앱 열기 광고는 쓰지 않는다.
 */
object AdPolicy {
    enum class Screen { ONBOARDING, HOME, PLAN, TRIP, SETTINGS }

    const val INTERSTITIAL_ALLOWED = false
    const val APP_OPEN_ALLOWED = false
    const val IN_NOTIFICATION_ALLOWED = false

    fun bannerAllowed(screen: Screen, tripActive: Boolean): Boolean =
        !tripActive && (screen == Screen.HOME || screen == Screen.SETTINGS)
}
