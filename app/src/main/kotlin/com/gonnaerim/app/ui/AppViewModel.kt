package com.gonnaerim.app.ui

import android.app.Application
import android.location.Geocoder
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gonnaerim.app.GonnaerimApp
import com.gonnaerim.app.data.SavedLeg
import com.gonnaerim.app.data.SavedRoute
import com.gonnaerim.app.data.UserSettings
import com.gonnaerim.app.domain.BusStops
import com.gonnaerim.app.domain.StopGroup
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.JourneyOption
import com.gonnaerim.app.domain.JourneyPlanner
import com.gonnaerim.app.domain.LocationFix
import com.gonnaerim.app.domain.RouteHabit
import com.gonnaerim.app.domain.RouteKind
import com.gonnaerim.app.domain.Spot
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.TripSuggester
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.StartSource
import com.gonnaerim.app.domain.projectOntoSegment
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.service.TripLog
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import java.util.Locale
import java.util.Optional
import java.util.TimeZone
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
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
import kotlinx.coroutines.flow.flowOn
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

/** 출발 전 확인할 이동. 최종 목적지만 있으면 나머지(타는 역·환승)는 자동으로 채운다. */
data class Draft(
    val dest: Spot,
    val address: String = "",
    /** 버스정류장을 골랐다: 근처에 지하철역이 있어도 버스 길을 먼저 고른다 */
    val byBus: Boolean = false,
    val vias: List<Spot> = emptyList(),
    /** 지금 위치(지하철역으로 직접 고르면 stationId가 있다) */
    val origin: Spot? = null,
    val pickedOrigin: Boolean = false,
    val locating: Boolean = false,
    val options: List<JourneyOption> = emptyList(),
    val selected: Int = 0,
    val nearby: List<Pair<Station, Double>> = emptyList(),
    val error: String? = null,
) {
    val option: JourneyOption? get() = options.getOrNull(selected)
}

/** 홈에 보여줄 저장된 길. [reversed]면 저장된 길을 거꾸로 가는 제안. */
data class RouteCard(
    val route: SavedRoute, val title: String, val subtitle: String, val rail: Boolean, val reversed: Boolean = false,
    /** 저장된 출발역 기준으로 그린 길(지하철만). 못 그리면 비어 있다 */
    val legs: List<RouteLeg> = emptyList(), val from: String? = null, val seconds: Double? = null,
) {
    val cardId: String get() = if (reversed) "r:${route.id}" else route.id
}

/** 홈의 노선 그림 한 구간: [line]이 null이면 버스·도보. */
data class RouteLeg(val line: String?, val color: String?, val to: String)

data class HomeRoutes(val best: RouteCard? = null, val others: List<RouteCard> = emptyList())

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app as GonnaerimApp

    private val _network = MutableStateFlow<SubwayNetwork?>(null)
    val network: StateFlow<SubwayNetwork?> = _network.asStateFlow()

    val settings: StateFlow<UserSettings?> = g.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    private val routes: StateFlow<List<SavedRoute>?> = g.prefs.routes.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val trip = TripStatusHolder.status
    val ringing = TripStatusHolder.ringing

    /** 앱이 보일 때 한 번 받아 둔 현재 위치. 홈 추천과 타는 역 찾기에 쓴다. */
    private val here = MutableStateFlow<LocationFix?>(null)

    /**
     * 홈 순서를 정하는 데 쓰는 위치. 화면이 뜬 뒤 늦게 도착한 위치로는 순서를 바꾸지 않는다
     * ("바로 출발"을 누르는 순간 다른 길로 바뀌면 안 된다). null = 아직 확인 전
     */
    private class HomeHere(val fix: LocationFix?)
    private val homeHere = MutableStateFlow<HomeHere?>(null)

    /** null = 아직 읽는 중 */
    val home: StateFlow<HomeRoutes?> = combine(routes, _network, homeHere) { list, net, at ->
        if (list == null || net == null || at == null) null else homeRoutes(list, net, at.fix?.point)
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()
    private var placeJob: Job? = null
    private var stopJob: Job? = null

    private val _stops = MutableStateFlow<BusStops?>(null)
    val stops: StateFlow<BusStops?> = _stops.asStateFlow()
    val herePoint: StateFlow<GeoPoint?> = here.map { it?.point }.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    /** 지도에서 찾는 동안은 보고 있는 곳에서 가까운 정류장을 먼저 보여준다 */
    private var mapCenter: GeoPoint? = null

    private val _draft = MutableStateFlow<Draft?>(null)
    val draft: StateFlow<Draft?> = _draft.asStateFlow()
    private var suggestJob: Job? = null

    init {
        viewModelScope.launch { _network.value = runCatching { g.network.await() }.getOrNull() }
    }

    /** 화면이 보일 때 호출. 권한이 이미 있을 때만 위치를 받아 둔다(여기서 권한을 요청하지 않는다). */
    fun refreshHere() {
        if (trip.value != null) { if (homeHere.value == null) homeHere.value = HomeHere(null); return }
        val shownAt = System.currentTimeMillis()
        viewModelScope.launch {
            homeHere.value = HomeHere(LocationTracker.recentLocation(getApplication(), HOME_RECENT_MS))
            LocationTracker.currentLocation(getApplication())?.let {
                here.value = it
                if (System.currentTimeMillis() - shownAt < HOME_SETTLE_MS) homeHere.value = HomeHere(it)
            }
        }
    }

    /** 지도에 표시할 내 위치만 새로 받는다(홈 순서는 건드리지 않는다). */
    fun locateMe() {
        if (freshHere() == null) viewModelScope.launch { LocationTracker.currentLocation(getApplication())?.let { here.value = it } }
    }

    fun setMapCenter(p: GeoPoint?) { mapCenter = p }

    /** 정류장 데이터를 미리 읽어 둔다. 검색 화면을 열 때 부른다. */
    fun loadStops() {
        if (_stops.value == null) viewModelScope.launch { _stops.value = runCatching { g.busStops.await() }.getOrNull() }
    }

    private fun freshHere(): LocationFix? = here.value?.takeIf { System.currentTimeMillis() - it.timeMs < HERE_VALID_MS }

    // ---- 홈: 저장된 길 ----
    private fun spot(leg: SavedLeg, net: SubwayNetwork): Spot? {
        leg.stationId?.let { id -> return net.stations[id]?.let { Spot(it.name, it.point, it.id) } }
        return Spot(leg.name ?: "목적지", GeoPoint(leg.lat ?: return null, leg.lon ?: return null))
    }

    private fun homeRoutes(list: List<SavedRoute>, net: SubwayNetwork, at: GeoPoint?): HomeRoutes {
        val now = System.currentTimeMillis()
        val usable = list.filter { spot(it.dest, net) != null }
        val byId = usable.associateBy { it.id }
        val habits = usable.map { r ->
            RouteHabit(r.id, r.from?.let { spot(it, net) }?.point, spot(r.dest, net)!!.point, r.pinned, r.uses)
        }
        val ranked = TripSuggester.rank(habits, now, TimeZone.getDefault().getOffset(now).toLong(), at)
        val cards = ranked.mapNotNull { s -> byId[s.id]?.let { card(if (s.reversed) reversed(it) ?: return@mapNotNull null else it, net, s.reversed) } }
        return HomeRoutes(cards.firstOrNull(), cards.drop(1).filterNot { it.reversed })
    }

    private fun reversed(r: SavedRoute): SavedRoute? = r.from?.let { r.copy(from = r.dest, dest = if (it.stationId == null && it.name == "출발") it.copy(name = "처음 탄 곳") else it, vias = r.vias.reversed()) }

    private fun card(r: SavedRoute, net: SubwayNetwork, reversed: Boolean): RouteCard {
        val from = r.from?.takeIf { r.kind != RouteKind.DIRECT }?.let { spot(it, net) }?.name
        val dest = spot(r.dest, net)?.name ?: "목적지"
        val path = (listOfNotNull(from) + r.vias.mapNotNull { spot(it, net)?.name } + dest).takeIf { it.size > 1 || r.name != null }?.joinToString(" → ")
        val by = when (r.kind) { RouteKind.DIRECT -> "버스·택시"; RouteKind.RAIL_BUS -> "지하철·버스"; else -> "지하철" }
        val title = if (reversed) "돌아가는 길 · $dest" else r.name ?: dest
        val plan = planOf(r, net)
        return RouteCard(r, title, listOfNotNull(path, by).joinToString(" · "), rail = r.kind != RouteKind.DIRECT, reversed = reversed,
            legs = plan?.legEnds.orEmpty().map { i ->
                val s = plan!!.stops[i]
                val line = if (plan.segmentIsFree(i - 1)) null else net.lines[s.lineId]
                RouteLeg(line?.name, line?.color, s.name)
            },
            from = plan?.stops?.first()?.name, seconds = plan?.totalSeconds)
    }

    /** 홈이 다시 그려질 때마다 길을 새로 찾지 않도록 기억해 둔다. */
    private val planCache = ConcurrentHashMap<String, Optional<TripPlan>>()
    private fun planOf(r: SavedRoute, net: SubwayNetwork): TripPlan? {
        if (r.kind == RouteKind.DIRECT) return null
        val from = r.from?.let { spot(it, net) } ?: return null
        val dest = spot(r.dest, net) ?: return null
        return planCache.getOrPut("${r.kind}|${r.from}|${r.vias}|${r.dest}") {
            val list = JourneyPlanner(net).suggest(from, dest, r.vias.mapNotNull { spot(it, net) })
            Optional.ofNullable((list.firstOrNull { it.kind == r.kind } ?: list.firstOrNull { it.usesRail })?.plan)
        }.orElse(null)
    }

    fun rename(r: SavedRoute, name: String) = viewModelScope.launch {
        if (r.name == null && name.isNotBlank()) Telemetry.log(AppEvent.FavoriteSaved)
        g.prefs.rename(r.id, name)
    }
    fun setPinned(r: SavedRoute, pinned: Boolean) = viewModelScope.launch {
        if (pinned) Telemetry.log(AppEvent.FavoriteSaved)
        g.prefs.setPinned(r.id, pinned)
    }
    fun removeRoute(r: SavedRoute) = viewModelScope.launch { g.prefs.removeRoute(r.id) }
    fun reverseOf(r: SavedRoute): SavedRoute? = reversed(r)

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

    // ---- 이동 준비 ----
    fun chooseStation(st: Station) = open(Draft(dest = Spot(st.name, st.point, st.id)))
    fun choosePlace(p: Place) = open(Draft(dest = Spot(p.name, p.point), address = p.address, byBus = p.isStop))

    private fun open(d: Draft) {
        clearSearch()
        _draft.value = d
        locateOrigin()
    }

    /** 지금 위치를 찾아 길을 제안한다. 방금 받아 둔 위치가 있으면 기다리지 않는다. */
    fun locateOrigin() {
        val d = _draft.value ?: return
        if (d.pickedOrigin) return
        if (!getApplication<Application>().hasLocationPermission()) {
            _draft.value = d.copy(locating = false, error = null)
            return
        }
        _draft.value = d.copy(locating = true, error = null)
        viewModelScope.launch {
            val fix = freshHere() ?: LocationTracker.currentLocation(getApplication())?.also { here.value = it }
            val net = _network.filterNotNull().first()
            val cur = _draft.value ?: return@launch
            if (cur.pickedOrigin) return@launch
            if (fix == null) {
                _draft.value = cur.copy(locating = false, error = "현재 위치를 못 찾았어요. 지금 있는 역을 골라 주세요")
                return@launch
            }
            _draft.value = cur.copy(origin = Spot("현재 위치", fix.point), nearby = net.nearest(fix.point, 5))
            suggest()
        }
    }

    fun pickOrigin(st: Station) {
        _draft.update { it?.copy(origin = Spot(st.name, st.point, st.id), pickedOrigin = true, locating = false, error = null) }
        suggest()
    }

    fun addVia(spot: Spot) {
        clearSearch()
        _draft.update { d -> d?.copy(vias = d.vias + spot) }
        suggest()
    }

    fun removeVia(index: Int) {
        _draft.update { d -> d?.copy(vias = d.vias.filterIndexed { i, _ -> i != index }) }
        suggest()
    }

    fun select(index: Int) = _draft.update { it?.copy(selected = index) }

    private fun suggest() {
        val d = _draft.value ?: return
        val origin = d.origin ?: return
        suggestJob?.cancel()
        suggestJob = viewModelScope.launch {
            val net = _network.filterNotNull().first()
            val list = withContext(Dispatchers.Default) { JourneyPlanner(net).suggest(origin, d.dest, d.vias) }
            _draft.update {
                it?.copy(
                    options = list, selected = if (it.byBus) list.indexOfFirst { o -> o.kind == RouteKind.DIRECT }.coerceAtLeast(0) else 0, locating = false,
                    error = when {
                        list.isNotEmpty() -> null
                        distanceMeters(origin.point, d.dest.point) < TripPlan.SAME_PLACE_M -> "이미 ${d.dest.name} 근처예요"
                        else -> "${origin.name}에서 ${d.dest.name}까지 가는 길을 찾지 못했어요. 타는 역을 바꿔 보세요"
                    },
                )
            }
        }
    }

    fun clearDraft() { suggestJob?.cancel(); _draft.value = null; clearSearch() }

    // ---- 시작 ----
    /** 지금 고른 길로 출발한다. */
    suspend fun startDraft(): Boolean {
        val d = _draft.value ?: return false
        val o = d.option ?: return false
        start(o, d.dest, d.vias, savedId = null)
        return true
    }

    /**
     * 저장된 길로 바로 출발한다. 위치를 기다리지 않는다: 저장된 길 위(또는 근처)면 서비스가 첫 위치에서 진행을 맞춘다.
     * 저장된 출발지와 멀리 떨어져 있는 게 확실할 때만 지금 위치에서 다시 길을 찾는다.
     */
    suspend fun startSaved(r: SavedRoute): Boolean {
        val net = _network.filterNotNull().first()
        val dest = spot(r.dest, net) ?: return false
        val vias = r.vias.mapNotNull { spot(it, net) }
        val savedFrom = r.from?.let { spot(it, net) }
        val fix = freshHere()
        val planner = JourneyPlanner(net)
        fun pick(origin: Spot) = planner.suggest(origin, dest, vias).let { list -> list.firstOrNull { it.kind == r.kind } ?: list.firstOrNull() }
        val option = withContext(Dispatchers.Default) {
            val saved = savedFrom?.let { pick(it) }
            if (saved != null && (fix == null || distanceToPlan(saved.plan, fix.point) <= ON_ROUTE_M)) saved
            else fix?.let { pick(Spot("현재 위치", it.point)) } ?: saved
        } ?: run {
            // 출발지를 모르는 길(이전 버전의 버스 길 등)인데 위치도 없다 → 확인 화면에서 이어 간다
            open(Draft(dest = dest, vias = vias)); return false
        }
        start(option, dest, vias, savedId = r.id)
        return true
    }

    private fun distanceToPlan(plan: TripPlan, p: GeoPoint): Double =
        plan.stops.zipWithNext().minOf { (a, b) -> projectOntoSegment(p, a.point, b.point).second }

    private suspend fun start(o: JourneyOption, dest: Spot, vias: List<Spot>, savedId: String?) {
        val alerts: AlertSettings = (settings.value ?: g.prefs.settings.first()).alerts
        TripService.start(getApplication(), o.plan.copy(alerts = alerts))
        val first = o.plan.stops.first()
        val net = _network.value
        // 지하철로 시작하면 역으로, 아니면 좌표로 출발지를 기억한다
        val station = if (o.plan.segmentIsFree(0)) null else net?.stations?.values?.firstOrNull { it.name == first.name && it.point == first.point }
        val saved = SavedRoute(
            id = UUID.randomUUID().toString(), kind = o.kind, dest = dest.leg(), vias = vias.map { it.leg() },
            from = SavedLeg(stationId = station?.id, name = first.name, lat = first.lat, lon = first.lon),
        )
        val known = routes.value.orEmpty().firstOrNull { it.id == savedId || it.key == saved.key }
        Telemetry.log(AppEvent.TripStart(o.plan.mode, o.plan.legEnds.size, o.plan.stops.size - 1,
            when { known == null -> StartSource.NEW; known.pinned -> StartSource.FAVORITE; else -> StartSource.RECENT }))
        g.appScope.launch { g.prefs.recordUse(saved, System.currentTimeMillis()) }
        _draft.value = null
        clearSearch()
    }

    private fun Spot.leg() = SavedLeg(stationId = stationId, name = name, lat = point.lat, lon = point.lon)

    /** 앱 아이콘 바로가기·디버그용: 저장된 길을 ID로 찾는다. */
    suspend fun findRoute(id: String): SavedRoute? = routes.filterNotNull().first().firstOrNull { it.id == id }

    fun updateAlerts(a: AlertSettings) = viewModelScope.launch { g.prefs.updateAlerts(a) }
    fun setDiagnostics(on: Boolean) = viewModelScope.launch { g.prefs.setDiagnostics(on) }
    fun clearRecents() = viewModelScope.launch { g.prefs.clearRecents(); TripLog.clear(getApplication()) }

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
        private const val HOME_RECENT_MS = 10 * 60_000L
        private const val HOME_SETTLE_MS = 700L
        /** 저장된 길에서 이만큼 안에 있으면 그 길을 그대로 쓴다 */
        const val ON_ROUTE_M = 1_500.0
    }
}
