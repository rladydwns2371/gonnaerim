package com.gonnaerim.app.data

import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import kotlinx.serialization.Serializable

/** 즐겨찾기·최근 목적지. 지하철은 역 ID, 지점 모드는 좌표로 저장한다. 모두 기기 안에만 저장된다. */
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
) {
    /** 같은 경로인지 판단하는 키(라벨 제외). */
    val routeKey: String get() = when (mode) {
        TripMode.SUBWAY -> "S:$fromStationId>$toStationId"
        TripMode.POINT -> "P:${destName}@${"%.4f".format(destLat)},${"%.4f".format(destLon)}"
    }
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
