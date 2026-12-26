package com.gonnaerim.app.domain

/** 역 안내판처럼 짧게 쓰는 노선 표식. "2호선" → "2", "수인·분당선" → "수인분당". */
object LineLabel {
    private val metro = Regex("^(?:\\S+ )?(\\d)호선$")
    private val special = mapOf(
        "인천국제공항철도" to "공항철도",
        "인천공항 자기부상철도" to "자기부상",
        "부산 동해선 광역전철" to "동해",
        "김포 골드라인" to "김포골드",
        "부산김해경전철" to "부산김해",
        "우이신설선" to "우이신설",
        "대구 대경선" to "대경",
    )

    fun short(name: String): String = special[name]
        ?: metro.find(name)?.groupValues?.get(1)
        ?: name.replace("·", "").removeSuffix("호선").removeSuffix("경전철").removeSuffix("선").trim()

    /** 숫자 하나면 동그라미 표식, 아니면 글자 표식 */
    fun isNumber(label: String): Boolean = label.length == 1 && label[0].isDigit()
}
