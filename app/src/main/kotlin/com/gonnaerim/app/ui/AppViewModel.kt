package com.gonnaerim.app.ui

import android.app.Application
import android.location.Geocoder
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gonnaerim.app.GonnaerimApp
import com.gonnaerim.app.alarm.DailyAlarms
import com.gonnaerim.app.alarm.canStartByItself
import com.gonnaerim.app.data.AutoTrip
import com.gonnaerim.app.domain.AlarmDay
import com.gonnaerim.app.domain.AlarmLeg
import com.gonnaerim.app.domain.AlarmPlace
import com.gonnaerim.app.domain.AlarmPlanner
import com.gonnaerim.app.domain.AlarmTurn
import com.gonnaerim.app.domain.DailyAlarm
import com.gonnaerim.app.domain.Direction
import com.gonnaerim.app.data.UserSettings
import com.gonnaerim.app.domain.BusStops
import com.gonnaerim.app.domain.StopGroup
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.LocationFix
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.service.TripLog
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

data class Place(val name: String, val address: String, val point: GeoPoint, val isStop: Boolean = false)

data class SearchState(
    val query: String = "",
    val stations: List<Station> = emptyList(),
    val stops: List<StopGroup> = emptyList(),
    val places: List<Place> = emptyList(),
    val placesLoading: Boolean = false,
    val placesError: String? = null,
)

/** 고치는 중인 한 방향. */
data class LegDraft(val dest: AlarmPlace? = null, val byBus: Boolean = false, val vias: List<AlarmPlace> = emptyList()) {
    fun leg(): AlarmLeg? = dest?.let { AlarmLeg(it, byBus, vias) }
    companion object { fun of(l: AlarmLeg) = LegDraft(l.dest, l.byBus, l.vias) }
}

/** 새로 만들거나 고치는 중인 매일 알림. */
data class AlarmDraft(
    val id: String? = null, val name: String = "", val days: Set<Int> = setOf(1, 2, 3, 4, 5), val twice: Boolean = true,
    val go: LegDraft = LegDraft(), val back: LegDraft = LegDraft(),
) {
    val isNew: Boolean get() = id == null
    /** 저장하려면 더 필요한 것(버튼에 그대로 쓴다) */
    val missing: String? get() = when {
        go.dest == null -> if (twice) "갈 때 내릴 곳을 골라 주세요" else "내릴 곳을 골라 주세요"
        twice && back.dest == null -> "올 때 내릴 곳을 골라 주세요"
        days.isEmpty() -> "요일을 골라 주세요"
        else -> null
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app as GonnaerimApp

    private val _network = MutableStateFlow<SubwayNetwork?>(null)
    val network: StateFlow<SubwayNetwork?> = _network.asStateFlow()

    val settings: StateFlow<UserSettings?> = g.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val trip = TripStatusHolder.status
    val ringing = TripStatusHolder.ringing

    val watching = TripStatusHolder.watching

    /** null = 아직 읽는 중 */
    val alarms: StateFlow<List<DailyAlarm>?> = g.prefs.alarms.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val dayTick = MutableStateFlow(0)
    /** 오늘 아직 울리지 않은 것 */
    val leftToday: StateFlow<List<AlarmTurn>> = combine(g.prefs.alarms, g.prefs.alarmsDone, dayTick) { _, _, _ -> DailyAlarms.left(getApplication()) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** 앱이 보일 때 한 번 받아 둔 현재 위치. 검색에서 가까운 것을 먼저 보여주는 데 쓴다. */
    private val here = MutableStateFlow<LocationFix?>(null)

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var placeJob: Job? = null
    private var stopJob: Job? = null

    private val _stops = MutableStateFlow<BusStops?>(null)
    val stops: StateFlow<BusStops?> = _stops.asStateFlow()
    val herePoint: StateFlow<GeoPoint?> = here.map { it?.point }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** 지도에서 찾는 동안은 보고 있는 곳에서 가까운 정류장을 먼저 보여준다 */
    private var mapCenter: GeoPoint? = null

    private val _edit = MutableStateFlow<AlarmDraft?>(null)
    /** 고치는 중인 알림. null이면 목록 */
    val edit: StateFlow<AlarmDraft?> = _edit.asStateFlow()

    init {
        viewModelScope.launch { _network.value = runCatching { g.network.await() }.getOrNull() }
    }

    /** 화면이 보일 때 호출. 권한이 이미 있을 때만 위치를 받아 둔다(여기서 권한을 요청하지 않는다). */
    fun refreshHere() {
        dayTick.update { it + 1 }
        if (trip.value == null) locateMe()
    }

    /** 지도에 표시할 내 위치를 새로 받는다. */
    fun locateMe() {
        if (freshHere() == null) viewModelScope.launch { LocationTracker.currentLocation(getApplication())?.let { here.value = it } }
    }

    fun setMapCenter(p: GeoPoint?) { mapCenter = p }

    /** 정류장 데이터를 미리 읽어 둔다. 검색 화면을 열 때 부른다. */
    fun loadStops() {
        if (_stops.value == null) viewModelScope.launch { _stops.value = runCatching { g.busStops.await() }.getOrNull() }
    }

    private fun freshHere(): LocationFix? = here.value?.takeIf { System.currentTimeMillis() - it.timeMs < HERE_VALID_MS }

    // ---- 검색(목적지·갈아탈 곳 공용) ----
    fun setQuery(q: String) {
        val net = _network.value
        _search.update { it.copy(query = q, stations = net?.search(q, 20).orEmpty(), stops = emptyList(), places = emptyList(), placesError = null, placesLoading = q.trim().length >= 2) }
        stopJob?.cancel()
        if (q.trim().length >= 2) stopJob = viewModelScope.launch {
            delay(150)
            val all = _stops.filterNotNull().first()
            val found = withContext(Dispatchers.Default) { all.search(q, mapCenter ?: here.value?.point, MAX_STOP_RESULTS) }
            _search.update { if (it.query == q) it.copy(stops = found) else it }
        }
        placeJob?.cancel()
        if (q.trim().length >= 2) placeJob = viewModelScope.launch { delay(450); searchPlaces(q.trim()) }
    }

    private suspend fun searchPlaces(q: String) {
        if (!Geocoder.isPresent()) { _search.update { it.copy(placesLoading = false, placesError = "이 기기에서는 주소 검색을 쓸 수 없어요") }; return }
        val results = runCatching { geocode(q) }
        _search.update {
            if (it.query.trim() != q) it
            else it.copy(
                placesLoading = false,
                places = results.getOrDefault(emptyList()),
                placesError = if (results.isFailure) "주소 검색에 실패했어요. 인터넷 연결을 확인해 주세요" else null,
            )
        }
    }

    private suspend fun geocode(q: String): List<Place> = withContext(Dispatchers.IO) { withTimeout(PLACE_TIMEOUT_MS) {
        val geocoder = Geocoder(getApplication(), Locale.KOREA)
        val list = if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocationName(q, 6, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<android.location.Address>) = cont.resume(addresses)
                    override fun onError(errorMessage: String?) = cont.resume(emptyList())
                })
            }
        } else {
            @Suppress("DEPRECATION")
            geocoder.getFromLocationName(q, 6).orEmpty()
        }
        list.filter { it.hasLatitude() && it.hasLongitude() }.map { a ->
            val line = a.getAddressLine(0).orEmpty().removePrefix("대한민국 ").trim()
            Place(name = a.featureName?.takeIf { f -> f.isNotBlank() && f.any { !it.isDigit() } } ?: q, address = line, point = GeoPoint(a.latitude, a.longitude))
        }.distinctBy { it.address }
    } }

    fun clearSearch() { placeJob?.cancel(); stopJob?.cancel(); _search.value = SearchState() }

    // ---- 매일 알림 ----
    fun edit(a: DailyAlarm?) {
        _edit.value = if (a == null) AlarmDraft() else AlarmDraft(a.id, a.name, a.days, a.back != null, LegDraft.of(a.go), a.back?.let { LegDraft.of(it) } ?: LegDraft())
    }
    fun updateEdit(change: (AlarmDraft) -> AlarmDraft) = _edit.update { it?.let(change) }
    fun closeEdit() { _edit.value = null; clearSearch() }

    fun pickStation(dir: Direction, st: Station, via: Boolean) = pick(dir, AlarmPlace(st.name, st.point.lat, st.point.lon, st.id), via, byBus = false)
    fun pickPlace(dir: Direction, p: Place, via: Boolean) = pick(dir, AlarmPlace(p.name, p.point.lat, p.point.lon), via, byBus = p.isStop)

    private fun pick(dir: Direction, p: AlarmPlace, via: Boolean, byBus: Boolean) {
        clearSearch()
        fun put(l: LegDraft) = if (via) l.copy(vias = l.vias + p) else l.copy(dest = p, byBus = byBus)
        updateEdit { if (dir == Direction.GO) it.copy(go = put(it.go)) else it.copy(back = put(it.back)) }
    }

    /** 저장한다. 빠진 것이 있으면 null. */
    suspend fun saveEdit(): DailyAlarm? {
        val d = _edit.value ?: return null
        if (d.missing != null) return null
        val a = DailyAlarm(d.id ?: UUID.randomUUID().toString(), d.name.trim().ifEmpty { "출근" }, d.days, d.go.leg()!!, if (d.twice) d.back.leg() else null)
        g.prefs.saveAlarm(a)
        closeEdit()
        return a
    }

    fun deleteEdit() = viewModelScope.launch {
        _edit.value?.id?.let { g.prefs.removeAlarm(it) }
        closeEdit()
        syncAlarms()
    }

    suspend fun setEnabled(a: DailyAlarm, on: Boolean) { g.prefs.saveAlarm(a.copy(enabled = on)); if (!on) syncAlarms() }

    /**
     * 바뀐 알림을 시스템에 다시 건다.
     * @param now 방금 켰다: 저절로 켤 수 없는 상태면 앱이 보이는 지금 바로 기다리기 시작한다
     */
    suspend fun syncAlarms(now: Boolean = false) {
        val context = getApplication<Application>()
        if (context.canStartByItself() && !DailyAlarms.fenceFailed.value && watching.value) { TripService.send(context, TripService.ACTION_STOP); return } // 내리면서 울타리로 바꿔 건다
        DailyAlarms.sync(context)
        val auto = context.canStartByItself() && !DailyAlarms.fenceFailed.value
        if (now && !auto && context.hasLocationPermission() && trip.value == null && DailyAlarms.left(context).isNotEmpty()) runCatching { TripService.watch(context) }
    }

    /** "지금 켜기": 이미 집을 나섰을 때. 못 켜면 이유를 돌려준다. */
    suspend fun startNow(id: String): String? {
        val a = alarms.value?.firstOrNull { it.id == id } ?: return "알림을 찾지 못했어요"
        val fix = freshHere() ?: LocationTracker.currentLocation(getApplication()) ?: return "현재 위치를 못 찾았어요"
        val turn = AlarmDay.heading(DailyAlarms.turns(a), fix.point) ?: return "이미 내릴 곳 근처예요"
        val alerts = g.prefs.settings.first().alerts
        val net = _network.filterNotNull().first()
        val plan = withContext(Dispatchers.Default) { AlarmPlanner.plan(net, fix.point, turn.leg, alerts) }
        TripService.start(getApplication(), plan, AutoTrip(turn.key, turn.leg, waiting = !getApplication<Application>().canStartByItself()))
        closeEdit()
        return null
    }

    fun updateAlerts(a: AlertSettings) = viewModelScope.launch { g.prefs.updateAlerts(a) }
    fun setDiagnostics(on: Boolean) = viewModelScope.launch { g.prefs.setDiagnostics(on) }
    fun clearRecents() = viewModelScope.launch { g.prefs.clearRoutes(); TripLog.clear(getApplication()) }

    fun stopTrip() = TripService.send(getApplication(), TripService.ACTION_STOP)
    fun silence() { SystemChecks.stopTestAlert(); if (trip.value != null) TripService.send(getApplication(), TripService.ACTION_SILENCE) }
    fun notYet(index: Int) = TripService.send(getApplication(), TripService.ACTION_NOT_YET, index)
    fun departed() = TripService.send(getApplication(), TripService.ACTION_DEPARTED)
    fun anchorAt(index: Int) = TripService.send(getApplication(), TripService.ACTION_ANCHOR, index)

    companion object {
        /** 받아 둔 위치를 다시 쓰는 시간 */
        const val HERE_VALID_MS = 30_000L
        /** 장소 검색이 응답하지 않으면 계속 기다리게 두지 않는다 */
        private const val PLACE_TIMEOUT_MS = 8_000L
        private const val MAX_STOP_RESULTS = 12
    }
}
