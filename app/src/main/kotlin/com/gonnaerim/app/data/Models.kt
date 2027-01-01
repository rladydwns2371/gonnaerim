package com.gonnaerim.app.data

import com.gonnaerim.app.domain.AlarmStop
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.RouteKind
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import kotlinx.serialization.Serializable

/**
 * (이전 버전 형식 — [SavedRoute]로 옮길 때만 읽는다) 즐겨찾기·최근 목적지. 지하철은 역 ID, 지점 모드는 좌표로 저장한다. 모두 기기 안에만 저장된다.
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

/**
 * 저장된 길 하나(이용하면 자동으로 저장, 메뉴에서 이름을 붙이거나 위에 고정할 수 있다). 기기 안에만 있다.
 * 최종 목적지 [dest]가 기준이고 [vias]는 사용자가 직접 넣은 갈아탈 곳, 나머지 환승은 매번 자동으로 찾는다.
 */
@Serializable
data class SavedRoute(
    val id: String,
    val name: String? = null,
    val from: SavedLeg? = null,
    val dest: SavedLeg,
    val vias: List<SavedLeg> = emptyList(),
    val kind: RouteKind = RouteKind.FASTEST,
    val pinned: Boolean = false,
    /** 최근 이용 시각(최대 [MAX_USES]개). "지금 갈 길" 추천에만 쓴다. */
    val uses: List<Long> = emptyList(),
) {
    /** 같은 길인지(이름 제외). 역에서 시작하지 않는 길은 출발지를 따지지 않는다. */
    val key: String get() = (if (kind == RouteKind.DIRECT) "*" else from?.stationId ?: "*") + ">" + vias.joinToString(">") { it.key } + ">" + dest.key + ":" + (if (kind == RouteKind.DIRECT) "D" else "R")
    val lastUsedMs: Long get() = uses.maxOrNull() ?: 0

    companion object {
        const val MAX_USES = 12

        /** 이전 버전 즐겨찾기·최근 → 새 형식. 이어 가기 구간의 마지막이 최종 목적지가 된다. */
        fun fromLegacy(t: SavedTrip, pinned: Boolean): SavedRoute? {
            val first = if (t.mode == TripMode.SUBWAY) SavedLeg(stationId = t.toStationId ?: return null)
            else SavedLeg(name = t.destName, lat = t.destLat ?: return null, lon = t.destLon ?: return null)
            val all = listOf(first) + t.next
            return SavedRoute(
                id = t.id, from = t.fromStationId?.let { SavedLeg(stationId = it) }, dest = all.last(), vias = all.dropLast(1),
                kind = if (t.mode == TripMode.SUBWAY || t.next.isNotEmpty()) RouteKind.FASTEST else RouteKind.DIRECT,
                pinned = pinned, uses = if (t.lastUsedMs > 0) listOf(t.lastUsedMs) else emptyList(),
            )
        }
    }
}

@Serializable
data class ActiveTrip(
    val plan: TripPlan,
    val engine: EngineState,
    val fired: Set<String> = emptySet(),
    /** 목적지의 '내릴 때 알림'이 울린 시각 */
    val arrivedAtMs: Long? = null,
    /** 실제 위치로 목적지 도착이 확인된 시각 */
    val reachedAtMs: Long? = null,
    /** 매일 알림으로 저절로 켜진 이동이면 그 알림 */
    val auto: AutoTrip? = null,
)

/** [key]는 그날 그 알림을 가리킨다(끝나면 그날은 다시 켜지 않는다). */
@Serializable
data class AutoTrip(
    val key: String, val stops: List<AlarmStop>,
    /** 사용자가 눌러서 켠 날: 끝나도 서비스를 내리지 않고 다음 출발을 기다린다 */
    val waiting: Boolean = false,
)

data class UserSettings(
    val alerts: AlertSettings = AlertSettings(),
    /** 알림 시점·근거를 기기에 기록(제보용, 기본 꺼짐) */
    val diagnostics: Boolean = false,
    /** 준비 화면(권한 켜기)을 이미 보여줬다 */
    val setupSeen: Boolean = false,
)
