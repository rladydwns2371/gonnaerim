package com.gonnaerim.app.ui.screens

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.foundation.layout.heightIn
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
import com.gonnaerim.app.domain.BusStop
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.StopGroup
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.MapTarget
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.PrimaryButton
import com.gonnaerim.app.ui.STOP_ZOOM
import com.gonnaerim.app.ui.StopMap
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.theme.extra

/** 지도에서 고른 곳. */
data class MapPick(val name: String, val detail: String, val point: GeoPoint, val isStop: Boolean) {
    fun place() = Place(name, detail, point, isStop = isStop)

    companion object {
        fun of(s: BusStop) = MapPick(s.name, stopDetail(s), s.point, isStop = true)
        fun of(g: StopGroup) = of(g.stops.first())
        val Saver = listSaver<MapPick?, Any>(
            save = { p -> if (p == null) emptyList() else listOf(p.name, p.detail, p.point.lat, p.point.lon, p.isStop) },
            restore = { l -> if (l.isEmpty()) null else MapPick(l[0] as String, l[1] as String, GeoPoint(l[2] as Double, l[3] as Double), l[4] as Boolean) },
        )
    }
}

private fun stopDetail(s: BusStop) = listOf(s.region, if (s.number.isEmpty()) "" else "정류장 번호 ${s.number}").filter { it.isNotEmpty() }.joinToString(" · ")

/**
 * 지도를 눌러 정류장이나 아무 곳을 고른다. 이름으로 찾으면 그곳으로 지도만 옮겨 가고, 고르는 것은 언제나 지도를 눌러서 한다
 * (같은 이름의 길 건너 정류장이 저절로 골라지지 않게).
 * @param found 검색 화면에서 찾아온 곳
 * @param onAlso 있으면 "여기에도 울림"을 함께 보여준다
 */
@Composable
fun MapPickScreen(vm: AppViewModel, action: String, found: MapPick?, onBack: () -> Unit, onPick: (Place) -> Unit, onAlso: ((Place) -> Unit)? = null) {
    val search by vm.search.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val stops by vm.stops.collectAsStateWithLifecycle()
    val here by vm.herePoint.collectAsStateWithLifecycle()
    val keyboard = LocalFocusManager.current
    val context = LocalContext.current
    var picked by rememberSaveable(stateSaver = MapPick.Saver) { mutableStateOf<MapPick?>(null) }
    /** 방금 찾아서 옮겨 온 곳의 이름 */
    var movedTo by rememberSaveable { mutableStateOf(found?.name) }
    var target by remember { mutableStateOf<MapTarget?>(null) }
    var stopsShown by remember { mutableStateOf(true) }
    var touched by rememberSaveable { mutableStateOf(found != null) }
    var failed by remember { mutableStateOf(false) }
    val start = remember { (found?.point ?: here)?.let { MapTarget(it) } ?: MapTarget(SEOUL, 11.0) }

    LaunchedEffect(Unit) { vm.locateMe() }
    // 지도를 연 뒤 늦게 찾은 내 위치로는, 아직 손대지 않았을 때만 옮긴다
    LaunchedEffect(here != null) { if (!touched) here?.let { target = MapTarget(it) } }
    fun leave() { vm.setMapCenter(null); onBack() }
    BackHandler { if (search.query.isNotEmpty()) vm.clearSearch() else leave() }

    fun go(p: GeoPoint, name: String) {
        keyboard.clearFocus()
        vm.clearSearch()
        touched = true
        picked = null
        movedTo = name
        target = MapTarget(p, STOP_ZOOM)
    }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = ::leave) { AppIcon(R.drawable.ic_back, "뒤로") }
            Box(Modifier.weight(1f)) { SearchField(search.query, "정류장·역·장소 찾기", remember { FocusRequester() }, vm::setQuery, onClear = vm::clearSearch) }
        }
        Box(Modifier.weight(1f).fillMaxWidth()) {
            StopMap(
                stops, start, target, here, picked?.point, picked?.isStop == true,
                onStop = { touched = true; picked = MapPick.of(it) },
                onSpot = { p ->
                    touched = true
                    val near = vm.stops.value?.nearest(p, NEAR_STOP_M)
                    picked = MapPick(near?.let { "${it.name} 근처" } ?: "지도에서 고른 곳", "지도에서 고른 위치", p, isStop = false)
                },
                onMoved = { center, shown, byUser -> vm.setMapCenter(center); stopsShown = shown; if (byUser) touched = true },
                onLoaded = { failed = !it },
                modifier = Modifier.fillMaxSize().semantics { contentDescription = "정류장 지도. 이름으로 찾으려면 위 검색창을 쓰세요" },
            )
            Text("© OpenFreeMap © OpenMapTiles © OpenStreetMap", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.align(Alignment.BottomStart).background(MaterialTheme.colorScheme.background.copy(alpha = 0.8f))
                    .clickable(onClickLabel = "지도 출처 보기") { openSafely(context, Intent(Intent.ACTION_VIEW, "https://www.openstreetmap.org/copyright".toUri())) }
                    .padding(horizontal = 8.dp, vertical = 4.dp))
            if (here != null) Box(
                Modifier.align(Alignment.BottomEnd).padding(16.dp).size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surface)
                    .clickable(role = Role.Button) { touched = true; vm.locateMe(); here?.let { target = MapTarget(it) } },
                contentAlignment = Alignment.Center,
            ) { AppIcon(R.drawable.ic_my_location, "내 위치로") }
            if (failed) Tip("지도를 못 불러왔어요. 인터넷이 연결되면 나와요.\n정류장은 위에서 이름으로 찾을 수 있어요.",
                Modifier.align(Alignment.TopCenter).background(MaterialTheme.colorScheme.background).padding(horizontal = 20.dp, vertical = 8.dp), color = MaterialTheme.extra.estimate)
            if (search.query.isNotBlank()) LazyColumn(
                Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
            ) {
                searchResults(search, network, here, places = true, onStop = { go(it.stops.first().point, it.stops.first().name) },
                    onStation = { go(it.point, "${it.name}역".replace("역역", "역")) }, onPlace = { go(it.point, it.name) })
            }
        }
        if (search.query.isBlank()) Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 20.dp)) {
            val p = picked
            Text(p?.name ?: if (!stopsShown) "지도를 확대하면 정류장이 보여요" else movedTo?.let { "$it 근처예요" } ?: "원하는 곳을 누르세요", style = MaterialTheme.typography.titleLarge,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(4.dp))
            Tip(when {
                p == null -> if (movedTo != null) "지도에서 원하는 곳을 눌러 주세요" else "정류장이 아닌 곳도 누를 수 있어요"
                else -> listOfNotNull(p.detail.ifBlank { null }, here?.let { "여기서 ${TripFormat.distance(distanceMeters(it, p.point))}" }).joinToString(" · ")
            })
            Spacer(Modifier.height(16.dp))
            PrimaryButton(action, enabled = p != null, onClick = {
                if (p != null) { vm.setMapCenter(null); onPick(p.place()) }
            })
            if (onAlso != null) TextButton(enabled = p != null, onClick = { if (p != null) { vm.setMapCenter(null); onAlso(p.place()) } },
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp).heightIn(min = 48.dp)) { Text(ALSO_HERE) }
        }
    }
}

internal const val ALSO_HERE = "여기에도 울림"
private val SEOUL = GeoPoint(37.5665, 126.9780)
/** 눌러서 고른 곳의 이름을 붙일 만큼 가까운 정류장 */
private const val NEAR_STOP_M = 200.0
