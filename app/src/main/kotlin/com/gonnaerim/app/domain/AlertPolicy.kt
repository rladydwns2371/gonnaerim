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

    private fun shouldPrepare(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        return when (plan.mode) {
            TripMode.SUBWAY -> {
                val stopsUntil = k - p.passedIndex
                // 추정 상태에서는 역 판정이 늦을 수 있으므로 예상 시간 기준으로도 한 번 더 확인한다
                val earlyByTime = p.confidence == Confidence.ESTIMATED &&
                    engine.secondsUntil(k, p) <= plan.alerts.stopsBefore * SUBWAY_SECONDS_PER_STOP + ESTIMATE_EARLY_MARGIN_SECONDS
                stopsUntil <= plan.alerts.stopsBefore || earlyByTime
            }
            TripMode.POINT -> p.confidence != Confidence.WAITING &&
                (p.remainingSeconds <= plan.alerts.minutesBefore * 60.0 || p.remainingMeters <= POINT_PREPARE_METERS)
        }
    }

    private fun shouldArrive(engine: ProgressEngine, p: TripProgress, k: Int): Boolean {
        val plan = engine.plan
        return when (plan.mode) {
            TripMode.SUBWAY -> {
                val metersUntil = plan.stops[k].cumMeters - p.alongMeters
                if (p.confidence == Confidence.ESTIMATED) engine.secondsUntil(k, p) <= SUBWAY_ARRIVE_SECONDS_ESTIMATED
                else metersUntil <= SUBWAY_ARRIVE_METERS
            }
            TripMode.POINT -> p.confidence != Confidence.WAITING && p.remainingMeters <= POINT_ARRIVE_METERS
        }
    }
}
