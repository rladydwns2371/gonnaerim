package com.gonnaerim.app.ui.screens

import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.LineDot
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra

/**
 * 목적지·갈아탈 곳·타는 역을 고르는 한 가지 검색 화면. 열자마자 입력할 수 있다.
 * [onPlace]가 없으면 역만 찾는다.
 */
@Composable
fun SearchScreen(
    vm: AppViewModel, title: String, onBack: () -> Unit, onStation: (Station) -> Unit, onPlace: ((Place) -> Unit)?,
    nearby: List<Pair<Station, Double>> = emptyList(),
) {
    val search by vm.search.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val keyboard = LocalFocusManager.current
    val focus = remember { FocusRequester() }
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
                if (nearby.isNotEmpty()) {
                    item { SectionLabel("가까운 역") }
                    items(nearby, key = { "n" + it.first.id }) { (st, m) ->
                        StationRow(st, network, trailing = TripFormat.distance(m)) { keyboard.clearFocus(); onStation(st) }
                    }
                } else item {
                    Text(if (onPlace != null) "역 이름(초성도 돼요), 장소, 주소로 찾아요.\n타는 역과 환승은 자동으로 찾아 드려요." else "역 이름이나 초성으로 찾아요.",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(top = 20.dp, start = 4.dp))
                }
                return@LazyColumn
            }
            if (search.stations.isNotEmpty()) {
                item { SectionLabel("지하철역") }
                items(search.stations, key = { "s" + it.id }) { st -> StationRow(st, network) { keyboard.clearFocus(); onStation(st) } }
            }
            if (onPlace == null) {
                if (search.stations.isEmpty()) item { Empty("'${search.query}'에 맞는 역이 없어요.") }
                return@LazyColumn
            }
            item { SectionLabel("장소 · 주소") }
            when {
                search.placesLoading -> item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
                search.placesError != null -> item { Empty(search.placesError!!) }
                search.places.isEmpty() && search.query.trim().length < 2 -> item { Empty("두 글자 이상 입력하면 장소도 찾아요") }
                search.places.isEmpty() -> item {
                    Empty(if (search.stations.isEmpty()) "'${search.query}'에 맞는 역이나 장소가 없어요.\n역 이름이나 동네 이름으로 다시 찾아보세요." else "맞는 장소가 없어요")
                }
                else -> items(search.places, key = { "p" + it.address + it.point }) { p -> PlaceRow(p) { keyboard.clearFocus(); onPlace(p) } }
            }
        }
    }
}

@Composable
private fun Empty(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(vertical = 8.dp))

@Composable
private fun SearchField(value: String, placeholder: String, focus: FocusRequester, onChange: (String) -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.extra.card).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_search, null, tint = MaterialTheme.extra.muted)
        Spacer(Modifier.width(12.dp))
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
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(Modifier.width(40.dp), horizontalArrangement = Arrangement.spacedBy((-3).dp)) {
            st.lineIds.take(4).forEach { LineDot(lineColor(network?.lines?.get(it)?.color), 12.dp) }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(st.name, style = MaterialTheme.typography.titleMedium)
            Text(st.lineIds.mapNotNull { network?.lines?.get(it)?.name }.joinToString(" · "),
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        trailing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted) }
    }
}

@Composable
internal fun PlaceRow(p: Place, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.medium).clickable(role = Role.Button, onClick = onClick).padding(horizontal = 4.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_place, null, tint = MaterialTheme.colorScheme.secondary, size = 20.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(p.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
