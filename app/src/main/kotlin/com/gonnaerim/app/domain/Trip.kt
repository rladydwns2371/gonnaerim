package com.gonnaerim.app.domain

import kotlinx.serialization.Serializable

/** SUBWAY: 지하철만, POINT: 좌표 목적지 하나, MIXED: 지하철·좌표 구간을 이어 붙인 이동. */
@Serializable
enum class TripMode { SUBWAY, POINT, MIXED }

@Serializable
enum class StopKind { BOARD, PASS, TRANSFER, DESTINATION }

/**
 * 이동 경로상의 한 지점. 지하철 구간에서는 역, 좌표 구간에서는 내릴 곳(버스·도보 목적지)이다.
 * [cumMeters], [cumSeconds]는 출발점 기준 누적 거리·예상 소요 시간.
 * [free]: 직전 지점에서 이 지점까지가 노선 없이 좌표로만 가는 구간(버스·도보 등)인지. null이면 [TripPlan.mode]로 판단한다(이전 버전 저장 데이터 호환).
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
    val free: Boolean? = null,
) {
    val point: GeoPoint get() = GeoPoint(lat, lon)
}

@Serializable
data class AlertSettings(
    /** 미리 알림(짧은 진동): 지하철은 N역 전, 버스 등 좌표 구간은 [earlyMeters] 안. 0이면 끔 */
    val earlyStops: Int = 2,
    /** 내릴 때 알림을 조금 더 일찍(지하철: 앞 역에 들어설 때부터) */
    val roomy: Boolean = false,
    /** 내릴 때 무음 모드에서도 울리는 알람음 */
    val alarmSound: Boolean = true,
    /** 이어폰 연결 시 음성 안내 */
    val speak: Boolean = true,
) {
    /** 좌표 구간의 미리 알림 거리(직선). 시간이 아니라 거리로 정해 속도에 따라 들쭉날쭉하지 않게 한다. */
    val earlyMeters: Double get() = when (earlyStops) { 0 -> 0.0; 1 -> 700.0; 2 -> 1_200.0; else -> 2_000.0 }
}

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

    /** 알림 대상 지점의 인덱스(환승·갈아타는 곳 + 목적지). */
    val alertStopIndices: List<Int>
        get() = stops.indices.filter { stops[it].kind == StopKind.TRANSFER || it == stops.lastIndex }

    /** 구간 seg(= stops[seg] → stops[seg+1])가 좌표 구간인지. */
    fun segmentIsFree(seg: Int): Boolean = stops[seg + 1].free ?: (mode == TripMode.POINT)

    /** 누적 거리 [along]이 속한 구간 인덱스. 지점 위에 있으면 그 지점에서 시작하는 구간. */
    fun segmentAt(along: Double): Int = stops.indexOfLast { it.cumMeters <= along }.coerceIn(0, stops.lastIndex - 1)

    /** 노선 구간 [seg]과 이어진 노선 구간들의 범위(구간 인덱스). 좌표 구간을 만나면 끊긴다. */
    fun railRun(seg: Int): IntRange {
        var a = seg
        while (a > 0 && !segmentIsFree(a - 1)) a--
        var b = seg
        while (b < stops.lastIndex - 1 && !segmentIsFree(b + 1)) b++
        return a..b
    }

    /** 진행 막대·알림에서 한 덩어리로 보일 구간의 끝 지점들(환승, 이동 수단이 바뀌는 곳, 목적지). */
    val legEnds: List<Int>
        get() = (1..stops.lastIndex).filter { i ->
            stops[i].kind == StopKind.TRANSFER || i == stops.lastIndex || segmentIsFree(i - 1) != segmentIsFree(i)
        }

    /** 경로 위 누적 거리 [along]에 해당하는 좌표(직선 보간). 위치 신호가 없을 때 추정 위치 표시에 쓴다. */
    fun pointAtAlong(along: Double): GeoPoint {
        val seg = segmentAt(along)
        val a = stops[seg]; val b = stops[seg + 1]
        val len = b.cumMeters - a.cumMeters
        val r = if (len <= 0) 1.0 else ((along - a.cumMeters) / len).coerceIn(0.0, 1.0)
        return GeoPoint(a.lat + (b.lat - a.lat) * r, a.lon + (b.lon - a.lon) * r)
    }

    companion object {
        /** 버스·도보·택시 등 노선 정보 없이 목적지만 아는 이동. */
        fun toPoint(title: String, origin: GeoPoint, destination: GeoPoint, alerts: AlertSettings = AlertSettings()): TripPlan {
            val d = distanceMeters(origin, destination)
            return TripPlan(
                mode = TripMode.POINT,
                title = title,
                stops = listOf(
                    TripStop("출발", origin.lat, origin.lon, StopKind.BOARD, null, 0.0, 0.0),
                    TripStop(title, destination.lat, destination.lon, StopKind.DESTINATION, null, d, d / POINT_MODE_DEFAULT_SPEED_MPS, free = true),
                ),
                alerts = alerts,
            )
        }

        /**
         * 여러 구간(지하철 경로, 좌표 목적지)을 하나의 이동으로 잇는다.
         * 앞 구간의 끝과 다음 구간의 시작이 [SAME_PLACE_M]보다 멀면 그 사이를 도보 구간으로 넣는다.
         * 구간이 바뀌는 곳은 환승 지점(알림 대상)이 된다.
         */
        fun join(parts: List<TripPlan>, alerts: AlertSettings = parts.first().alerts): TripPlan {
            require(parts.isNotEmpty())
            if (parts.size == 1) return parts.single().copy(alerts = alerts)
            val out = mutableListOf<TripStop>()
            var offM = 0.0
            var offS = 0.0
            parts.forEachIndexed { pi, part ->
                val lastPart = pi == parts.lastIndex
                part.stops.forEachIndexed { si, s ->
                    if (pi > 0 && si == 0) {
                        val prev = out.last()
                        offM = prev.cumMeters
                        offS = prev.cumSeconds + LEG_CHANGE_SECONDS
                        val gap = distanceMeters(prev.point, s.point)
                        if (gap > SAME_PLACE_M) {
                            offM += gap; offS += gap / WALK_SPEED_MPS
                            out += s.copy(kind = StopKind.PASS, free = true, cumMeters = offM, cumSeconds = offS)
                        }
                        return@forEachIndexed
                    }
                    val kind = when {
                        out.isEmpty() -> StopKind.BOARD
                        lastPart && si == part.stops.lastIndex -> StopKind.DESTINATION
                        si == part.stops.lastIndex || s.kind == StopKind.DESTINATION -> StopKind.TRANSFER
                        else -> s.kind
                    }
                    out += s.copy(
                        kind = kind,
                        free = if (out.isEmpty()) null else (s.free ?: (part.mode == TripMode.POINT)),
                        cumMeters = offM + s.cumMeters,
                        cumSeconds = offS + s.cumSeconds,
                    )
                }
            }
            return TripPlan(TripMode.MIXED, "${out.first().name} → ${out.last().name}", out, alerts)
        }

        /** 시내버스 평균 운행 속도(정차 포함) 근사치 18km/h. */
        const val POINT_MODE_DEFAULT_SPEED_MPS = 5.0
        /** 도보 근사(우회 포함) */
        const val WALK_SPEED_MPS = 1.1
        /** 이동 수단을 갈아탈 때 걷고 기다리는 평균 시간 근사치 */
        const val LEG_CHANGE_SECONDS = 300.0
        /** 이 거리 안이면 같은 곳에서 갈아탄다고 본다 */
        const val SAME_PLACE_M = 200.0
    }
}
