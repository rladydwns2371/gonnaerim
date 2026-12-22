package com.gonnaerim.app.domain.metrics

/**
 * 분석 도구로 나가기 전 마지막 검사. 이벤트별로 허용한 키·값 목록에 없는 것은 위반.
 * 새 이벤트를 추가하면 여기에도 적어야 전송된다(빠뜨리면 테스트가 실패).
 */
object EventPrivacy {
    private val YES_NO = setOf("true", "false")
    val ALLOWED: Map<String, Map<String, Set<String>>> = mapOf(
        "onboarding_complete" to emptyMap(),
        "trip_start" to mapOf(
            "mode" to setOf("subway", "point", "mixed"),
            "legs" to setOf("1", "2", "3+"),
            "stops" to setOf("1-3", "4-7", "8-15", "16+"),
            "from" to StartSource.entries.map { it.key }.toSet(),
        ),
        "alert_fired" to mapOf(
            "kind" to setOf("prepare", "arrive"),
            "target" to setOf("transfer", "destination"),
            "leg" to setOf("rail", "free"),
            "source" to setOf("gps", "estimated"),
        ),
        "trip_end" to mapOf(
            "reason" to EndReason.entries.map { it.key }.toSet(),
            "duration" to setOf("0-10", "10-20", "20-40", "40-60", "60+"),
            "reached" to YES_NO,
        ),
        "map_open" to mapOf("from" to MapSource.entries.map { it.key }.toSet()),
        "favorite_saved" to emptyMap(),
        "feedback_open" to emptyMap(),
        "ios_interest_open" to emptyMap(),
    )

    fun violations(name: String, params: Map<String, String>): List<String> {
        val allowed = ALLOWED[name] ?: return listOf("unknown event '$name'")
        return params.mapNotNull { (k, v) ->
            val values = allowed[k]
            when {
                values == null -> "$name: param '$k' not allowed"
                v !in values -> "$name: value for '$k' not in allowed set"
                else -> null
            }
        }
    }

    fun violations(e: AppEvent): List<String> = violations(e.name, e.params)
}
