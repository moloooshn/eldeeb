package com.subhashh.lumen.ui.map

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.subhashh.lumen.data.GeoPoint
import com.subhashh.lumen.data.MediaItem
import com.subhashh.lumen.data.PlaceStore
import com.subhashh.lumen.ui.components.pressable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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
import org.maplibre.android.style.layers.PropertyFactory
import org.maplibre.android.style.layers.RasterLayer
import org.maplibre.android.style.layers.SymbolLayer
import org.maplibre.android.style.sources.GeoJsonSource
import org.maplibre.android.style.sources.RasterSource
import org.maplibre.android.style.sources.TileSet
import org.maplibre.geojson.Feature
import org.maplibre.geojson.FeatureCollection
import org.maplibre.geojson.Point

/**
 * Every photo at the place it was taken, not one pin per town.
 *
 * Lumen's Places page groups photos by the town nearest to them, which is what a card list needs
 * and the wrong thing for a map: a library shot in one town becomes a single pin with a count,
 * however far apart the photos really are. Here each photo is its own point, at the coordinates
 * read from its own EXIF.
 *
 * Points that are close on screen cluster, and split as the map is zoomed, the way Google Photos
 * does it: MapLibre's own clustering, which needs no work per frame and no state of ours. A tap on
 * a cluster zooms into it; a tap on a single photo opens it.
 *
 * Two base layers, toggled with the button: OpenStreetMap vector tiles (OpenFreeMap, free, no key)
 * and Esri World Imagery satellite. Both need their attribution shown, which the label at the
 * bottom does.
 */
@Composable
fun PhotoMapScreen(
    /** Every located item: its id and its own coordinates. */
    points: List<Pair<Long, GeoPoint>>,
    /** Items in the library with no location at all, said plainly rather than put somewhere. */
    withoutLocation: Int,
    dark: Boolean,
    /** Called when a photo is tapped, after the camera moves to it; null when a tap only zooms. */
    onOpenPhoto: ((Long) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var satellite by remember { mutableStateOf(false) }
    val collection = remember(points) { featureCollection(points) }

    val map = remember {
        MapLibre.getInstance(context.applicationContext)
        MapView(context, MapLibreMapOptions.createFromAttributes(context).textureMode(true)).apply {
            onCreate(null)
            getMapAsync { m ->
                m.uiSettings.isLogoEnabled = false
                m.uiSettings.isAttributionEnabled = true
                m.cameraPosition = CameraPosition.Builder()
                    .target(LatLng(points.firstOrNull()?.second?.latitude ?: 20.0, points.firstOrNull()?.second?.longitude ?: 0.0))
                    .zoom(if (points.isEmpty()) 1.5 else 9.0)
                    .build()
                m.setStyle(style(satellite = false, collection = collection, dark = dark))
                m.addOnMapClickListener { latLng ->
                    onTap(m, latLng, onOpenPhoto)
                    true
                }
            }
        }
    }

    // Switching base layers rebuilds the style; the points go back on with it.
    DisposableEffect(satellite, dark) {
        map.getMapAsync { m -> m.setStyle(style(satellite, collection, dark)) }
        onDispose { }
    }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> map.onStart()
                Lifecycle.Event.ON_RESUME -> map.onResume()
                Lifecycle.Event.ON_PAUSE -> map.onPause()
                Lifecycle.Event.ON_STOP -> map.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            map.onPause()
            map.onStop()
            map.onDestroy()
        }
    }

    Box(modifier.fillMaxSize()) {
        AndroidView(factory = { map }, modifier = Modifier.fillMaxSize())

        Text(
            if (satellite) "© Esri, Maxar, Earthstar Geographics" else "© OpenStreetMap contributors",
            fontSize = 11.sp,
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(10.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                .padding(horizontal = 6.dp, vertical = 2.dp),
        )

        Box(
            Modifier
                .align(Alignment.TopEnd)
                .statusBarsPadding()
                .padding(12.dp)
                .clip(RoundedCornerShape(20.dp))
                .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.85f))
                .pressable({ satellite = !satellite }, pressedScale = 0.94f)
                .padding(horizontal = 14.dp, vertical = 8.dp),
        ) {
            Text(
                if (satellite) "خريطة" else "قمر صناعي",
                fontSize = 14.sp,
                color = MaterialTheme.colorScheme.onSurface,
            )
        }

        if (withoutLocation > 0) {
            Text(
                "$withoutLocation صورة بدون مكان",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.7f),
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(12.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(MaterialTheme.colorScheme.surface.copy(alpha = 0.75f))
                    .padding(horizontal = 8.dp, vertical = 4.dp),
            )
        }
    }
}

private const val ClusterLayer = "photo-clusters"
private const val CountLayer = "photo-cluster-count"
private const val PointLayer = "photo-points"
private const val Source = "photos"

private fun featureCollection(points: List<Pair<Long, GeoPoint>>): FeatureCollection {
    val features = points.map { (id, p) ->
        Feature.fromGeometry(Point.fromLngLat(p.longitude, p.latitude)).apply { addNumberProperty("mediaId", id) }
    }
    return FeatureCollection.fromFeatures(features)
}

/** The base map (vector or satellite) with the photos' own points and MapLibre's clustering on it. */
private fun style(satellite: Boolean, collection: FeatureCollection, dark: Boolean): Style.Builder {
    val builder = if (satellite) {
        val tiles = TileSet("2.1.0", "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/{z}/{y}/{x}")
        Style.Builder()
            .withSource(RasterSource("satellite", tiles, 256))
            .withLayer(RasterLayer("satellite-layer", "satellite"))
    } else {
        Style.Builder().fromUri("https://tiles.openfreemap.org/styles/" + if (dark) "dark" else "liberty")
    }
    val source = GeoJsonSource(
        Source,
        collection,
        org.maplibre.android.style.sources.GeoJsonOptions()
            .withCluster(true)
            .withClusterRadius(55)
            .withClusterMaxZoom(17),
    )
    val clusters = CircleLayer(ClusterLayer, Source)
        .withFilter(Expression.has("point_count"))
        .withProperties(
            PropertyFactory.circleColor("#2E7D57"),
            PropertyFactory.circleRadius(16f),
            PropertyFactory.circleStrokeWidth(2f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
        )
    val counts = SymbolLayer(CountLayer, Source)
        .withFilter(Expression.has("point_count"))
        .withProperties(
            PropertyFactory.textField(Expression.get("point_count")),
            PropertyFactory.textSize(12f),
            PropertyFactory.textColor("#FFFFFF"),
            PropertyFactory.textAllowOverlap(true),
        )
    val singles = CircleLayer(PointLayer, Source)
        .withFilter(Expression.not(Expression.has("point_count")))
        .withProperties(
            PropertyFactory.circleColor("#C9A227"),
            PropertyFactory.circleRadius(7f),
            PropertyFactory.circleStrokeWidth(2f),
            PropertyFactory.circleStrokeColor("#FFFFFF"),
        )
    return builder.withSource(source).withLayer(clusters).withLayer(counts).withLayer(singles)
}

/**
 * A tap on a cluster moves the camera into it; a tap on a single photo opens it. Clusters are
 * found by the layer they are drawn on, so nothing has to be tracked between frames.
 */
private fun onTap(map: MapLibreMap, at: LatLng, onOpenPhoto: ((Long) -> Unit)?) {
    val screen = map.projection.toScreenLocation(at)
    if (map.queryRenderedFeatures(screen, ClusterLayer).isNotEmpty()) {
        map.animateCamera(CameraUpdateFactory.newLatLngZoom(at, map.cameraPosition.zoom + 2.0))
        return
    }
    val point = map.queryRenderedFeatures(screen, PointLayer).firstOrNull() ?: return
    // A photo of its own: go to it, and hand it over when the app can open one.
    map.animateCamera(CameraUpdateFactory.newLatLngZoom(at, maxOf(map.cameraPosition.zoom, 15.5)))
    val id = point.getNumberProperty("mediaId")?.toLong() ?: return
    onOpenPhoto?.invoke(id)
}

/** What a map is made of: the photos that have their own coordinates, and the ones that have none. */
data class PhotoMapPoints(
    val points: List<Pair<Long, GeoPoint>>,
    /** Not drawn anywhere: a photo with no coordinates is never put on a guessed spot. */
    val missing: List<MediaItem>,
)

/**
 * Every item in [library] with its own coordinates read from its own file, and the ones with none.
 * Nothing here invents a position: no town's middle, no last known place.
 */
suspend fun photoMapPoints(context: Context, library: List<MediaItem>): PhotoMapPoints =
    withContext(Dispatchers.IO) {
        val stored = PlaceStore.of(context).all()
        val points = ArrayList<Pair<Long, GeoPoint>>(library.size)
        val missing = ArrayList<MediaItem>()
        for (item in library) {
            val point = stored[item.id]?.point
            if (point == null) missing.add(item) else points.add(item.id to point)
        }
        PhotoMapPoints(points, missing)
    }
