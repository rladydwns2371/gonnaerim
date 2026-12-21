package com.gonnaerim.app.service

import com.gonnaerim.app.data.ActiveTrip
import com.gonnaerim.app.data.ActiveTripStore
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
)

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
        return TripStatus(t.plan, p, t.fired, t.arrivedAtMs, nowMs)
    }
}
