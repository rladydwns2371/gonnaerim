package com.gonnaerim.app.ui.screens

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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.gonnaerim.app.R
import com.gonnaerim.app.data.SavedTrip
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.TripMode
import com.gonnaerim.app.ui.AppIcon
import com.gonnaerim.app.ui.AppViewModel
import com.gonnaerim.app.ui.Card
import com.gonnaerim.app.ui.LineDot
import com.gonnaerim.app.ui.Place
import com.gonnaerim.app.ui.SectionLabel
import com.gonnaerim.app.ui.Tip
import com.gonnaerim.app.ui.lineColor
import com.gonnaerim.app.ui.theme.extra

@Composable
fun HomeScreen(vm: AppViewModel, onOpenSettings: () -> Unit, onQuickStart: () -> Unit) {
    val search by vm.search.collectAsStateWithLifecycle()
    val favorites by vm.favorites.collectAsStateWithLifecycle()
    val recents by vm.recents.collectAsStateWithLifecycle()
    val network by vm.network.collectAsStateWithLifecycle()
    val focus = LocalFocusManager.current

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding().imePadding(),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 32.dp),
    ) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(28.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary), contentAlignment = Alignment.Center) {
                    AppIcon(R.drawable.ic_stat_gonnaerim, null, tint = MaterialTheme.colorScheme.onPrimary, size = 18.dp)
                }
                Spacer(Modifier.width(8.dp))
                Text("곧내림", style = MaterialTheme.typography.titleLarge, modifier = Modifier.weight(1f))
                IconButton(onClick = onOpenSettings) { AppIcon(R.drawable.ic_settings, "설정", tint = MaterialTheme.extra.muted) }
            }
            Spacer(Modifier.height(28.dp))
            Text("어디서\n내리세요?", style = MaterialTheme.typography.displaySmall)
            Spacer(Modifier.height(20.dp))
            SearchField(search.query, vm::setQuery, onClear = vm::clearSearch)
        }

        if (search.query.isBlank()) {
            if (favorites.isNotEmpty()) {
                item { SectionLabel("자주 가는 길") }
                items(favorites, key = { "f" + it.id }) { f ->
                    SavedRow(f, network, star = true, onOpen = { focus.clearFocus(); vm.openSaved(f) },
                        onQuickStart = if (f.mode == TripMode.SUBWAY) ({ vm.openSaved(f); onQuickStart() }) else null)
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (recents.isNotEmpty()) {
                item { SectionLabel("최근") }
                items(recents, key = { "r" + it.id }) { r ->
                    SavedRow(r, network, star = false, onOpen = { vm.openSaved(r) }, onQuickStart = null)
                    Spacer(Modifier.height(8.dp))
                }
            }
            if (favorites.isEmpty() && recents.isEmpty()) {
                item { EmptyHome() }
            }
        } else {
            if (search.stations.isNotEmpty()) {
                item { SectionLabel("지하철역") }
                items(search.stations, key = { "s" + it.id }) { st ->
                    StationRow(st, network) { focus.clearFocus(); vm.chooseStationDestination(st) }
                }
            }
            item { SectionLabel("장소 · 주소 (버스·도보)") }
            when {
                search.placesLoading -> item { Box(Modifier.fillMaxWidth().padding(16.dp), contentAlignment = Alignment.Center) { CircularProgressIndicator(Modifier.size(24.dp), strokeWidth = 2.dp) } }
                search.placesError != null -> item { Text(search.placesError!!, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(vertical = 8.dp)) }
                search.places.isEmpty() && search.query.trim().length < 2 -> item { Text("두 글자 이상 입력하면 장소도 찾아요", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted) }
                search.places.isEmpty() -> item {
                    Text(if (search.stations.isEmpty()) "'${search.query}'에 맞는 역이나 장소가 없어요.\n역 이름이나 동네 이름으로 다시 찾아보세요." else "맞는 장소가 없어요",
                        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.extra.muted, modifier = Modifier.padding(vertical = 8.dp))
                }
                else -> items(search.places, key = { "p" + it.address + it.point }) { p ->
                    PlaceRow(p) { focus.clearFocus(); vm.choosePlace(p) }
                }
            }
        }
    }
}

@Composable
private fun SearchField(value: String, onChange: (String) -> Unit, onClear: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.extra.card).padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(R.drawable.ic_search, null, tint = MaterialTheme.extra.muted)
        Spacer(Modifier.width(12.dp))
        Box(Modifier.weight(1f)) {
            if (value.isEmpty()) Text("역 이름, 장소, 주소", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.extra.muted)
            BasicTextField(
                value = value, onValueChange = onChange, singleLine = true,
                textStyle = MaterialTheme.typography.bodyLarge.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                modifier = Modifier.fillMaxWidth(),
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
private fun PlaceRow(p: Place, onClick: () -> Unit) {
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

@Composable
private fun SavedRow(s: SavedTrip, network: SubwayNetwork?, star: Boolean, onOpen: () -> Unit, onQuickStart: (() -> Unit)?) {
    Card(onClick = onOpen) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 14.dp), verticalAlignment = Alignment.CenterVertically) {
            AppIcon(if (s.mode == TripMode.SUBWAY) R.drawable.ic_subway else R.drawable.ic_bus, null,
                tint = if (star) MaterialTheme.colorScheme.primary else MaterialTheme.extra.muted, size = 22.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(s.label, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val sub = when (s.mode) {
                    TripMode.SUBWAY -> {
                        val to = network?.stations?.get(s.toStationId)
                        "지하철 · ${to?.name ?: "역 정보 없음"} 하차"
                    }
                    TripMode.POINT, TripMode.MIXED -> "장소 · 거리 기준 알림"
                } + if (s.next.isNotEmpty()) " · 갈아타기 ${s.next.size}번" else ""
                Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.extra.muted)
            }
            onQuickStart?.let {
                TextButton(onClick = it) { Text("바로 출발", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            }
        }
    }
}

@Composable
private fun EmptyHome() {
    Column(Modifier.padding(top = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("보던 건 계속 보세요.\n내릴 때가 되면 알려드릴게요.", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(4.dp))
        Tip("지하철은 내릴 역 이름을 검색하세요. 지금 있는 역은 자동으로 찾아요.")
        Tip("버스는 내릴 정류장 근처 장소나 주소를 검색하세요. 남은 거리로 알려드려요.")
        Tip("자주 가는 길은 별표로 저장하면 다음부터 한 번에 출발할 수 있어요.")
    }
}
