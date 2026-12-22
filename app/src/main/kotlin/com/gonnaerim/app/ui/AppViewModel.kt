package com.gonnaerim.app.ui

import android.app.Application
import android.location.Geocoder
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gonnaerim.app.GonnaerimApp
import com.gonnaerim.app.data.SavedLeg
import com.gonnaerim.app.data.SavedTrip
import com.gonnaerim.app.data.UserSettings
import com.gonnaerim.app.domain.AlertSettings
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.SubwayRoute
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.domain.TripPlan
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.domain.metrics.AppEvent
import com.gonnaerim.app.domain.metrics.StartSource
import com.gonnaerim.app.metrics.Telemetry
import com.gonnaerim.app.location.LocationTracker
import com.gonnaerim.app.service.TripService
import com.gonnaerim.app.service.TripStatusHolder
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

data class Place(val name: String, val address: String, val point: GeoPoint)

data class SearchState(
    val query: String = "",
    val stations: List<Station> = emptyList(),
    val places: List<Place> = emptyList(),
    val placesLoading: Boolean = false,
    val placesError: String? = null,
)

sealed interface Draft {
    data class Subway(
        val to: Station,
        val from: Station? = null,
        val route: SubwayRoute? = null,
        val locating: Boolean = false,
        val nearby: List<Pair<Station, Double>> = emptyList(),
        val error: String? = null,
    ) : Draft

    data class Point(
        val place: Place,
        val origin: GeoPoint? = null,
        val locating: Boolean = true,
        val error: String? = null,
    ) : Draft {
        val straightMeters: Double? get() = origin?.let { distanceMeters(it, place.point) }
    }
}

/** 갈아타고 이어 가는 구간. 지하철이면 역 경로, 아니면 좌표 목적지(버스·도보 등). */
sealed interface ChainLeg {
    val endName: String
    val endPoint: GeoPoint

    data class Rail(val from: Station, val to: Station, val route: SubwayRoute) : ChainLeg {
        override val endName get() = to.name
        override val endPoint get() = to.point
    }

    data class Free(val place: Place, val straightMeters: Double) : ChainLeg {
        override val endName get() = place.name
        override val endPoint get() = place.point
    }
}

class AppViewModel(app: Application) : AndroidViewModel(app) {
    private val g = app as GonnaerimApp

    private val _network = MutableStateFlow<SubwayNetwork?>(null)
    val network: StateFlow<SubwayNetwork?> = _network.asStateFlow()

    val settings: StateFlow<UserSettings?> = g.prefs.settings.stateIn(viewModelScope, SharingStarted.Eagerly, null)
    val favorites = g.prefs.favorites.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val recents = g.prefs.recents.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())
    val trip = TripStatusHolder.status

    private val _search = MutableStateFlow(SearchState())
    val search: StateFlow<SearchState> = _search.asStateFlow()

    private val _draft = MutableStateFlow<Draft?>(null)
    val draft: StateFlow<Draft?> = _draft.asStateFlow()

    private var placeJob: Job? = null

    private val _chain = MutableStateFlow<List<ChainLeg>>(emptyList())
    val chain: StateFlow<List<ChainLeg>> = _chain.asStateFlow()

    /** "이어서 가기" 검색(홈 검색과 따로 둔다) */
    private val _legSearch = MutableStateFlow(SearchState())
    val legSearch: StateFlow<SearchState> = _legSearch.asStateFlow()
    private var legPlaceJob: Job? = null

    init {
        viewModelScope.launch { _network.value = runCatching { g.network.await() }.getOrNull() }
    }

    // ---- 검색 ----
    fun setQuery(q: String) {
        val net = _network.value
        _search.update { it.copy(query = q, stations = net?.search(q, 20).orEmpty(), places = emptyList(), placesError = null) }
        placeJob?.cancel()
        if (q.trim().length >= 2) placeJob = viewModelScope.launch { delay(450); searchPlaces(q.trim()) }
    }

    private suspend fun searchPlaces(q: String, target: MutableStateFlow<SearchState> = _search) {
        if (!Geocoder.isPresent()) { target.update { it.copy(placesError = "이 기기에서는 주소 검색을 쓸 수 없어요") }; return }
        target.update { it.copy(placesLoading = true) }
        val results = runCatching { geocode(q) }
        target.update {
            if (it.query.trim() != q) it
            else it.copy(
                placesLoading = false,
                places = results.getOrDefault(emptyList()),
                placesError = if (results.isFailure) "주소 검색에 실패했어요. 인터넷 연결을 확인해 주세요" else null,
            )
        }
    }

    fun setLegQuery(q: String) {
        val net = _network.value
        _legSearch.update { it.copy(query = q, stations = net?.search(q, 20).orEmpty(), places = emptyList(), placesError = null) }
        legPlaceJob?.cancel()
        if (q.trim().length >= 2) legPlaceJob = viewModelScope.launch { delay(450); searchPlaces(q.trim(), _legSearch) }
    }

    fun clearLegSearch() { legPlaceJob?.cancel(); _legSearch.value = SearchState() }

    private suspend fun geocode(q: String): List<Place> = withContext(Dispatchers.IO) {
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
    }

    fun clearSearch() { placeJob?.cancel(); _search.value = SearchState() }

    // ---- 지하철 경로 ----
    fun chooseStationDestination(to: Station) {
        _chain.value = emptyList()
        _draft.value = Draft.Subway(to = to, locating = true)
        locateOrigin()
    }

    private fun locateOrigin() = viewModelScope.launch {
        val net = _network.value ?: return@launch
        val fix = LocationTracker.currentLocation(getApplication())
        val d = _draft.value as? Draft.Subway ?: return@launch
        if (fix == null) {
            _draft.value = d.copy(locating = false, error = if (d.from == null) "현재 위치를 알 수 없어요. 탑승역을 골라 주세요" else null)
            return@launch
        }
        val near = net.nearest(fix.point, 4).filter { it.first.id != d.to.id }
        val pick = d.from ?: near.firstOrNull()?.takeIf { it.second < NEAREST_STATION_MAX_M }?.first
        _draft.value = d.copy(locating = false, nearby = near, error = if (pick == null) "가까운 역이 없어요. 탑승역을 골라 주세요" else null)
        pick?.let { setOrigin(it) }
    }

    fun setOrigin(from: Station) {
        val d = _draft.value as? Draft.Subway ?: return
        val net = _network.value ?: return
        val route = net.route(from.id, d.to.id)
        _draft.value = d.copy(from = from, route = route, error = if (route == null) "두 역을 잇는 경로를 찾지 못했어요" else null)
    }

    fun swapStations() {
        val d = _draft.value as? Draft.Subway ?: return
        val from = d.from ?: return
        _chain.value = emptyList()
        _draft.value = Draft.Subway(to = from, nearby = d.nearby)
        setOrigin(d.to)
    }

    // ---- 지점(버스 등) ----
    fun choosePlace(place: Place) {
        _chain.value = emptyList()
        _draft.value = Draft.Point(place)
        viewModelScope.launch {
            val fix = LocationTracker.currentLocation(getApplication())
            val d = _draft.value as? Draft.Point ?: return@launch
            _draft.value = if (fix == null) d.copy(locating = false, error = "현재 위치를 알 수 없어요. 위치 권한과 GPS를 확인해 주세요")
            else d.copy(origin = fix.point, locating = false)
        }
    }

    fun clearDraft() { _draft.value = null; _chain.value = emptyList(); clearLegSearch() }

    // ---- 이어서 가기(지하철 ↔ 버스·도보) ----
    private data class LegEnd(val name: String, val point: GeoPoint, val station: Station?)

    private fun chainEnd(): LegEnd? = when (val last = _chain.value.lastOrNull()) {
        is ChainLeg.Rail -> LegEnd(last.to.name, last.to.point, last.to)
        is ChainLeg.Free -> LegEnd(last.place.name, last.place.point, null)
        null -> when (val d = _draft.value) {
            is Draft.Subway -> LegEnd(d.to.name, d.to.point, d.to)
            is Draft.Point -> LegEnd(d.place.name, d.place.point, null)
            null -> null
        }
    }

    /** 지하철로 이어 가기. 앞 구간이 장소면 그곳에서 가장 가까운 역에서 탄다. @return 실패 이유(성공이면 null) */
    fun addLegStation(to: Station): String? {
        val net = _network.value ?: return "노선 정보를 불러오는 중이에요"
        val end = chainEnd() ?: return null
        val board = end.station ?: net.nearest(end.point, 1).firstOrNull()?.takeIf { it.second <= NEAREST_STATION_MAX_M }?.first
            ?: return "${end.name} 근처에 탈 역이 없어요"
        if (board.id == to.id) return "${to.name}에서 바로 이어져요. 다른 곳을 골라 주세요"
        val route = net.route(board.id, to.id) ?: return "${board.name}에서 ${to.name}까지 경로를 찾지 못했어요"
        _chain.update { it + ChainLeg.Rail(board, to, route) }
        return null
    }

    /** 버스·도보 등 좌표로 이어 가기. */
    fun addLegPlace(place: Place): String? {
        val end = chainEnd() ?: return null
        val d = distanceMeters(end.point, place.point)
        if (d < TripPlan.SAME_PLACE_M) return "${end.name} 바로 앞이에요. 다른 곳을 골라 주세요"
        _chain.update { it + ChainLeg.Free(place, d) }
        return null
    }

    fun removeLastLeg() = _chain.update { it.dropLast(1) }

    // ---- 시작/저장 ----
    fun buildPlan(alerts: AlertSettings): TripPlan? {
        val net = _network.value
        val base = when (val d = _draft.value) {
            is Draft.Subway -> d.route?.let { net?.toTripPlan(it, alerts) }
            is Draft.Point -> d.origin?.let { TripPlan.toPoint(d.place.name, it, d.place.point, alerts) }
            null -> null
        } ?: return null
        val chain = _chain.value
        if (chain.isEmpty()) return base
        val parts = mutableListOf(base)
        var prev = base.destination.point
        for (leg in chain) {
            parts += when (leg) {
                is ChainLeg.Rail -> net?.toTripPlan(leg.route, alerts) ?: return null
                is ChainLeg.Free -> TripPlan.toPoint(leg.place.name, prev, leg.place.point, alerts)
            }
            prev = leg.endPoint
        }
        return TripPlan.join(parts, alerts)
    }

    fun startTrip(alerts: AlertSettings): Boolean {
        val plan = buildPlan(alerts) ?: return false
        val saved = draftAsSaved() ?: return false
        val from = when {
            favorites.value.any { it.routeKey == saved.routeKey } -> StartSource.FAVORITE
            recents.value.any { it.routeKey == saved.routeKey } -> StartSource.RECENT
            else -> StartSource.NEW
        }
        TripService.start(getApplication(), plan)
        Telemetry.log(AppEvent.TripStart(plan.mode, plan.legEnds.size, plan.stops.size - 1, from))
        viewModelScope.launch { g.prefs.addRecent(saved.copy(lastUsedMs = System.currentTimeMillis())) }
        _draft.value = null
        _chain.value = emptyList()
        clearSearch(); clearLegSearch()
        return true
    }

    fun draftAsSaved(label: String? = null): SavedTrip? {
        val chain = _chain.value
        val tail = chain.joinToString("") { " → ${it.endName}" }
        val next = chain.map { leg ->
            when (leg) {
                is ChainLeg.Rail -> SavedLeg(stationId = leg.to.id)
                is ChainLeg.Free -> SavedLeg(name = leg.place.name, lat = leg.place.point.lat, lon = leg.place.point.lon)
            }
        }
        return when (val d = _draft.value) {
            is Draft.Subway -> d.from?.let {
                SavedTrip(UUID.randomUUID().toString(), label ?: "${it.name} → ${d.to.name}$tail", TripMode.SUBWAY,
                    fromStationId = it.id, toStationId = d.to.id, next = next)
            }
            is Draft.Point -> SavedTrip(UUID.randomUUID().toString(), label ?: "${d.place.name}$tail", TripMode.POINT,
                destName = d.place.name, destLat = d.place.point.lat, destLon = d.place.point.lon, next = next)
            null -> null
        }
    }

    fun isFavorite(saved: SavedTrip?): Boolean = saved != null && favorites.value.any { it.routeKey == saved.routeKey }

    fun toggleFavorite() {
        draftAsSaved()?.let { s ->
            if (!isFavorite(s)) Telemetry.log(AppEvent.FavoriteSaved)
            viewModelScope.launch { g.prefs.toggleFavorite(s) }
        }
    }
    fun removeFavorite(id: String) = viewModelScope.launch { g.prefs.removeFavorite(id) }

    /** 즐겨찾기·최근 목적지를 초안으로 불러온다. */
    fun openSaved(s: SavedTrip) {
        val net = _network.value
        when (s.mode) {
            TripMode.SUBWAY -> {
                val to = net?.stations?.get(s.toStationId) ?: return
                val from = net.stations[s.fromStationId]
                _chain.value = emptyList()
                _draft.value = Draft.Subway(to = to)
                if (from != null) setOrigin(from) else locateOrigin()
            }
            TripMode.POINT, TripMode.MIXED -> choosePlace(Place(s.destName ?: "목적지", "", GeoPoint(s.destLat ?: return, s.destLon ?: return)))
        }
        for (leg in s.next) {
            val st = leg.stationId?.let { net?.stations?.get(it) }
            when {
                st != null -> addLegStation(st)
                leg.lat != null && leg.lon != null -> addLegPlace(Place(leg.name ?: "목적지", "", GeoPoint(leg.lat, leg.lon)))
            }
        }
    }

    fun updateAlerts(a: AlertSettings) = viewModelScope.launch { g.prefs.updateAlerts(a) }
    fun finishOnboarding() = viewModelScope.launch { g.prefs.setOnboardingDone(); Telemetry.log(AppEvent.OnboardingComplete) }
    fun clearRecents() = viewModelScope.launch { g.prefs.clearRecents() }

    fun stopTrip() = TripService.send(getApplication(), TripService.ACTION_STOP)
    fun anchorAt(index: Int) = TripService.send(getApplication(), TripService.ACTION_ANCHOR, index)

    /** 경로 확인 화면에서 막 고른 알림 설정(DataStore 반영 전에도 출발에 쓰이도록). */
    var draftAlerts: AlertSettings? = null

    suspend fun currentAlerts(): AlertSettings = draftAlerts ?: (settings.value ?: g.prefs.settings.first()).alerts

    companion object {
        const val NEAREST_STATION_MAX_M = 1_500.0
    }
}
