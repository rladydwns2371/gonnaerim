package com.gonnaerim.app.domain

enum class AlertType { PREPARE, ARRIVE }

data class AlertEvent(val stopIndex: Int, val type: AlertType, val stop: TripStop, val isFinal: Boolean) {
    val key: String get() = key(stopIndex, type)

    companion object {
        fun key(index: Int, type: AlertType) = "$index:${type.name}"
    }
}

/**
 * 알림 시점을 결정한다. 같은 알림은 [fired]에 기록된 키로 한 번만 울린다.
 * 위치가 추정 상태일 때는 늦게 울리는 것보다 일찍 울리는 편이 낫기 때문에 기준을 앞당긴다.
 */
object AlertPolicy {
    const val SUBWAY_ARRIVE_METERS = 400.0
    const val SUBWAY_ARRIVE_SECONDS_ESTIMATED = 60.0
    const val ESTIMATE_EARLY_MARGIN_SECONDS = 60.0
    const val SUBWAY_SECONDS_PER_STOP = 120.0
    const val POINT_PREPARE_METERS = 800.0
    const val POINT_ARRIVE_METERS = 300.0
    const val SHORT_LEG_MARGIN_METERS = 200.0

    /** 같은 틱에 여러 알림이 나오면 하나만 울린다: '지금 내리세요'가 '곧 도착'보다, 뒤 지점이 앞 지점보다 우선. */
    fun mostUrgent(events: List<AlertEvent>): AlertEvent =
        events.maxBy { (if (it.type == AlertType.ARRIVE) 10_000 else 0) + it.stopIndex }

    fun evaluate(engine: ProgressEngine, progress: TripProgress, fired: Set<String>): List<AlertEvent> {
        val plan = engine.plan
        val out = mutableListOf<AlertEvent>()
        for (k in plan.alertStopIndices) {
            if (k <= 0) continue
            val stop = plan.stops[k]
            val isFinal = k == plan.stops.lastIndex
            // 이미 한참 지나간 지점은 늦은 알림으로 혼란을 주지 않도록 건너뛴다(목적지는 예외)
            if (!isFinal && progress.passedIndex > k) continue
            val arrive = shouldArrive(engine, progress, k)
            val prepare = arrive || shouldPrepare(engine, progress, k)
            val arriveKey = AlertEvent.key(k, AlertType.ARRIVE)
            val prepareKey = AlertEvent.key(k, AlertType.PREPARE)
            when {
                arrive && arriveKey !in fired -> out += AlertEvent(k, AlertType.ARRIVE, stop, isFinal)
                prepare && prepareKey !in fired && arriveKey !in fired -> out += AlertEvent(k, AlertType.PREPARE, stop, isFinal)
            }
        }
        return out
    }

    /** 이벤트를 기록할 때 함께 막아야 하는 키(도착이 울렸으면 준비 알림은 더 이상 필요 없다). */
    fun keysToRecord(event: AlertEvent): List<String> = when (event.type) {
        AlertType.ARRIVE -> listOf(event.key, AlertEvent.key(event.stopIndex, AlertType.PREPARE))
        AlertType.PREPARE -> listOf(event.key)
    }

    // 지점 k로 들어가는 구간의 종류(노선/좌표)에 따라 기준이 다르다.
    private fun shouldPrepare(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        return if (plan.segmentIsFree(k - 1)) {
            // 좌표 구간: 그 구간을 지나고 있을 때만(앞 구간에서 직선거리만 가까워 미리 울리는 것 방지).
            // 갈아탄 직후 바로 '곧 도착'이 울리는 짧은 구간은 준비 알림 없이 도착 알림만 준다.
            val legMeters = plan.stops[k].cumMeters - plan.stops[k - 1].cumMeters
            val shortAfterChange = k - 1 > 0 && legMeters <= POINT_PREPARE_METERS + SHORT_LEG_MARGIN_METERS
            !shortAfterChange && p.segment >= k - 1 && p.confidence != Confidence.WAITING &&
                (engine.secondsUntil(k, p) <= plan.alerts.minutesBefore * 60.0 || plan.stops[k].cumMeters - p.alongMeters <= POINT_PREPARE_METERS)
        } else {
            val stopsUntil = k - p.passedIndex
            // 추정 상태에서는 역 판정이 늦을 수 있으므로 예상 시간 기준으로도 한 번 더 확인한다
            val earlyByTime = p.confidence == Confidence.ESTIMATED &&
                engine.secondsUntil(k, p) <= plan.alerts.stopsBefore * SUBWAY_SECONDS_PER_STOP + ESTIMATE_EARLY_MARGIN_SECONDS
            stopsUntil <= plan.alerts.stopsBefore || earlyByTime
        }
    }

    private fun shouldArrive(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        val metersUntil = plan.stops[k].cumMeters - p.alongMeters
        return if (plan.segmentIsFree(k - 1)) {
            p.segment >= k - 1 && p.confidence != Confidence.WAITING && metersUntil <= POINT_ARRIVE_METERS
        } else {
            if (p.confidence == Confidence.ESTIMATED) engine.secondsUntil(k, p) <= SUBWAY_ARRIVE_SECONDS_ESTIMATED
            else metersUntil <= SUBWAY_ARRIVE_METERS
        }
    }
}
