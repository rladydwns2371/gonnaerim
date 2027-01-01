package com.gonnaerim.app.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.StopGroup
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.notify.TripFormat
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.LineMark
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.SearchState
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.colors

/** 역 → 버스정류장 → 장소. 고르면 지도가 그리로 간다. */
internal fun LazyListScope.searchResults(
    search: SearchState, network: SubwayNetwork?, here: GeoPoint?,
    onStop: (StopGroup) -> Unit, onStation: (Station) -> Unit, onPlace: (Place) -> Unit,
) {
    if (search.stations.isNotEmpty()) {
        item { SectionLabel("지하철역") }
        items(search.stations, key = { "s" + it.id }) { st -> StationRow(st, network) { onStation(st) } }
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
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        here?.let { Text(TripFormat.distance(distanceMeters(it, first.point)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted, modifier = Modifier.padding(start = 12.dp)) }
    }
}

@Composable
private fun Empty(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colors.muted, modifier = Modifier.padding(vertical = 8.dp))

@Composable
internal fun SearchField(value: String, placeholder: String, focus: FocusRequester, onChange: (String) -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 56.dp).clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colors.surface).padding(start = 16.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text(placeholder, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colors.muted)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colors.text),
                cursorBrush = SolidColor(MaterialTheme.colors.focus),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth().focusRequester(focus),
            )
        }
        if (value.isNotEmpty()) IconButton(onClick = onClear) { AppIcon(R.drawable.ic_close, "지우기", tint = MaterialTheme.colors.muted, size = 20.dp) }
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
        trailing?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted) }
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
            if (p.address.isNotBlank()) Text(p.address, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colors.muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
