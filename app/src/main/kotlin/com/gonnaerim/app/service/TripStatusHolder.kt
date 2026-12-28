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
    /** 최근 위치로 확인된 이동 중인지(탈것 표시의 흔들림에만 쓴다) */
    val moving: Boolean = false,
) {
    /** 지금 위치로 보여줄 좌표. 위치 신호가 최근 것이면 실측, 아니면 경로 위 추정 지점. */
    val currentPoint: GeoPoint
        get() = if (fix != null && progress.confidence == Confidence.GPS) fix else plan.pointAtAlong(progress.alongMeters)
    val currentIsEstimate: Boolean get() = !(fix != null && progress.confidence == Confidence.GPS)
}

/** 지금 울리는(또는 방금 보여준) 알림. 알림·앱 화면이 같은 내용을 쓴다. */
data class Ringing(
    val stopIndex: Int,
    val title: String,
    val text: String,
    /** 추정으로 울린 알람이면 "아직이에요"로 미룰 수 있다 */
    val canPostpone: Boolean = false,
    /** 볼륨 버튼이나 시간 초과로 소리만 멈췄다. 화면은 밀어서 닫을 때까지 남는다 */
    val muted: Boolean = false,
)

/** 서비스 → 화면 단방향 상태 공유. 같은 프로세스 안에서만 쓰인다. */
object TripStatusHolder {
    private val _status = MutableStateFlow<TripStatus?>(null)
    val status: StateFlow<TripStatus?> = _status.asStateFlow()

    private val _ringing = MutableStateFlow<Ringing?>(null)
    /** 알람이 울린 뒤 사용자가 끌 때까지 값이 있다. 앱 화면은 이때 전체를 '끄기' 화면으로 덮는다. */
    val ringing: StateFlow<Ringing?> = _ringing.asStateFlow()

    private val _watching = MutableStateFlow(false)
    /** 눌러서 켠 매일 알림이 출발을 기다리는 중 */
    val watching: StateFlow<Boolean> = _watching.asStateFlow()
    fun publishWatching(on: Boolean) { _watching.value = on }

    fun publish(s: TripStatus?) { _status.value = s }
    /** 앱 화면이 보이는 중이면 알람 화면이 이미 떠 있으므로 위로 뜨는 알림을 반복하지 않는다. */
    val uiVisible: Boolean get() = screens > 0
    @Volatile private var screens = 0
    fun screenShown() { screens++ }
    fun screenHidden() { screens-- }

    fun publishRinging(r: Ringing?) { _ringing.value = r }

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
        moving = p.confidence == Confidence.GPS && !p.beforeDeparture && !p.arrived && (p.lastFixAgeMs ?: Long.MAX_VALUE) < 20_000 && (e.speedEmaMps ?: 0.0) > 2.0,
    )
}
