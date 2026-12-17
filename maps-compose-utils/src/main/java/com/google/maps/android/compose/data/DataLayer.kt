/*
 * Copyright 2026 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.maps.android.compose.data

import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.RawRes
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalResources
import com.google.android.gms.maps.GoogleMap
import com.google.maps.android.collections.GroundOverlayManager
import com.google.maps.android.collections.MarkerManager
import com.google.maps.android.collections.PolygonManager
import com.google.maps.android.collections.PolylineManager
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.InputHandler
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.rememberReattachClickListenersHandle
import com.google.maps.android.data.DataLayerLoader
import com.google.maps.android.data.renderer.IconProvider
import com.google.maps.android.data.renderer.UrlIconProvider
import com.google.maps.android.data.renderer.mapview.MapViewRenderer
import com.google.maps.android.data.renderer.model.DataLayer
import com.google.maps.android.data.renderer.model.DataScene
import com.google.maps.android.data.renderer.model.Feature
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.FileNotFoundException
import java.io.InputStream

/**
 * Renders a platform-agnostic [DataScene] onto the map using [MapViewRenderer].
 *
 * When [scene] changes or the composable leaves composition, previously rendered features are
 * removed from the map.
 *
 * @param scene the [DataScene] to render.
 * @param iconProvider the [IconProvider] used to fetch remote marker or ground overlay icons.
 * @param useAdvancedMarkers whether to render point features using Advanced Markers.
 * @param markerManager an optional [MarkerManager] to manage rendered markers.
 * @param polygonManager an optional [PolygonManager] to manage rendered polygons.
 * @param polylineManager an optional [PolylineManager] to manage rendered polylines.
 * @param groundOverlayManager an optional [GroundOverlayManager] to manage rendered ground overlays.
 * @param onFeatureClick an optional callback invoked when a rendered point, polyline, or polygon
 * feature belonging to [scene] is clicked. For point features, return `true` to consume the event
 * and suppress the default marker info window and camera move, or `false` to preserve default
 * behavior. The return value is ignored for polyline and polygon clicks.
 */
@Composable
@GoogleMapComposable
@MapsComposeExperimentalApi
public fun DataSceneOverlay(
    scene: DataScene,
    iconProvider: IconProvider = remember { UrlIconProvider() },
    useAdvancedMarkers: Boolean = false,
    markerManager: MarkerManager? = null,
    polygonManager: PolygonManager? = null,
    polylineManager: PolylineManager? = null,
    groundOverlayManager: GroundOverlayManager? = null,
    onFeatureClick: ((Feature) -> Boolean)? = null,
) {
    val reattach = rememberReattachClickListenersHandle()
    val rendererHolder = remember { RendererHolder() }

    if (onFeatureClick != null) {
        val currentOnFeatureClick by rememberUpdatedState(onFeatureClick)
        InputHandler(
            onMarkerClick = { marker ->
                dispatchFeatureClick(rendererHolder.renderer, marker, currentOnFeatureClick)
            },
            onPolygonClick = { polygon ->
                dispatchFeatureClick(rendererHolder.renderer, polygon, currentOnFeatureClick)
            },
            onPolylineClick = { polyline ->
                dispatchFeatureClick(rendererHolder.renderer, polyline, currentOnFeatureClick)
            },
        )
    }

    MapEffect(
        iconProvider,
        markerManager,
        polygonManager,
        polylineManager,
        groundOverlayManager,
        scene,
        useAdvancedMarkers,
    ) { map ->
        val renderer = createAndRenderScene(
            map = map,
            scene = scene,
            iconProvider = iconProvider,
            useAdvancedMarkers = useAdvancedMarkers,
            markerManager = markerManager,
            polygonManager = polygonManager,
            polylineManager = polylineManager,
            groundOverlayManager = groundOverlayManager,
            reattach = reattach,
        )
        rendererHolder.renderer = renderer
        try {
            awaitCancellation()
        } finally {
            rendererHolder.renderer = null
            renderer.clear()
        }
    }
}

/**
 * Renders a platform-agnostic [DataLayer] (parsed from GeoJSON, KML, KMZ, or GPX) onto the map
 * using [MapViewRenderer].
 *
 * @param layer the [DataLayer] to render.
 * @param iconProvider the [IconProvider] used to fetch remote marker or ground overlay icons.
 * @param useAdvancedMarkers whether to render point features using Advanced Markers.
 * @param markerManager an optional [MarkerManager] to manage rendered markers.
 * @param polygonManager an optional [PolygonManager] to manage rendered polygons.
 * @param polylineManager an optional [PolylineManager] to manage rendered polylines.
 * @param groundOverlayManager an optional [GroundOverlayManager] to manage rendered ground overlays.
 * @param onFeatureClick an optional callback invoked when a rendered point, polyline, or polygon
 * feature belonging to [layer] is clicked. For point features, return `true` to consume the event
 * and suppress the default marker info window and camera move, or `false` to preserve default
 * behavior. The return value is ignored for polyline and polygon clicks.
 */
@Composable
@GoogleMapComposable
@MapsComposeExperimentalApi
public fun DataLayerOverlay(
    layer: DataLayer,
    iconProvider: IconProvider = remember { UrlIconProvider() },
    useAdvancedMarkers: Boolean = false,
    markerManager: MarkerManager? = null,
    polygonManager: PolygonManager? = null,
    polylineManager: PolylineManager? = null,
    groundOverlayManager: GroundOverlayManager? = null,
    onFeatureClick: ((Feature) -> Boolean)? = null,
) {
    val scene = remember(layer) { DataScene(listOf(layer)) }
    DataSceneOverlay(
        scene = scene,
        iconProvider = iconProvider,
        useAdvancedMarkers = useAdvancedMarkers,
        markerManager = markerManager,
        polygonManager = polygonManager,
        polylineManager = polylineManager,
        groundOverlayManager = groundOverlayManager,
        onFeatureClick = onFeatureClick,
    )
}

/**
 * Asynchronously loads and remembers a [DataLayer] from an application asset file (supporting
 * `.geojson`, `.json`, `.kml`, `.kmz`, and `.gpx`) using [DataLayerLoader].
 *
 * While a new [assetName] is loading, the previously loaded [DataLayer] (if any) is retained to
 * prevent visual flickering until parsing completes. If loading or parsing the new [assetName]
 * fails, the returned value resets to `null` and [onError] is invoked so stale data from a
 * previous source is not shown.
 *
 * @param assetName the path of the asset file in the application's `assets/` directory.
 * @param ioDispatcher the [CoroutineDispatcher] used for reading and parsing the asset file.
 * Custom dispatcher instances must be remembered across recompositions.
 * @param onError an optional callback invoked when loading or parsing fails. Note that
 * [DataLayerLoader.loadAsset] catches internal I/O and parse exceptions and returns `null`, in
 * which case [onError] receives a generic [IllegalStateException] identifying [assetName].
 * @return the loaded [DataLayer], or `null` before the first load completes or if the current load
 * fails.
 */
@Composable
@MapsComposeExperimentalApi
public fun rememberDataLayer(
    assetName: String,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onError: ((Throwable) -> Unit)? = null,
): DataLayer? {
    val context = LocalContext.current
    return rememberDataLayerState(
        context,
        assetName,
        ioDispatcher,
        defaultErrorMessage = "Failed to load DataLayer from asset: $assetName",
        onError = onError,
    ) {
        DataLayerLoader(context, ioDispatcher).loadAsset(assetName)
    }
}

/**
 * Asynchronously loads and remembers a [DataLayer] from a raw Android resource (supporting
 * GeoJSON, KML, KMZ, and GPX) using [DataLayerLoader].
 *
 * While a new [rawResourceId] is loading, the previously loaded [DataLayer] (if any) is retained to
 * prevent visual flickering until parsing completes. If loading or parsing the new [rawResourceId]
 * fails, the returned value resets to `null` and [onError] is invoked so stale data from a
 * previous source is not shown.
 *
 * @param rawResourceId the `@RawRes` resource identifier to load.
 * @param fileName an optional file name hint (e.g., `"boroughs.geojson"` or `"campus.kmz"`) used by
 * [DataLayerLoader] for extension matching before falling back to content sniffing.
 * @param ioDispatcher the [CoroutineDispatcher] used for reading and parsing the raw resource.
 * Custom dispatcher instances must be remembered across recompositions.
 * @param onError an optional callback invoked when loading or parsing fails. Exceptions thrown
 * while opening the resource (such as `Resources.NotFoundException`) are forwarded directly; note
 * that [DataLayerLoader.loadInputStream] catches internal parse exceptions and returns `null`, in
 * which case [onError] receives a generic [IllegalStateException] identifying [rawResourceId].
 * @return the loaded [DataLayer], or `null` before the first load completes or if the current load
 * fails.
 */
@Composable
@MapsComposeExperimentalApi
public fun rememberDataLayer(
    @RawRes rawResourceId: Int,
    fileName: String? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onError: ((Throwable) -> Unit)? = null,
): DataLayer? {
    val context = LocalContext.current
    val resources = LocalResources.current
    return rememberDataLayerState(
        context,
        resources,
        rawResourceId,
        fileName,
        ioDispatcher,
        defaultErrorMessage = "Failed to load DataLayer from raw resource: $rawResourceId",
        onError = onError,
    ) {
        withContext(ioDispatcher) {
            resources.openRawResource(rawResourceId).use { stream ->
                DataLayerLoader(context, ioDispatcher).loadInputStream(stream, fileName)
            }
        }
    }
}

/**
 * Asynchronously loads and remembers a [DataLayer] from a content or file [Uri] (supporting
 * GeoJSON, KML, KMZ, and GPX) using [DataLayerLoader] and the application's `ContentResolver`.
 *
 * While a new [uri] is loading, the previously loaded [DataLayer] (if any) is retained to prevent
 * visual flickering until parsing completes. If opening or parsing [uri] fails, the returned value
 * resets to `null` and [onError] is invoked so stale data from a previous source is not shown.
 *
 * @param uri the content or file [Uri] to open via `ContentResolver.openInputStream`.
 * @param fileName an optional file name hint (e.g., `"trail.gpx"` or `"campus.kmz"`) used by
 * [DataLayerLoader] for extension matching before falling back to content sniffing. Defaults to
 * [Uri.getLastPathSegment].
 * @param ioDispatcher the [CoroutineDispatcher] used for reading and parsing the stream.
 * Custom dispatcher instances must be remembered across recompositions.
 * @param onError an optional callback invoked when opening or parsing fails.
 * @return the loaded [DataLayer], or `null` before the first load completes or if the current load
 * fails.
 */
@Composable
@MapsComposeExperimentalApi
public fun rememberDataLayer(
    uri: Uri,
    fileName: String? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onError: ((Throwable) -> Unit)? = null,
): DataLayer? {
    val context = LocalContext.current
    val effectiveFileName = fileName ?: uri.lastPathSegment
    return rememberDataLayerState(
        context,
        uri,
        effectiveFileName,
        ioDispatcher,
        defaultErrorMessage = "Failed to load DataLayer from URI: $uri",
        onError = onError,
    ) {
        withContext(ioDispatcher) {
            val stream = context.contentResolver.openInputStream(uri)
                ?: throw FileNotFoundException("Unable to open InputStream for URI: $uri")
            stream.use { inputStream ->
                DataLayerLoader(context, ioDispatcher).loadInputStream(inputStream, effectiveFileName)
            }
        }
    }
}

/**
 * Asynchronously loads and remembers a [DataLayer] from an arbitrary [InputStream] producer
 * (such as an in-memory string, a `File`, or a remote HTTP stream) using [DataLayerLoader].
 *
 * Loading is triggered initially and re-triggered whenever [key], [fileName], or [ioDispatcher]
 * changes. The stream returned by [openStream] is opened on [ioDispatcher] and closed automatically
 * after parsing completes. While a new load is in flight, the previously loaded [DataLayer] (if
 * any) is retained to prevent visual flickering; if loading or parsing fails, the returned value
 * resets to `null` and [onError] is invoked.
 *
 * @param key a stable key identifying the data source (for example, a URL string, file path, or
 * content hash). Changing [key] cancels any in-flight load and starts a new load.
 * @param fileName an optional file name hint (e.g., `"regions.geojson"` or `"route.gpx"`) used by
 * [DataLayerLoader] for extension matching before falling back to content sniffing.
 * @param ioDispatcher the [CoroutineDispatcher] used for invoking [openStream] and parsing the
 * stream. Custom dispatcher instances must be remembered across recompositions.
 * @param onError an optional callback invoked when opening or parsing fails.
 * @param openStream a suspending lambda that opens and returns the [InputStream] to parse.
 * @return the loaded [DataLayer], or `null` before the first load completes or if the current load
 * fails.
 */
@Composable
@MapsComposeExperimentalApi
public fun rememberDataLayerFromStream(
    key: Any?,
    fileName: String? = null,
    ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    onError: ((Throwable) -> Unit)? = null,
    openStream: suspend () -> InputStream,
): DataLayer? {
    val context = LocalContext.current
    val currentOpenStream by rememberUpdatedState(openStream)
    return rememberDataLayerState(
        context,
        key,
        fileName,
        ioDispatcher,
        defaultErrorMessage = "Failed to load DataLayer for key: $key",
        onError = onError,
    ) {
        withContext(ioDispatcher) {
            currentOpenStream().use { stream ->
                DataLayerLoader(context, ioDispatcher).loadInputStream(stream, fileName)
            }
        }
    }
}

private class RendererHolder {
    var renderer: MapViewRenderer? = null
}

internal fun dispatchFeatureClick(
    renderer: MapViewRenderer?,
    mapObject: Any,
    onFeatureClick: (Feature) -> Boolean,
): Boolean {
    val feature = renderer?.getFeatureForMapObject(mapObject) ?: return false
    return onFeatureClick(feature)
}

@Composable
internal fun rememberDataLayerState(
    vararg keys: Any?,
    defaultErrorMessage: String,
    onError: ((Throwable) -> Unit)?,
    loaderBlock: suspend () -> DataLayer?,
): DataLayer? {
    val onErrorState by rememberUpdatedState(onError)
    var loadedLayer by remember { mutableStateOf<DataLayer?>(null) }

    LaunchedEffect(keys = keys) {
        loadedLayer = loadLayerWithErrorCallback(
            defaultErrorMessage = defaultErrorMessage,
            onError = { onErrorState?.invoke(it) },
            loaderBlock = loaderBlock,
        )
    }

    return loadedLayer
}

internal suspend fun loadLayerWithErrorCallback(
    defaultErrorMessage: String,
    onError: ((Throwable) -> Unit)?,
    loaderBlock: suspend () -> DataLayer?,
): DataLayer? {
    val result = runCatching { loaderBlock() }
    result.exceptionOrNull()?.let { throwable ->
        if (throwable is CancellationException) {
            currentCoroutineContext().ensureActive()
        }
    }
    val layer = result.getOrNull()
    return if (layer != null) {
        layer
    } else {
        val error = result.exceptionOrNull() ?: IllegalStateException(defaultErrorMessage)
        onError?.invoke(error)
        null
    }
}

internal fun createAndRenderScene(
    map: GoogleMap,
    scene: DataScene,
    iconProvider: IconProvider,
    useAdvancedMarkers: Boolean,
    markerManager: MarkerManager?,
    polygonManager: PolygonManager?,
    polylineManager: PolylineManager?,
    groundOverlayManager: GroundOverlayManager?,
    reattach: () -> Unit,
    rendererFactory: (GoogleMap) -> MapViewRenderer = { targetMap ->
        MapViewRenderer(
            map = targetMap,
            iconProvider = iconProvider,
            markerManager = markerManager,
            polygonManager = polygonManager,
            polylineManager = polylineManager,
            groundOverlayManager = groundOverlayManager,
        )
    },
): MapViewRenderer {
    val renderer = rendererFactory(map).apply {
        this.useAdvancedMarkers = useAdvancedMarkers
    }
    renderSceneWithCachedImages(renderer, scene)
    if (
        markerManager != null ||
        polygonManager != null ||
        polylineManager != null ||
        groundOverlayManager != null
    ) {
        reattach()
    }
    return renderer
}

internal fun renderSceneWithCachedImages(renderer: MapViewRenderer, scene: DataScene) {
    scene.layers.forEach { layer ->
        val images = layer.properties["images"] as? Map<*, *>
        images?.forEach { (key, value) ->
            if (key is String && value is Bitmap) {
                renderer.cacheImageData(key, value)
            }
        }
    }
    renderer.render(scene)
}
