package com.gonnaerim.app.domain

/** 알람이 제대로 울리려고 휴대폰에서 켜야 하는 것. 적힌 순서대로 부탁한다(위치가 없으면 나머지는 소용없다). */
enum class SetupStep { LOCATION, ALWAYS, NOTIFICATIONS, OVER_APPS, LOCK_SCREEN }

/** [needed] = 이 휴대폰에 해당하는 것, [done] = 이미 켠 것. */
data class SetupState(val needed: List<SetupStep>, val done: Set<SetupStep>) {
    val missing: List<SetupStep> get() = needed.filterNot { it in done }

    /** 다음에 부탁할 것. 한 번 물어본 것([tried])은 다시 조르지 않고, 위치가 없으면 "항상 허용"은 물을 수 없다. */
    fun next(tried: Set<SetupStep>): SetupStep? =
        missing.firstOrNull { it !in tried && (it != SetupStep.ALWAYS || SetupStep.LOCATION in done) }
}
