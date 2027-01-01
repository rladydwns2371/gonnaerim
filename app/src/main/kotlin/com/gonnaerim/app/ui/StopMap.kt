package com.gonnaerim.app.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.PointF
import android.graphics.RectF
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.gonnaerim.app.R
import com.gonnaerim.app.domain.BusStop
import com.gonnaerim.app.domain.BusStops
import com.gonnaerim.app.domain.GeoPoint
import com.gonnaerim.app.domain.Station
import com.gonnaerim.app.domain.SubwayNetwork
import com.gonnaerim.app.domain.distanceMeters
import com.gonnaerim.app.ui.screens.PickKind
import com.gonnaerim.app.ui.theme.colors
import kotlinx.coroutines.delay
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.expressions.Expression
import org.maplibre.android.style.layers.CircleLayer
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/** 지도 엔진은 Vulkan으로 그린다. 없는 기기(대개 2016년 이전)에서는 지도 없이 정류장 검색만 쓴다. */
fun mapSupported(context: Context): Boolean =
    context.packageManager.hasSystemFeature(PackageManager.FEATURE_VULKAN_HARDWARE_VERSION, 0x400003)

/** 지도를 옮길 곳. 같은 곳을 다시 눌러도 움직이도록 매번 새 객체를 넘긴다. */
class MapTarget(val point: GeoPoint, val zoom: Double = STOP_ZOOM)

const val STOP_ZOOM = 16.0
/** 이보다 멀리서 보면 정류장이 너무 많아 그리지 않는다 */
private const val MIN_STOP_ZOOM = 14.0
private const val MAX_STOPS = 400
private const val LOAD_PATIENCE_MS = 5_000L
private const val LIGHT_STYLE = "https://tiles.openfreemap.org/styles/liberty"
private const val DARK_STYLE = "https://tiles.openfreemap.org/styles/fiord"

private const val STOPS = "gn-stops"
private const val PICKED = "gn-picked"
private const val HERE = "gn-here"
private const val STATIONS = "gn-stations"
/** 이보다 멀리서는 역도 너무 빽빽하다 */
private const val MIN_STATION_ZOOM = 10.5
private val PLACES = arrayOf("poi_r1", "poi_r7", "poi_r20")
private const val ICON = "gn-bus"
private const val ICON_PICKED = "gn-bus-picked"
private const val ICON_STATION = "gn-subway-picked"

/**
 * 역·정류장·장소를 고르는 지도. 배경 지도만 OpenFreeMap에서 받고(보는 지역이 전달된다), 역·정류장·내 위치는 이 기기 안에서 그린다.
 * 이동 중 화면에는 쓰지 않는다(D-031).
 */
@Composable
fun StopMap(
    network: SubwayNetwork?, stops: BusStops?, start: MapTarget, target: MapTarget?, here: GeoPoint?, picked: GeoPoint?, pickedKind: PickKind?,
    onStation: (Station) -> Unit, onStop: (BusStop) -> Unit, onSpot: (point: GeoPoint, name: String?) -> Unit, onMoved: (center: GeoPoint, stopsShown: Boolean, byUser: Boolean) -> Unit,
    onLoaded: (Boolean) -> Unit, modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dark = isSystemInDarkTheme()
    val c = MaterialTheme.colors
    val colors = MapColors(pin = c.muted, onPin = c.background, picked = c.selection, onPicked = c.onSelection, here = c.success, halo = c.background, text = c.text)
    val tapPx = with(LocalDensity.current) { 28.dp.toPx() }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    var style by remember { mutableStateOf<Style?>(null) }
    val stopsNow by rememberUpdatedState(stops)
    val networkNow by rememberUpdatedState(network)
    val onStationNow by rememberUpdatedState(onStation)
    val onStopNow by rememberUpdatedState(onStop)
    val onSpotNow by rememberUpdatedState(onSpot)
    val onMovedNow by rememberUpdatedState(onMoved)
    val onLoadedNow by rememberUpdatedState(onLoaded)

    val view = remember {
        MapLibre.getInstance(context)
        val options = MapLibreMapOptions.createFromAttributes(context)
            .textureMode(true) // 화면 전환(페이드) 중에도 지도가 따로 놀지 않게
            .camera(CameraPosition.Builder().target(start.point.latLng()).zoom(start.zoom).build())
        MapView(context, options).apply { onCreate(null) }
    }

    fun drawStops() {
        val m = map ?: return
        val source = style?.takeIf { it.isFullyLoaded }?.getSourceAs<GeoJsonSource>(STOPS) ?: return
        val all = stopsNow
        val b = m.projection.visibleRegion.latLngBounds
        val shown = if (all == null || m.cameraPosition.zoom < MIN_STOP_ZOOM) emptyList()
        else all.within(b.latitudeSouth, b.longitudeWest, b.latitudeNorth, b.longitudeEast, MAX_STOPS)
        source.setGeoJson(FeatureCollection.fromFeatures(shown.map { s -> s.point.feature().apply { addStringProperty("name", s.name) } }))
    }

    DisposableEffect(view) {
        view.getMapAsync { m ->
            m.uiSettings.apply {
                isRotateGesturesEnabled = false
                isTiltGesturesEnabled = false
                // 출처는 화면에 항상 보이게 직접 적는다
                isLogoEnabled = false
                isAttributionEnabled = false
            }
            var byUser = false
            m.addOnCameraMoveStartedListener { why -> if (why == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) byUser = true }
            m.addOnCameraIdleListener {
                drawStops()
                m.cameraPosition.target?.let { onMovedNow(GeoPoint(it.latitude, it.longitude), m.cameraPosition.zoom >= MIN_STOP_ZOOM, byUser) }
            }
            m.addOnMapClickListener { at ->
                // 핀보다 넉넉한 손가락 크기 안에서 가장 가까운 정류장
                val p = m.projection.toScreenLocation(at)
                val edge = m.projection.fromScreenLocation(PointF(p.x + tapPx, p.y))
                val tapped = GeoPoint(at.latitude, at.longitude)
                val stop = if (m.cameraPosition.zoom < MIN_STOP_ZOOM) null
                else stopsNow?.nearest(tapped, distanceMeters(tapped, GeoPoint(edge.latitude, edge.longitude)))
                val reach = distanceMeters(tapped, GeoPoint(edge.latitude, edge.longitude))
                val station = if (m.cameraPosition.zoom < MIN_STATION_ZOOM) null else networkNow?.nearest(tapped, 1)?.firstOrNull()?.takeIf { it.second <= reach }
                // 가게나 건물 이름이 적힌 곳을 누르면 그 이름을 쓴다
                fun placeName() = m.queryRenderedFeatures(RectF(p.x - tapPx / 2, p.y - tapPx / 2, p.x + tapPx / 2, p.y + tapPx / 2), *PLACES).firstNotNullOfOrNull { f ->
                    listOf("name:ko", "name").firstNotNullOfOrNull { k -> if (f.hasNonNullValueForProperty(k)) f.getStringProperty(k).takeIf(String::isNotBlank) else null }
                }
                when {
                    // 역 표시가 더 크므로, 겹치면 확실히 더 가까운 쪽
                    station != null && (stop == null || station.second <= distanceMeters(tapped, stop.point) * 1.5) -> onStationNow(station.first)
                    stop != null -> onStopNow(stop)
                    // 멀리서 보며 누르면 어디인지 정확하지 않다: 먼저 그곳으로 가까이 간다
                    m.cameraPosition.zoom < MIN_STOP_ZOOM -> m.easeCamera(CameraUpdateFactory.newLatLngZoom(at, STOP_ZOOM), 400)
                    else -> onSpotNow(tapped, placeName())
                }
                true
            }
            m.addOnMapLongClickListener { at -> onSpotNow(GeoPoint(at.latitude, at.longitude), null); true }
            map = m
        }
        onDispose { }
    }

    val owner = LocalLifecycleOwner.current
    DisposableEffect(view, owner) {
        var started = false
        var resumed = false
        val observer = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> { view.onStart(); started = true }
                Lifecycle.Event.ON_RESUME -> { view.onResume(); resumed = true }
                Lifecycle.Event.ON_PAUSE -> { view.onPause(); resumed = false }
                Lifecycle.Event.ON_STOP -> { view.onStop(); started = false }
                else -> Unit
            }
        }
        owner.lifecycle.addObserver(observer)
        onDispose {
            owner.lifecycle.removeObserver(observer)
            if (resumed) view.onPause()
            if (started) view.onStop()
            view.onDestroy()
        }
    }

    LaunchedEffect(map, dark) {
        val m = map ?: return@LaunchedEffect
        style = null
        val builder = Style.Builder().fromUri(if (dark) DARK_STYLE else LIGHT_STYLE)
        m.setStyle(builder) { s -> prepare(context, s, colors); style = s }
    }
    // 인터넷이 없으면 엔진은 실패를 알리지 않고 연결될 때까지 기다린다(연결되면 저절로 나온다). 기다리는 이유는 우리가 알려야 한다
    LaunchedEffect(style != null) { if (style != null) onLoadedNow(true) else { delay(LOAD_PATIENCE_MS); onLoadedNow(false) } }
    LaunchedEffect(style, stops) { drawStops() }
    LaunchedEffect(style, network) {
        val n = network ?: return@LaunchedEffect
        style?.getSourceAs<GeoJsonSource>(STATIONS)?.setGeoJson(FeatureCollection.fromFeatures(n.stations.values.map { s ->
            s.point.feature().apply {
                addStringProperty("name", s.name)
                // 갈아타는 역은 노선이 여럿이라 노선색 대신 글자색
                addStringProperty("color", if (s.lineIds.size > 1) hex(c.text) else n.lines[s.lineIds.first()]?.color ?: hex(c.muted))
            }
        }))
    }
    LaunchedEffect(style, here) {
        style?.getSourceAs<GeoJsonSource>(HERE)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(here?.feature())))
    }
    LaunchedEffect(style, picked, pickedKind) {
        val f = picked?.feature()?.apply { when (pickedKind) { PickKind.STATION -> addStringProperty("icon", ICON_STATION); PickKind.STOP -> addStringProperty("icon", ICON_PICKED); else -> Unit } }
        style?.getSourceAs<GeoJsonSource>(PICKED)?.setGeoJson(FeatureCollection.fromFeatures(listOfNotNull(f)))
    }
    LaunchedEffect(map, target) {
        val t = target ?: return@LaunchedEffect
        map?.easeCamera(CameraUpdateFactory.newLatLngZoom(t.point.latLng(), t.zoom), 400)
    }

    AndroidView({ view }, modifier)
}

private class MapColors(val pin: Color, val onPin: Color, val picked: Color, val onPicked: Color, val here: Color, val halo: Color, val text: Color)

private fun hex(c: Color) = "#%06X".format(c.toArgb() and 0xFFFFFF)
private fun GeoPoint.latLng() = LatLng(lat, lon)
private fun GeoPoint.feature(): Feature = Feature.fromGeometry(Point.fromLngLat(lon, lat))

/** 지명을 한글만 남기고, 그 위에 정류장·고른 곳·내 위치 층을 얹는다. */
private fun prepare(context: Context, style: Style, c: MapColors) {
    val korean = Expression.coalesce(Expression.get("name:ko"), Expression.get("name"))
    style.layers.filterIsInstance<SymbolLayer>()
        .filter { it.textField.expression?.toString()?.contains("name") == true }
        .forEach { it.setProperties(PropertyFactory.textField(korean)) }

    // 배경 지도에 그려진 역과 버스정류장은 빼고 우리 것만 보여준다
    (PLACES.toList() + "poi_transit").forEach { id ->
        style.getLayerAs<SymbolLayer>(id)?.let { l ->
            val ours = Expression.match(Expression.get("class"), Expression.literal(true), Expression.stop("bus", false), Expression.stop("rail", false), Expression.stop("railway", false))
            l.setFilter(l.filter?.let { Expression.all(it, ours) } ?: ours)
        }
    }

    // 입체 건물은 길과 정류장을 가린다. 대신 멀리서만 쓰는 평면 건물을 가까이서도 보여준다
    style.layers.filterIsInstance<FillExtrusionLayer>().forEach { style.removeLayer(it) }
    style.getLayer("building")?.maxZoom = 24f

    style.addImage(ICON, icon(context, R.drawable.ic_bus, c.onPin, 14))
    style.addImage(ICON_PICKED, icon(context, R.drawable.ic_bus, c.onPicked, 20))
    style.addImage(ICON_STATION, icon(context, R.drawable.ic_subway, c.onPicked, 20))
    listOf(STOPS, STATIONS, HERE, PICKED).forEach { style.addSource(GeoJsonSource(it)) }

    fun circle(id: String, source: String, color: Color, vararg radius: Expression.Stop) = CircleLayer(id, source).withProperties(
        PropertyFactory.circleColor(color.toArgb()), PropertyFactory.circleStrokeColor(c.halo.toArgb()), PropertyFactory.circleStrokeWidth(2f),
        PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(), *radius)),
    )
    style.addLayer(circle("gn-stop-dot", STOPS, c.pin, Expression.stop(14, 4f), Expression.stop(16, 11f)))
    style.addLayer(SymbolLayer("gn-stop-icon", STOPS).withProperties(
        PropertyFactory.iconImage(ICON), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
    ).apply { minZoom = 15.5f })
    style.addLayer(SymbolLayer("gn-stop-name", STOPS).withProperties(
        PropertyFactory.textField(Expression.get("name")), PropertyFactory.textFont(arrayOf("Noto Sans Regular")), PropertyFactory.textSize(12f),
        PropertyFactory.textColor(c.text.toArgb()), PropertyFactory.textHaloColor(c.halo.toArgb()), PropertyFactory.textHaloWidth(1.5f),
        PropertyFactory.textAnchor("top"), PropertyFactory.textOffset(arrayOf(0f, 1.1f)), PropertyFactory.textMaxWidth(8f),
    ).apply { minZoom = 15.5f })
    // 역: 노선도의 점과 같은 그림(노선색 고리에 흰 구멍)
    style.addLayer(CircleLayer("gn-station-dot", STATIONS).withProperties(
        PropertyFactory.circleColor(c.halo.toArgb()), PropertyFactory.circleStrokeColor(Expression.toColor(Expression.get("color"))),
        PropertyFactory.circleStrokeWidth(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11, 2f), Expression.stop(16, 6f))),
        PropertyFactory.circleRadius(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(11, 2.5f), Expression.stop(16, 8f))),
    ).apply { minZoom = MIN_STATION_ZOOM.toFloat() })
    style.addLayer(SymbolLayer("gn-station-name", STATIONS).withProperties(
        PropertyFactory.textField(Expression.get("name")), PropertyFactory.textFont(arrayOf("Noto Sans Bold")),
        PropertyFactory.textSize(Expression.interpolate(Expression.linear(), Expression.zoom(), Expression.stop(12, 11f), Expression.stop(16, 16f))),
        PropertyFactory.textColor(c.text.toArgb()), PropertyFactory.textHaloColor(c.halo.toArgb()), PropertyFactory.textHaloWidth(2f),
        PropertyFactory.textAnchor("bottom"), PropertyFactory.textOffset(arrayOf(0f, -1f)),
    ).apply { minZoom = 12f })
    style.addLayer(circle("gn-here-dot", HERE, c.here, Expression.stop(10, 7f), Expression.stop(16, 8f)))
    style.addLayer(circle("gn-picked-dot", PICKED, c.picked, Expression.stop(10, 9f), Expression.stop(16, 17f)))
    style.addLayer(SymbolLayer("gn-picked-icon", PICKED).withProperties(
        PropertyFactory.iconImage(Expression.get("icon")), PropertyFactory.iconAllowOverlap(true), PropertyFactory.iconIgnorePlacement(true),
    ))
}

private fun icon(context: Context, id: Int, tint: Color, dp: Int): Bitmap {
    val px = (dp * context.resources.displayMetrics.density).toInt()
    val d = ContextCompat.getDrawable(context, id)!!.mutate()
    d.setTint(tint.toArgb())
    d.setBounds(0, 0, px, px)
    return createBitmap(px, px).also { d.draw(Canvas(it)) }
}
