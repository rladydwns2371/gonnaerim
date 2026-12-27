package com.gonnaerim.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.StopGroup
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.LineMark
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.SearchState
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.mapSupported
import com.gonnaerim.app.ui.theme.extra

/**
 * 목적지·갈아탈 곳·타는 역을 고르는 한 가지 검색 화면. 열자마자 입력할 수 있다.
 * [onPlace]가 없으면 역만 찾는다.
 */
@Composable
fun SearchScreen(
    vm: AppViewModel, title: String, onBack: () -> Unit, onStation: (Station) -> Unit, onPlace: ((Place) -> Unit)?,
    nearby: List<Pair<Station, Double>> = emptyList(), mapAction: String = "여기서 울림", onAlso: ((Place) -> Unit)? = null,
) {
    val search by vm.search.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val keyboard = LocalFocusManager.current
    val focus = remember { FocusRequester() }
    val here by vm.herePoint.collectAsStateWithLifecycle()
    var map by rememberSaveable { mutableStateOf(false) }
    var initial by remember { mutableStateOf<MapPick?>(null) }
    if (onPlace != null) LaunchedEffect(Unit) { vm.loadStops() }
    val context = LocalContext.current
    val canMap = remember { mapSupported(context) }
    if (map && canMap && onPlace != null) {
        MapPickScreen(vm, mapAction, initial, onBack = { map = false; initial = null; vm.clearSearch() }, onPick = onPlace, onAlso = onAlso)
        return
    }
    LaunchedEffect(Unit) { runCatching { focus.requestFocus() } }
    BackHandler(onBack = onBack)

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).statusBarsPadding().imePadding()) {
        Row(Modifier.fillMaxWidth().padding(start = 8.dp, end = 20.dp, top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { AppIcon(R.drawable.ic_back, "뒤로") }
            Box(Modifier.weight(1f)) {
                SearchField(search.query, title, focus, vm::setQuery, onClear = vm::clearSearch)
            }
        }
        LazyColumn(Modifier.weight(1f), contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp)) {
            if (search.query.isBlank()) {
                if (onPlace != null && canMap) item { MapRow { keyboard.clearFocus(); map = true } }
                if (nearby.isNotEmpty()) {
                    item { SectionLabel("가까운 역") }
                    items(nearby, key = { "n" + it.first.id }) { (st, m) ->
                        StationRow(st, network, trailing = TripFormat.distance(m)) { keyboard.clearFocus(); onStation(st) }
                    }
                } else item {
                    Text(if (onPlace != null) "역, 버스정류장, 장소, 주소로 찾을 수 있어요. 역은 초성(ㅈㅅ)도 돼요" else "역 이름이나 초성(ㅈㅅ)으로 찾을 수 있어요",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(top = 20.dp, start = 4.dp))
                }
                return@LazyColumn
            }
            searchResults(search, network, here, places = onPlace != null, onStop = {
                keyboard.clearFocus()
                if (canMap) { vm.clearSearch(); initial = MapPick.of(it); map = true } else onPlace?.invoke(MapPick.of(it).place())
            },
                onStation = { keyboard.clearFocus(); onStation(it) }, onPlace = { keyboard.clearFocus(); onPlace?.invoke(it) })
        }
    }
}

/** 역 → 버스정류장 → 장소. 검색 화면과 지도 화면이 같은 결과를 보여준다. */
internal fun LazyListScope.searchResults(
    search: SearchState, network: SubwayNetwork?, here: GeoPoint?, places: Boolean,
    onStop: (StopGroup) -> Unit, onStation: (Station) -> Unit, onPlace: (Place) -> Unit,
) {
    if (search.stations.isNotEmpty()) {
        item { SectionLabel("지하철역") }
        items(search.stations, key = { "s" + it.id }) { st -> StationRow(st, network) { onStation(st) } }
    }
    if (!places) {
        if (search.stations.isEmpty()) item { Empty("'${search.query}'에 맞는 역이 없어요.") }
        return
    }
    if (search.stops.isNotEmpty()) {
        item { SectionLabel("버스정류장") }
        items(search.stops, key = { "b" + it.name + it.stops.first().point }) { s -> StopRow(s, here) { onStop(s) } }
    }
    item { SectionLabel("장소 · 주소") }
    when {
        search.placesLoading -> item { Empty("장소를 찾고 있어요…") }
        search.placesError != null -> item { Empty(search.placesError) }
        search.places.isEmpty() && search.query.trim().length < 2 -> item { Empty("두 글자 이상 입력하면 정류장과 장소도 찾아요") }
        search.places.isEmpty() -> item {
            Empty(if (search.stations.isEmpty() && search.stops.isEmpty()) "'${search.query}'에 맞는 곳이 없어요.\n역이나 정류장, 동네 이름으로 다시 찾아보세요." else "맞는 장소가 없어요")
        }
        else -> items(search.places, key = { "p" + it.address + it.point }) { p -> PlaceRow(p) { onPlace(p) } }
    }
}

@Composable
private fun StopRow(g: StopGroup, here: GeoPoint?, onClick: () -> Unit) {
    val first = g.stops.first()
    val sub = listOf(g.region, if (g.stops.size > 1) "정류장 ${g.stops.size}곳" else first.number).filter { it.isNotEmpty() }.joinToString(" · ")
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(g.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        here?.let { Text(TripFormat.distance(distanceMeters(it, first.point)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, modifier = Modifier.padding(start = 12.dp)) }
    }
}

/** 지도를 열기 전에 무엇이 밖으로 나가는지 먼저 알린다. */
@Composable
private fun MapRow(onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().padding(top = 12.dp).heightIn(min = 64.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_map, null)
        Column(Modifier.padding(start = 16.dp)) {
            Text("지도에서 고르기", style = MaterialTheme.typography.titleMedium)
            Text("지도를 열면 보는 지역이 지도 서버로 전달돼요", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
        }
    }
}

@Composable
private fun Empty(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(vertical = 8.dp))

@Composable
internal fun SearchField(value: String, placeholder: String, focus: FocusRequester, onChange: (String) -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceVariant).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.extra.muted)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (value.isNotEmpty()) IconButton(onClick = onClear) { AppIcon(R.drawable.ic_close, "지우기", tint = MaterialTheme.extra.muted, size = 20.dp) }
    }
}

@Composable
fun StationRow(st: Station, network: SubwayNetwork?, trailing: String? = null, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(st.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
        // 같은 이름의 다른 지역 역을 구분할 수 있게 노선 표식을 이름 바로 옆에 둔다
        Row(Modifier.padding(start = 10.dp).weight(1f), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            st.lineIds.mapNotNull { network?.lines?.get(it) }.take(5).forEach { LineMark(it.name, lineColor(it.color)) }
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted) }
    }
}

@Composable
internal fun PlaceRow(p: Place, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
