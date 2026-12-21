package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable

@Serializable
enum class TripMode { SUBWAY, POINT }

@Serializable
enum class StopKind { BOARD, PASS, TRANSFER, DESTINATION }

/**
 * 이동 경로상의 한 지점. 지하철 모드에서는 역, 지점 모드에서는 출발점/목적지 두 개뿐이다.
 * [cumMeters], [cumSeconds]는 출발점 기준 누적 거리·예상 소요 시간.
 */
@Serializable
data class TripStop(
    val name: String,
    val lat: Double,
    val lon: Double,
    val kind: StopKind,
    val lineId: String? = null,
    val cumMeters: Double,
    val cumSeconds: Double,
) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
}

@Serializable
data class AlertSettings(
    /** 지하철: 도착/환승 N역 전에 준비 알림 */
    val stopsBefore: Int = 1,
    /** 지점 모드: 도착 N분 전에 준비 알림 */
    val minutesBefore: Int = 3,
    /** 도착 시 무음 모드에서도 울리는 알람음 */
    val alarmSound: Boolean = true,
    /** 이어폰 연결 시 음성 안내 */
    val speak: Boolean = true,
)

@Serializable
data class TripPlan(
    val mode: TripMode,
    val title: String,
    val stops: List<TripStop>,
    val alerts: AlertSettings = AlertSettings(),
) {
    init {
        require(stops.size >= 2) { "경로에는 최소 두 지점이 필요합니다" }
    }

    val totalMeters: Double get() = stops.last().cumMeters
    val totalSeconds: Double get() = stops.last().cumSeconds
    val destination: TripStop get() = stops.last()

    /** 알림 대상 지점의 인덱스(환승역 + 목적지). */
    val alertStopIndices: List<Int>
        get() = stops.indices.filter { stops[it].kind == StopKind.TRANSFER || it == stops.lastIndex }

    companion object {
        /** 버스·도보·택시 등 노선 정보 없이 목적지만 아는 이동. */
        fun toPoint(title: String, origin: GeoPoint, destination: GeoPoint, alerts: AlertSettings = AlertSettings()): TripPlan {
            val d = distanceMeters(origin, destination)
            return TripPlan(
                mode = TripMode.POINT,
                title = title,
                stops = listOf(
                    TripStop("출발", origin.lat, origin.lon, StopKind.BOARD, null, 0.0, 0.0),
                    TripStop(title, destination.lat, destination.lon, StopKind.DESTINATION, null, d, d / POINT_MODE_DEFAULT_SPEED_MPS),
                ),
                alerts = alerts,
            )
        }

        /** 시내버스 평균 운행 속도(정차 포함) 근사치 18km/h. */
        const val POINT_MODE_DEFAULT_SPEED_MPS = 5.0
    }
}
