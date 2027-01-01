package com.gonnaerim.app.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.AlarmPlace
import com.gonnaerim.app.domain.AlarmStop
import com.gonnaerim.app.domain.BusStop
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.location.LOCATION_PERMISSIONS
import com.gonnaerim.app.location.hasLocationPermission
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.LineMark
import com.gonnaerim.app.ui.MapTarget
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.STOP_ZOOM
import com.gonnaerim.app.ui.StopMap
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.mapSupported
import com.gonnaerim.app.ui.theme.colors
import kotlinx.coroutines.delay

enum class PickKind { STATION, STOP, SPOT, HERE }

/** 고른 곳. 역이든 정류장이든 아무 곳이든 같은 모양으로 다룬다. */
data class Pick(val kind: PickKind, val name: String, val detail: String, val point: GeoPoint, val stationId: String? = null) {
    fun stop() = AlarmStop(AlarmPlace(name, point.lat, point.lon, stationId), byBus = kind == PickKind.STOP)

    companion object {
        fun of(s: Station) = Pick(PickKind.STATION, s.name, "", s.point, s.id)
        fun of(s: BusStop) = Pick(PickKind.STOP, s.name, listOf(s.region, if (s.number.isEmpty()) "" else "정류장 번호 ${s.number}").filter { it.isNotEmpty() }.joinToString(" · "), s.point)
        fun of(p: Place) = Pick(PickKind.SPOT, p.name, p.address, p.point)
        fun of(s: AlarmStop) = Pick(if (s.place.stationId != null) PickKind.STATION else if (s.byBus) PickKind.STOP else PickKind.SPOT, s.place.name, "", s.place.point, s.place.stationId)
        val Saver = listSaver<Pick?, Any>(
            save = { p -> if (p == null) emptyList() else listOf(p.kind.name, p.name, p.detail, p.point.lat, p.point.lon, p.stationId.orEmpty()) },
            restore = { l -> if (l.isEmpty()) null else Pick(PickKind.valueOf(l[0] as String), l[1] as String, l[2] as String, GeoPoint(l[3] as Double, l[4] as Double), (l[5] as String).ifEmpty { null }) },
        )
    }
}

/**
 * 출발지·갈아타는 곳·도착지를 고르는 한 화면(D-053). 역, 정류장, 장소가 한 지도에 있고, 지도를 누르든 이름으로 찾든
 * 아래 칸에 같은 모양으로 나온 뒤 버튼으로 정한다. 지도를 못 쓰는 기기에서는 지도 자리만 비고 나머지는 같다.
 * @param fromHere 출발지: 지금 있는 곳을 먼저 골라 둔다
 * @param current 바꾸기 전에 정해 둔 곳
 * @param onAlso 있으면 "여기에도 울림"을 함께 보여준다
 */
@Composable
fun PickScreen(vm: AppViewModel, title: String, action: String, current: AlarmStop?, fromHere: Boolean, onBack: () -> Unit, onPick: (Pick) -> Unit, onAlso: ((Pick) -> Unit)? = null) {
    val search by vm.search.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val here by vm.herePoint.collectAsStateWithLifecycle()
    val keyboard = LocalFocusManager.current
    val context = LocalContext.current
    val canMap = remember { mapSupported(context) }
    var picked by rememberSaveable(stateSaver = Pick.Saver) { mutableStateOf(current?.let(Pick::of)) }
    /** 이름으로 찾았는데 길 양쪽에 정류장이 있어, 지도에서 직접 골라야 할 때 그 이름 */
    var movedTo by rememberSaveable { mutableStateOf<String?>(null) }
    var target by remember { mutableStateOf<MapTarget?>(null) }
    var closeUp by remember { mutableStateOf(true) }
    var touched by rememberSaveable { mutableStateOf(current != null) }
    var failed by remember { mutableStateOf(false) }
    /** 내 위치를 찾으면 그리로 간다 */
    var wantHere by remember { mutableStateOf(false) }
    var hereFailed by remember { mutableStateOf(false) }
    // 내릴 곳은 대개 멀리 있으므로 넓게 시작한다
    val startZoom = if (fromHere || current != null) STOP_ZOOM else WIDE_ZOOM
    val start = remember { (picked?.point ?: here)?.let { MapTarget(it, startZoom) } ?: MapTarget(SEOUL, 11.0) }

    /** 이름 없는 곳을 가까운 역이나 정류장 이름으로 부른다 */
    fun near(p: GeoPoint): String? =
        vm.network.value?.nearest(p, 1)?.firstOrNull()?.takeIf { it.second <= NEAR_STATION_M }?.let { "${it.first.label()} 근처" }
            ?: vm.stops.value?.nearest(p, NEAR_STOP_M)?.let { "${it.name} 근처" }
    fun choose(p: Pick, move: Boolean) {
        keyboard.clearFocus(); vm.clearSearch()
        touched = true; wantHere = false; movedTo = null; picked = p
        if (move) target = MapTarget(p.point)
    }
    fun goHere(p: GeoPoint) {
        target = MapTarget(p, if (wantHere) STOP_ZOOM else startZoom)
        wantHere = false
        if (fromHere) { movedTo = null; picked = Pick(PickKind.HERE, near(p) ?: "지도에서 고른 곳", "", p) }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (context.hasLocationPermission()) { wantHere = true; vm.locateMe() }
    }
    fun toHere() {
        touched = true; hereFailed = false
        if (!context.hasLocationPermission()) askLocation.launch(LOCATION_PERMISSIONS)
        else { vm.locateMe(); wantHere = true }
    }

    LaunchedEffect(Unit) { vm.loadStops(); if (context.hasLocationPermission()) vm.locateMe() }
    // 늦게 찾은 내 위치로는, 기다리고 있거나 아직 손대지 않았을 때만 옮긴다. 이름을 붙일 수 있게 역 자료도 기다린다
    LaunchedEffect(here != null, wantHere, network != null) { if (network != null && (wantHere || !touched)) here?.let(::goHere) }
    LaunchedEffect(wantHere) { if (wantHere) { delay(HERE_PATIENCE_MS); wantHere = false; hereFailed = true } }
    fun leave() { vm.setMapCenter(null); onBack() }
    BackHandler { if (search.query.isNotEmpty()) vm.clearSearch() else leave() }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colors.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) { AppIcon(R.drawable.ic_back, "뒤로") }
            Box(Modifier.weight(1f)) { SearchField(search.query, title, remember { FocusRequester() }, vm::setQuery, onClear = vm::clearSearch) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            if (canMap) {
                StopMap(
                    network, stops, start, target, here, picked?.point, picked?.kind,
                    onStation = { choose(Pick.of(it), move = false) },
                    onStop = { choose(Pick.of(it), move = false) },
                    onSpot = { p, name -> choose(Pick(PickKind.SPOT, name ?: near(p) ?: "지도에서 고른 곳", "", p), move = false) },
                    onMoved = { center, near, byUser -> vm.setMapCenter(center); closeUp = near; if (byUser) touched = true },
                    onLoaded = { failed = !it },
                    modifier = Modifier.fillMaxSize().semantics { contentDescription = "역과 정류장 지도. 이름으로 찾으려면 위 검색창을 쓰세요" },
                )
                Text("© OpenFreeMap © OpenMapTiles © OpenStreetMap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colors.muted,
                    modifier = Modifier.align(Alignment.BottomStart).background(MaterialTheme.colors.background.copy(alpha = 0.8f))
                        .clickable(onClickLabel = "지도 출처 보기") { openSafely(context, Intent(Intent.ACTION_VIEW, "https://www.openstreetmap.org/copyright".toUri())) }
                        .padding(horizontal = 8.dp, vertical = 4.dp))
                Box(
                    Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp).clip(CircleShape).background(MaterialTheme.colors.background).clickable(role = Role.Button, onClick = ::toHere),
                    contentAlignment = Alignment.Center,
                ) { AppIcon(R.drawable.ic_my_location, "내 위치로") }
            }
            if (failed || !canMap) Tip(if (canMap) "지도를 못 불러왔어요. 인터넷이 연결되면 나와요.\n위에서 이름으로 찾을 수 있어요." else "이 휴대폰에서는 지도를 쓸 수 없어요.\n위에서 이름으로 찾아 주세요.",
                Modifier.align(Alignment.TopCenter).background(MaterialTheme.colors.background).padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.colors.estimated)
            if (search.query.isNotBlank()) LazyColumn(
                Modifier.fillMaxSize().background(MaterialTheme.colors.background), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            ) {
                searchResults(search, network, here,
                    onStop = { g ->
                        val first = g.stops.first()
                        if (g.stops.size == 1 || !canMap) choose(Pick.of(first), move = true)
                        // 이름이 같은 길 건너 정류장이 저절로 골라지지 않게, 지도에서 직접 고르게 한다(D-041)
                        else { keyboard.clearFocus(); vm.clearSearch(); touched = true; picked = null; movedTo = first.name; target = fit(g.stops.map { it.point }) }
                    },
                    onStation = { choose(Pick.of(it), move = true) }, onPlace = { choose(Pick.of(it), move = true) })
            }
        }
        if (search.query.isBlank()) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
            val p = picked
            if (p != null) PickedHeader(p, lines = p.stationId?.let { id -> network?.stations?.get(id)?.lineIds?.mapNotNull { network?.lines?.get(it) } }.orEmpty().map { it.name to it.color },
                distance = here?.takeIf { p.kind != PickKind.HERE }?.let { "여기서 ${TripFormat.distance(distanceMeters(it, p.point))}" })
            else {
                Text(when {
                    wantHere -> "지금 위치를 찾고 있어요"
                    movedTo != null -> "$movedTo, 어느 쪽인가요?"
                    hereFailed -> "지금 위치를 못 찾았어요"
                    !closeUp -> "지도를 확대하면 정류장도 보여요"
                    else -> "지도에서 누르거나 이름으로 찾으세요"
                }, style = MaterialTheme.typography.titleLarge, modifier = Modifier.semantics { heading() })
                Spacer(Modifier.height(4.dp))
                Tip(if (movedTo != null) "같은 이름의 정류장이 여러 곳이에요. 맞는 쪽을 눌러 주세요" else "역, 정류장, 가게나 건물 모두 고를 수 있어요. 보는 지역의 지도만 지도 서버에서 받아 와요")
            }
            if (fromHere && p?.kind != PickKind.HERE) TextButton(onClick = ::toHere, modifier = Modifier.padding(top = 8.dp).heightIn(min = 48.dp), contentPadding = PaddingValues(end = 12.dp)) {
                AppIcon(R.drawable.ic_my_location, null, tint = MaterialTheme.colors.actionText, size = 20.dp)
                Spacer(Modifier.width(6.dp))
                Text("지금 있는 곳으로")
            }
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, enabled = p != null, onClick = { if (p != null) { vm.setMapCenter(null); onPick(p) } })
            if (onAlso != null) TextButton(enabled = p != null, onClick = { if (p != null) { vm.setMapCenter(null); onAlso(p) } },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text(ALSO_HERE) }
        }
    }
}

/** 고른 곳: 무엇인지(그림) → 이름 → 노선이나 설명. 역, 정류장, 장소가 모두 같은 자리에 같은 크기로 나온다. */
@Composable
private fun PickedHeader(p: Pick, lines: List<Pair<String, String>>, distance: String?) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        AppIcon(when (p.kind) { PickKind.STATION -> R.drawable.ic_subway; PickKind.STOP -> R.drawable.ic_bus; PickKind.HERE -> R.drawable.ic_my_location; PickKind.SPOT -> R.drawable.ic_map }, null, tint = MaterialTheme.colors.muted)
        Spacer(Modifier.width(10.dp))
        Text(if (p.kind == PickKind.HERE) "지금 있는 곳" else p.name, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false).semantics { heading() })
        if (lines.isNotEmpty()) Row(Modifier.padding(start = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) { lines.take(4).forEach { (name, color) -> LineMark(name, lineColor(color)) } }
    }
    Spacer(Modifier.height(4.dp))
    val kind = when (p.kind) { PickKind.STATION -> "지하철역"; PickKind.STOP -> "버스정류장"; PickKind.HERE -> p.name; PickKind.SPOT -> null }
    Tip(listOfNotNull(kind, p.detail.ifBlank { null }, distance).joinToString(" · "))
}

/** 같은 이름의 정류장이 모두 보이게 */
private fun fit(points: List<GeoPoint>): MapTarget {
    val center = GeoPoint(points.map { it.lat }.average(), points.map { it.lon }.average())
    return MapTarget(center, if (points.maxOf { distanceMeters(center, it) } > 120) STOP_ZOOM - 0.5 else STOP_ZOOM)
}

private fun Station.label() = if (name.endsWith("역")) name else "${name}역"

internal const val ALSO_HERE = "여기에도 울림"
private val SEOUL = GeoPoint(37.5665, 126.9780)
/** 여러 역이 보이면서 정류장도 점으로 보이는 정도 */
private const val WIDE_ZOOM = 14.2
private const val HERE_PATIENCE_MS = 9_000L
/** 고른 곳의 이름을 붙일 만큼 가까운 역과 정류장 */
private const val NEAR_STATION_M = 400.0
private const val NEAR_STOP_M = 200.0
