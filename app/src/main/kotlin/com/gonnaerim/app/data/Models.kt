package com.gonnaerim.app.data

import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import kotlinx.serialization.Serializable

/**
 * 즐겨찾기·최근 목적지. 지하철은 역 ID, 지점 모드는 좌표로 저장한다. 모두 기기 안에만 저장된다.
 * [next]: 갈아타고 이어 가는 구간들(지하철 내릴 역 또는 좌표 목적지).
 */
@Serializable
data class SavedTrip(
    val id: String,
    val label: String,
    val mode: TripMode,
    val fromStationId: String? = null,
    val toStationId: String? = null,
    val destName: String? = null,
    val destLat: Double? = null,
    val destLon: Double? = null,
    val lastUsedMs: Long = 0,
    val next: List<SavedLeg> = emptyList(),
) {
    /** 같은 경로인지 판단하는 키(라벨 제외). */
    val routeKey: String get() = when (mode) {
        TripMode.SUBWAY -> "S:$fromStationId>$toStationId"
        TripMode.POINT, TripMode.MIXED -> "P:${destName}@${"%.4f".format(destLat)},${"%.4f".format(destLon)}"
    } + next.joinToString("") { ">" + it.key }
}

/** 이어 가는 구간 하나: 지하철이면 내릴 역 ID, 아니면 좌표. */
@Serializable
data class SavedLeg(
    val stationId: String? = null,
    val name: String? = null,
    val lat: Double? = null,
    val lon: Double? = null,
) {
    val key: String get() = stationId?.let { "S:$it" } ?: "P:$name@${"%.4f".format(lat)},${"%.4f".format(lon)}"
}

@Serializable
data class ActiveTrip(
    val plan: TripPlan,
    val engine: EngineState,
    val fired: Set<String> = emptySet(),
    val arrivedAtMs: Long? = null,
)

data class UserSettings(
    val alerts: AlertSettings = AlertSettings(),
    val onboardingDone: Boolean = false,
)
