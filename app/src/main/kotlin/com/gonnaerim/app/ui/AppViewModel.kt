package com.gonnaerim.app.ui

import android.app.Application
import android.location.Geocoder
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.gonnaerim.app.GonnaerimApp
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

    private suspend fun searchPlaces(q: String) {
        if (!Geocoder.isPresent()) { _search.update { it.copy(placesError = "이 기기에서는 주소 검색을 쓸 수 없어요") }; return }
        _search.update { it.copy(placesLoading = true) }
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
        _draft.value = Draft.Subway(to = from, nearby = d.nearby)
        setOrigin(d.to)
    }

    // ---- 지점(버스 등) ----
    fun choosePlace(place: Place) {
        _draft.value = Draft.Point(place)
        viewModelScope.launch {
            val fix = LocationTracker.currentLocation(getApplication())
            val d = _draft.value as? Draft.Point ?: return@launch
            _draft.value = if (fix == null) d.copy(locating = false, error = "현재 위치를 알 수 없어요. 위치 권한과 GPS를 확인해 주세요")
            else d.copy(origin = fix.point, locating = false)
        }
    }

    fun clearDraft() { _draft.value = null }

    // ---- 시작/저장 ----
    fun buildPlan(alerts: AlertSettings): TripPlan? = when (val d = _draft.value) {
        is Draft.Subway -> d.route?.let { _network.value?.toTripPlan(it, alerts) }
        is Draft.Point -> d.origin?.let { TripPlan.toPoint(d.place.name, it, d.place.point, alerts) }
        null -> null
    }

    fun startTrip(alerts: AlertSettings): Boolean {
        val plan = buildPlan(alerts) ?: return false
        val saved = draftAsSaved() ?: return false
        TripService.start(getApplication(), plan)
        viewModelScope.launch { g.prefs.addRecent(saved.copy(lastUsedMs = System.currentTimeMillis())) }
        _draft.value = null
        clearSearch()
        return true
    }

    fun draftAsSaved(label: String? = null): SavedTrip? = when (val d = _draft.value) {
        is Draft.Subway -> d.from?.let {
            SavedTrip(UUID.randomUUID().toString(), label ?: "${it.name} → ${d.to.name}", TripMode.SUBWAY, fromStationId = it.id, toStationId = d.to.id)
        }
        is Draft.Point -> SavedTrip(UUID.randomUUID().toString(), label ?: d.place.name, TripMode.POINT,
            destName = d.place.name, destLat = d.place.point.lat, destLon = d.place.point.lon)
        null -> null
    }

    fun isFavorite(saved: SavedTrip?): Boolean = saved != null && favorites.value.any { it.routeKey == saved.routeKey }

    fun toggleFavorite() { draftAsSaved()?.let { s -> viewModelScope.launch { g.prefs.toggleFavorite(s) } } }
    fun removeFavorite(id: String) = viewModelScope.launch { g.prefs.removeFavorite(id) }

    /** 즐겨찾기·최근 목적지를 초안으로 불러온다. */
    fun openSaved(s: SavedTrip) {
        val net = _network.value
        when (s.mode) {
            TripMode.SUBWAY -> {
                val to = net?.stations?.get(s.toStationId) ?: return
                val from = net.stations[s.fromStationId]
                _draft.value = Draft.Subway(to = to)
                if (from != null) setOrigin(from) else locateOrigin()
            }
            TripMode.POINT -> choosePlace(Place(s.destName ?: "목적지", "", GeoPoint(s.destLat ?: return, s.destLon ?: return)))
        }
    }

    fun updateAlerts(a: AlertSettings) = viewModelScope.launch { g.prefs.updateAlerts(a) }
    fun finishOnboarding() = viewModelScope.launch { g.prefs.setOnboardingDone() }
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
