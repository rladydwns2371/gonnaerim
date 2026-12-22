package com.gonnaerim.app.service

import com.gonnaerim.app.data.ActiveTrip
import com.gonnaerim.app.data.ActiveTripStore
import com.gonnaerim.app.domain.Confidence
import com.gonnaerim.app.domain.EngineState
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.ProgressEngine
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripProgress
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class TripStatus(
    val plan: TripPlan,
    val progress: TripProgress,
    val fired: Set<String>,
    val arrivedAtMs: Long?,
    val updatedAtMs: Long,
    /** 마지막으로 받은 실제 위치(없을 수 있음)와 오차 반경 */
    val fix: GeoPoint? = null,
    val fixAccuracyM: Float? = null,
) {
    /** 지금 위치로 보여줄 좌표. 위치 신호가 최근 것이면 실측, 아니면 경로 위 추정 지점. */
    val currentPoint: GeoPoint
        get() = if (fix != null && progress.confidence == Confidence.GPS) fix else plan.pointAtAlong(progress.alongMeters)
    val currentIsEstimate: Boolean get() = !(fix != null && progress.confidence == Confidence.GPS)
}

/** 서비스 → 화면 단방향 상태 공유. 같은 프로세스 안에서만 쓰인다. */
object TripStatusHolder {
    private val _status = MutableStateFlow<TripStatus?>(null)
    val status: StateFlow<TripStatus?> = _status.asStateFlow()

    fun publish(s: TripStatus?) { _status.value = s }

    /** 앱 시작 시 저장된 이동이 있으면 서비스 갱신 전에도 화면이 바로 보여줄 수 있게 한다. */
    fun restoreFrom(store: ActiveTripStore) {
        val t = store.load() ?: return
        publish(snapshot(t, System.currentTimeMillis()))
    }

    fun snapshot(t: ActiveTrip, nowMs: Long): TripStatus {
        val p = ProgressEngine(t.plan, t.engine).progressAt(nowMs)
        return of(t.plan, p, t.fired, t.arrivedAtMs, nowMs, t.engine)
    }

    fun of(plan: TripPlan, p: TripProgress, fired: Set<String>, arrivedAtMs: Long?, nowMs: Long, e: EngineState) = TripStatus(
        plan, p, fired, arrivedAtMs, nowMs,
        fix = if (e.lastFixLat != null && e.lastFixLon != null) GeoPoint(e.lastFixLat, e.lastFixLon) else null,
        fixAccuracyM = e.lastAccuracyM,
    )
}
