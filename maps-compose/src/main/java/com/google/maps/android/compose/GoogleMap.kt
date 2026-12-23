// Copyright 2024 Google LLC
//
// Licensed under the Apache License, Version 2.0 (the "License");
// you may not use this file except in compliance with the License.
// You may obtain a copy of the License at
//
//      http://www.apache.org/licenses/LICENSE-2.0
//
// Unless required by applicable law or agreed to in writing, software
// distributed under the License is distributed on an "AS IS" BASIS,
// WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
// See the License for the specific language governing permissions and
// limitations under the License.

package com.google.maps.android.compose

import android.content.ComponentCallbacks2
import android.content.Context
import android.content.res.Configuration
import android.location.Location
import android.os.Bundle
import android.util.Log
import android.view.View
import android.view.ViewGroup
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Composition
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCompositionContext
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.compose.LocalSavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.LocationSource
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapColorScheme
import com.google.android.gms.maps.model.PointOfInterest
import com.google.maps.android.awaitMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

/**
 * A compose container for a [MapView].
 *
 * @param modifier Modifier to be applied to the GoogleMap
 * @param mergeDescendants deactivates the map for accessibility purposes
 * @param focusable whether the map participates in keyboard focus traversal. When true (the
 * default), the map acts as a single focus stop so keyboard users can reach and control it. Set
 * to false to remove the map from focus traversal entirely, e.g. when the map is used as a
 * decorative background behind other focusable content.
 * @param cameraPositionState the [CameraPositionState] to be used to control or observe the map's
 * camera state
 * @param contentDescription the content description for the map used by accessibility services to
 * describe the map. If none is specified, the default is "Google Map".
 * @param googleMapOptionsFactory the block for creating the [GoogleMapOptions] provided when the
 * map is created. Its camera is overridden by [cameraPositionState]'s position; configure the
 * initial camera through [cameraPositionState].
 * @param properties the properties for the map
 * @param locationSource the [LocationSource] to be used to provide location data
 * @param uiSettings the [MapUiSettings] to be used for UI-specific settings on the map
 * @param indoorStateChangeListener listener for indoor building state changes
 * @param onMapClick lambda invoked when the map is clicked
 * @param onMapLoaded lambda invoked when the map is finished loading
 * @param onMyLocationButtonClick lambda invoked when the my location button is clicked
 * @param onMyLocationClick lambda invoked when the my location dot is clicked
 * @param onPOIClick lambda invoked when a POI is clicked
 * @param contentPadding the padding values used to signal that portions of the map around the edges
 * may be obscured. The map will move the Google logo, etc. to avoid overlapping the padding.
 * @param mapColorScheme Defines the color scheme for the Map. Defaults to [ComposeMapColorScheme.FOLLOW_SYSTEM].
 * Not applied to Lite mode maps, which do not support color schemes.
 * @param mapViewFactory factory for creating the [MapView]
 * @param content the content of the map
 */
@OptIn(MapsComposeExperimentalApi::class)
@Composable
public fun GoogleMap(
    modifier: Modifier = Modifier,
    mergeDescendants: Boolean = false,
    focusable: Boolean = true,
    cameraPositionState: CameraPositionState = rememberCameraPositionState(),
    contentDescription: String? = null,
    googleMapOptionsFactory: () -> GoogleMapOptions = { GoogleMapOptions() },
    properties: MapProperties = DefaultMapProperties,
    locationSource: LocationSource? = null,
    uiSettings: MapUiSettings = DefaultMapUiSettings,
    indoorStateChangeListener: IndoorStateChangeListener = DefaultIndoorStateChangeListener,
    onMapClick: ((LatLng) -> Unit)? = null,
    onMapLongClick: ((LatLng) -> Unit)? = null,
    onMapLoaded: (() -> Unit)? = null,
    onMyLocationButtonClick: (() -> Boolean)? = null,
    onMyLocationClick: ((Location) -> Unit)? = null,
    onPOIClick: ((PointOfInterest) -> Unit)? = null,
    contentPadding: PaddingValues = DefaultMapContentPadding,
    mapColorScheme: ComposeMapColorScheme? = ComposeMapColorScheme.FOLLOW_SYSTEM,
    mapViewFactory: (Context, GoogleMapOptions) -> MapView = ::MapView,
    content:
    @Composable @GoogleMapComposable
    () -> Unit = {},
) {
    GoogleMap(
        modifier = modifier,
        mergeDescendants = mergeDescendants,
        focusable = focusable,
        cameraPositionState = cameraPositionState,
        contentDescription = contentDescription,
        googleMapOptionsFactory = googleMapOptionsFactory,
        properties = properties,
        locationSource = locationSource,
        uiSettings = uiSettings,
        indoorStateChangeListener = indoorStateChangeListener,
        onMapClick = onMapClick,
        onMapLongClick = onMapLongClick,
        onMapLoaded = onMapLoaded,
        onMyLocationButtonClick = onMyLocationButtonClick,
        onMyLocationClick = onMyLocationClick,
        onPOIClick = onPOIClick,
        contentPadding = contentPadding,
        mapColorScheme = mapColorScheme,
        mapViewDelegateFactory = { context, options ->
            DefaultMapViewDelegate(mapViewFactory(context, options))
        },
        content = content,
    )
}

/**
 * A compose container for a custom map view hosted via [MapViewDelegate] (for example, the
 * Navigation SDK's `NavigationView`).
 *
 * @param mapViewDelegateFactory factory for creating the [MapViewDelegate] hosting the underlying
 * map view. See [MapViewDelegate] for view-ownership requirements.
 * @param modifier Modifier to be applied to the GoogleMap
 * @param mergeDescendants deactivates the map for accessibility purposes
 * @param focusable whether the map participates in keyboard focus traversal. When true (the
 * default), the map acts as a single focus stop so keyboard users can reach and control it. Set
 * to false to remove the map from focus traversal entirely, e.g. when the map is used as a
 * decorative background behind other focusable content.
 * @param cameraPositionState the [CameraPositionState] to be used to control or observe the map's
 * camera state
 * @param contentDescription the content description for the map used by accessibility services to
 * describe the map. If none is specified, the default is "Google Map".
 * @param googleMapOptionsFactory the block for creating the [GoogleMapOptions] provided when the
 * map is created. Its camera is overridden by [cameraPositionState]'s position; configure the
 * initial camera through [cameraPositionState].
 * @param properties the properties for the map
 * @param locationSource the [LocationSource] to be used to provide location data
 * @param uiSettings the [MapUiSettings] to be used for UI-specific settings on the map
 * @param indoorStateChangeListener listener for indoor building state changes
 * @param onMapClick lambda invoked when the map is clicked
 * @param onMapLongClick lambda invoked when the map is long-clicked
 * @param onMapLoaded lambda invoked when the map is finished loading
 * @param onMyLocationButtonClick lambda invoked when the my location button is clicked
 * @param onMyLocationClick lambda invoked when the my location dot is clicked
 * @param onPOIClick lambda invoked when a POI is clicked
 * @param contentPadding the padding values used to signal that portions of the map around the edges
 * may be obscured. The map will move the Google logo, etc. to avoid overlapping the padding.
 * @param mapColorScheme Defines the color scheme for the Map. Defaults to [ComposeMapColorScheme.FOLLOW_SYSTEM].
 * Not applied to Lite mode maps, which do not support color schemes.
 * @param content the content of the map
 */
@MapsComposeExperimentalApi
@Composable
@JvmName("GoogleMapWithDelegate")
public fun GoogleMap(
    mapViewDelegateFactory: (Context, GoogleMapOptions) -> MapViewDelegate<*>,
    modifier: Modifier = Modifier,
    mergeDescendants: Boolean = false,
    focusable: Boolean = true,
    cameraPositionState: CameraPositionState = rememberCameraPositionState(),
    contentDescription: String? = null,
    googleMapOptionsFactory: () -> GoogleMapOptions = { GoogleMapOptions() },
    properties: MapProperties = DefaultMapProperties,
    locationSource: LocationSource? = null,
    uiSettings: MapUiSettings = DefaultMapUiSettings,
    indoorStateChangeListener: IndoorStateChangeListener = DefaultIndoorStateChangeListener,
    onMapClick: ((LatLng) -> Unit)? = null,
    onMapLongClick: ((LatLng) -> Unit)? = null,
    onMapLoaded: (() -> Unit)? = null,
    onMyLocationButtonClick: (() -> Boolean)? = null,
    onMyLocationClick: ((Location) -> Unit)? = null,
    onPOIClick: ((PointOfInterest) -> Unit)? = null,
    contentPadding: PaddingValues = DefaultMapContentPadding,
    mapColorScheme: ComposeMapColorScheme? = ComposeMapColorScheme.FOLLOW_SYSTEM,
    content:
    @Composable @GoogleMapComposable
    () -> Unit = {},
) {
    // When in preview, early return a Box with the received modifier preserving layout
    if (LocalInspectionMode.current) {
        Box(modifier = modifier)
        return
    }

    // The Maps SDK measures Compose info-window content from its own Handler, asynchronously.
    // If that measure lands after Compose has unparented the MapView (e.g. on LazyColumn
    // recycling), the info window's ComposeView can no longer resolve a ViewTreeLifecycleOwner
    // via its ancestors, since that tag lives on this AndroidView's holder rather than on the
    // MapView itself. Pinning the owners directly onto the MapView keeps them resolvable from
    // its own subtree regardless of where Compose has parented it.
    val lifecycleOwner = LocalLifecycleOwner.current
    val savedStateRegistryOwner = LocalSavedStateRegistryOwner.current

    // rememberUpdatedState and friends are used here to make these values observable to
    // the subcomposition without providing a new content function each recomposition
    val mapClickListeners = remember { MapClickListeners() }.also {
        it.indoorStateChangeListener = indoorStateChangeListener
        it.onMapClick = onMapClick
        it.onMapLongClick = onMapLongClick
        it.onMapLoaded = onMapLoaded
        it.onMyLocationButtonClick = onMyLocationButtonClick
        it.onMyLocationClick = onMyLocationClick
        it.onPOIClick = onPOIClick
    }

    val mapUpdaterState = remember {
        MapUpdaterState(
            mergeDescendants,
            contentDescription,
            cameraPositionState,
            contentPadding,
            locationSource,
            properties,
            uiSettings,
            mapColorScheme?.value,
        )
    }.also {
        it.mergeDescendants = mergeDescendants
        it.contentDescription = contentDescription
        it.cameraPositionState = cameraPositionState
        it.contentPadding = contentPadding
        it.locationSource = locationSource
        it.mapProperties = properties
        it.mapUiSettings = uiSettings
        it.mapColorScheme = mapColorScheme?.value
    }

    val parentComposition = rememberCompositionContext()
    val currentContent by rememberUpdatedState(content)
    val parentCompositionScope = rememberCoroutineScope()

    AndroidView(
        // Make the AndroidView wrapper focusable in Compose so the Compose focus
        // system can target it during tab traversal, unless the caller opted the map
        // out of focus traversal entirely.
        modifier = if (focusable) modifier.focusable() else modifier,
        factory = { context ->
            val baseOptions = googleMapOptionsFactory()
            // Match the camera applied by CameraPositionState.setMap when the map attaches,
            // avoiding a startup jump from a different options camera.
            baseOptions.camera(cameraPositionState.latestPosition)
            val isLiteMode = baseOptions.liteMode == true
            val isColorSchemeUnset =
                baseOptions.mapColorScheme == GoogleMapOptions().mapColorScheme
            // Lite mode does not support color schemes; on play-services-maps 20.1.0+,
            // GoogleMapOptions defaults mapColorScheme to UNKNOWN (-1), which causes
            // pre-M26 Play services (< 254515602) to throw UnsupportedOperationException
            // in MapView.onCreate() unless pinned to LIGHT (0) at init (#1028).
            val options = if (isLiteMode && isColorSchemeUnset && baseOptions.mapColorScheme != MapColorScheme.LIGHT) {
                baseOptions.mapColorScheme(MapColorScheme.LIGHT)
            } else if (!isLiteMode && isColorSchemeUnset && mapColorScheme != null) {
                baseOptions.mapColorScheme(mapColorScheme.value)
            } else {
                baseOptions
            }
            cameraPositionState.isLiteMode = isLiteMode
            val mapViewDelegate = mapViewDelegateFactory(context, options)
            mapViewDelegate.mapView.also { mapView ->
                mapView.applyFocusability(focusable)
                mapView.setViewTreeLifecycleOwner(lifecycleOwner)
                mapView.setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)

                val componentCallbacks = mapViewDelegate.componentCallbacks2()
                context.registerComponentCallbacks(componentCallbacks)

                val lifecycleObserver = MapLifecycleEventObserver(mapViewDelegate)

                // Only register for [lifecycleOwner]'s lifecycle events while MapView is attached
                val onAttachStateListener = MapAttachStateChangeListener(lifecycleObserver)

                mapView.tag = MapTagData(
                    componentCallbacks = componentCallbacks,
                    lifecycleObserver = lifecycleObserver,
                    detachLifecycleObserver = onAttachStateListener::cleanup,
                    onAttachStateChangeListener = onAttachStateListener,
                    isLiteMode = isLiteMode,
                    updateLifecycle = onAttachStateListener::updateLifecycle,
                )

                mapView.addOnAttachStateChangeListener(onAttachStateListener)
            }
        },
        onReset = { mapView ->
            mapView.onReset()
        },
        onRelease = { mapView ->
            mapView.onRelease()
        },
        update = { mapView ->
            mapView.applyFocusability(focusable)
            mapView.setViewTreeLifecycleOwner(lifecycleOwner)
            mapView.setViewTreeSavedStateRegistryOwner(savedStateRegistryOwner)
            val tagData = mapView.tagDataOrNull
            if (tagData != null) {
                if (mapView.isAttachedToWindow) {
                    tagData.updateLifecycle(lifecycleOwner.lifecycle)
                }
                if (tagData.subcompositionJob == null) {
                    tagData.subcompositionJob = parentCompositionScope.launchSubcomposition(
                        mapUpdaterState,
                        parentComposition,
                        tagData.lifecycleObserver.mapView,
                        tagData,
                        mapClickListeners,
                        currentContent,
                    )
                }
            }
        },
    )
}

/**
 * When [focusable] is true, treat the map view as a single focus stop.
 * FOCUS_BEFORE_DESCENDANTS ensures the map container gets focused first, and prevents the
 * keyboard focus from tabbing through all internal map elements (like zoom buttons or the
 * Google logo) by default.
 * When [focusable] is false, remove the map and all of its internal elements from keyboard
 * focus traversal altogether.
 */
private fun ViewGroup.applyFocusability(focusable: Boolean) {
    isFocusable = focusable
    descendantFocusability = if (focusable) {
        ViewGroup.FOCUS_BEFORE_DESCENDANTS
    } else {
        ViewGroup.FOCUS_BLOCK_DESCENDANTS
    }
}

/**
 * Create and apply the [content] compositions to the map +
 * dispose the [Composition] when the parent composable is disposed.
 * */
@OptIn(MapsComposeExperimentalApi::class)
internal fun CoroutineScope.launchSubcomposition(
    mapUpdaterState: MapUpdaterState,
    parentComposition: CompositionContext,
    mapViewDelegate: MapViewDelegate<*>,
    tagData: MapTagData,
    mapClickListeners: MapClickListeners,
    content:
    @Composable @GoogleMapComposable
    () -> Unit,
): Job {
    // Use [CoroutineStart.UNDISPATCHED] to kick off GoogleMap loading immediately
    return launch(
        context = Dispatchers.Main.immediate,
        start = CoroutineStart.UNDISPATCHED,
    ) {
        val map = mapViewDelegate.awaitMap()
        val mapView = mapViewDelegate.mapView
        if (!isActive || mapView.tagDataOrNull !== tagData) {
            return@launch
        }
        val composition = Composition(
            applier = MapApplier(
                map,
                mapView,
                mapClickListeners,
                isLiteMode = tagData.isLiteMode,
            ),
            parent = parentComposition,
        )
        tagData.subcomposition = composition

        try {
            composition.setContent {
                MapUpdater(mapUpdaterState)

                MapClickListenerUpdater()

                CompositionLocalProvider(
                    LocalCameraPositionState provides mapUpdaterState.cameraPositionState,
                    content,
                )
            }
            awaitCancellation()
        } finally {
            if (tagData.subcomposition === composition) {
                tagData.subcomposition = null
            }
            composition.dispose()
        }
    }
}

@Stable
internal class MapUpdaterState(
    mergeDescendants: Boolean,
    contentDescription: String?,
    cameraPositionState: CameraPositionState,
    contentPadding: PaddingValues,
    locationSource: LocationSource?,
    mapProperties: MapProperties,
    mapUiSettings: MapUiSettings,
    mapColorScheme: Int?,
) {
    var mergeDescendants by mutableStateOf(mergeDescendants)
    var contentDescription by mutableStateOf(contentDescription)
    var cameraPositionState by mutableStateOf(cameraPositionState)
    var contentPadding by mutableStateOf(contentPadding)
    var locationSource by mutableStateOf(locationSource)
    var mapProperties by mutableStateOf(mapProperties)
    var mapUiSettings by mutableStateOf(mapUiSettings)
    var mapColorScheme by mutableStateOf(mapColorScheme)
}

private const val TAG = "GoogleMap"

/** Used to store things in the tag which must be retrievable across recompositions */
internal class MapTagData(
    val componentCallbacks: ComponentCallbacks2,
    val lifecycleObserver: MapLifecycleEventObserver,
    val detachLifecycleObserver: () -> Unit,
    val onAttachStateChangeListener: View.OnAttachStateChangeListener,
    val isLiteMode: Boolean,
    val updateLifecycle: (Lifecycle) -> Unit = {},
) {
    var subcompositionJob: Job? = null
    var subcomposition: Composition? = null

    fun disposeSubcomposition() {
        subcompositionJob?.cancel()
        subcompositionJob = null
        subcomposition?.dispose()
        subcomposition = null
    }
}

internal class MapAttachStateChangeListener(private val lifecycleObserver: MapLifecycleEventObserver) :
    View.OnAttachStateChangeListener {
    private var lifecycle: Lifecycle? = null

    override fun onViewAttachedToWindow(mapView: View) {
        val viewTreeLifecycleOwner = mapView.findViewTreeLifecycleOwner()
        if (viewTreeLifecycleOwner == null) {
            val message =
                "ViewTreeLifecycleOwner not found for MapView; cannot observe lifecycle events."
            Log.e(TAG, message)
            error(message)
        }
        updateLifecycle(viewTreeLifecycleOwner.lifecycle)
    }

    override fun onViewDetachedFromWindow(v: View) {
        cleanup()
    }

    /**
     * Rebinds [lifecycleObserver] to [newLifecycle] when the attached [MapView]'s
     * [LifecycleOwner] changes (for example, when Navigation Compose restores state with a new
     * `NavBackStackEntry` while the [MapView] remains attached to the window).
     */
    fun updateLifecycle(newLifecycle: Lifecycle) {
        if (lifecycle === newLifecycle) return
        lifecycle?.removeObserver(lifecycleObserver)
        lifecycle = newLifecycle
        if (!newLifecycle.currentState.isAtLeast(Lifecycle.State.CREATED)) {
            lifecycleObserver.moveToBaseState()
        }
        newLifecycle.addObserver(lifecycleObserver)
    }

    fun cleanup() {
        lifecycle?.removeObserver(lifecycleObserver)
        lifecycle = null
        lifecycleObserver.moveToBaseState()
    }
}

@OptIn(MapsComposeExperimentalApi::class)
internal fun MapViewDelegate<*>.componentCallbacks2(): ComponentCallbacks2 = object : ComponentCallbacks2 {
    override fun onConfigurationChanged(newConfig: Configuration) {}

    @Deprecated(
        "Deprecated in Java",
        ReplaceWith("onTrimMemory(level)"),
    )
    override fun onLowMemory() {
        this@componentCallbacks2.onLowMemory()
    }

    override fun onTrimMemory(level: Int) {
        this@componentCallbacks2.onTrimMemory(level)
    }
}

internal val ViewGroup.tagDataOrNull: MapTagData?
    get() = tag as? MapTagData

internal fun ViewGroup.onReset() {
    tagDataOrNull?.disposeSubcomposition()
}

internal fun ViewGroup.onRelease() {
    val tagData = tagDataOrNull
    tagData?.disposeSubcomposition()
    if (tagData != null) {
        context.unregisterComponentCallbacks(tagData.componentCallbacks)
        removeOnAttachStateChangeListener(tagData.onAttachStateChangeListener)
        tagData.detachLifecycleObserver()
        tagData.lifecycleObserver.moveToDestroyedState()
    }
    setViewTreeLifecycleOwner(null)
    setViewTreeSavedStateRegistryOwner(null)
    removeAllViews()
    tag = null
}

public typealias GoogleMapFactory = @Composable () -> Unit

/**
 * This method provides a factory pattern for GoogleMap. It can typically be used in tests to provide a default Composable
 * of type GoogleMapFactory.
 *
 * @param modifier Any modifier to be applied.
 * @param cameraPositionState The position for the map.
 * @param onMapLoaded Listener for the map loaded.
 * @param content Any content to be added.
 */
@Composable
public fun googleMapFactory(
    modifier: Modifier = Modifier,
    cameraPositionState: CameraPositionState = rememberCameraPositionState(),
    onMapLoaded: () -> Unit = {},
    content: @Composable () -> Unit = {},
): GoogleMapFactory = {
    val uiSettings by remember { mutableStateOf(MapUiSettings(compassEnabled = false)) }
    val mapProperties by remember {
        mutableStateOf(MapProperties(mapType = MapType.NORMAL))
    }

    val mapVisible by remember { mutableStateOf(true) }

    if (mapVisible) {
        GoogleMap(
            modifier = modifier,
            cameraPositionState = cameraPositionState,
            properties = mapProperties,
            uiSettings = uiSettings,
            onMapLoaded = onMapLoaded,
            content = content,
        )
    }
}

/**
 * Delegate interface abstracting map view lifecycle and [GoogleMap] acquisition so that [GoogleMap]
 * can host either a standard [MapView] (via [DefaultMapViewDelegate]) or a custom map view such as
 * the Navigation SDK's `NavigationView`.
 *
 * ### View ownership
 * [GoogleMap] takes ownership of [mapView] for the lifetime of the composable:
 * - Overwrites [mapView]'s untagged [View.getTag] / [View.setTag] with internal state.
 * - Attaches an internal child container to [mapView] for Compose info windows and custom markers.
 * - Calls [ViewGroup.removeAllViews] and clears [View.setTag] (`tag = null`) when released.
 *
 * Custom implementations must not rely on [mapView]'s untagged `tag` property or assume [mapView]
 * retains child views across release.
 *
 * @param T the underlying [ViewGroup] type hosted by this delegate
 */
@MapsComposeExperimentalApi
public interface MapViewDelegate<out T : ViewGroup> {
    /** The underlying [ViewGroup] hosted by this delegate. */
    public val mapView: T

    /** Forwards `onCreate` to the underlying map view. */
    public fun onCreate(savedInstanceState: Bundle?)

    /** Forwards `onStart` to the underlying map view. */
    public fun onStart()

    /** Forwards `onResume` to the underlying map view. */
    public fun onResume()

    /** Forwards `onPause` to the underlying map view. */
    public fun onPause()

    /** Forwards `onStop` to the underlying map view. */
    public fun onStop()

    /** Forwards `onLowMemory` to the underlying map view. */
    public fun onLowMemory()

    /**
     * Forwards `onTrimMemory` to the underlying map view.
     *
     * The default implementation delegates to [onLowMemory] when [level] is at least
     * [ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN], matching standard [MapView] handling.
     */
    public fun onTrimMemory(level: Int) {
        if (level >= ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN) {
            onLowMemory()
        }
    }

    /** Forwards `onDestroy` to the underlying map view. */
    public fun onDestroy()

    /** Suspends until the [GoogleMap] instance is available and returns it. */
    public suspend fun awaitMap(): GoogleMap
}

/**
 * Default [MapViewDelegate] implementation wrapping a standard [MapView].
 *
 * @property mapView the underlying [MapView] instance
 */
@MapsComposeExperimentalApi
public class DefaultMapViewDelegate(override val mapView: MapView) : MapViewDelegate<MapView> {
    override fun onCreate(savedInstanceState: Bundle?): Unit = mapView.onCreate(savedInstanceState)
    override fun onStart(): Unit = mapView.onStart()
    override fun onResume(): Unit = mapView.onResume()
    override fun onPause(): Unit = mapView.onPause()
    override fun onStop(): Unit = mapView.onStop()
    override fun onLowMemory(): Unit = mapView.onLowMemory()
    override fun onDestroy(): Unit = mapView.onDestroy()
    override suspend fun awaitMap(): GoogleMap = mapView.awaitMap()
}

@OptIn(MapsComposeExperimentalApi::class)
internal class MapLifecycleEventObserver(internal val mapView: MapViewDelegate<*>) : LifecycleEventObserver {
    constructor(mapView: MapView) : this(DefaultMapViewDelegate(mapView))

    private var currentLifecycleState: Lifecycle.State = Lifecycle.State.INITIALIZED

    override fun onStateChanged(source: LifecycleOwner, event: Lifecycle.Event) {
        when (event) {
            // [mapView.onDestroy] is only invoked from AndroidView->onRelease.
            Lifecycle.Event.ON_DESTROY -> moveToBaseState()

            else -> moveToLifecycleState(event.targetState)
        }
    }

    /**
     * Move down to [Lifecycle.State.CREATED] but only if [currentLifecycleState] is actually above that.
     * It's theoretically possible that [currentLifecycleState] is still in [Lifecycle.State.INITIALIZED] state.
     * */
    fun moveToBaseState() {
        if (currentLifecycleState > Lifecycle.State.CREATED) {
            moveToLifecycleState(Lifecycle.State.CREATED)
        }
    }

    fun moveToDestroyedState() {
        if (currentLifecycleState > Lifecycle.State.INITIALIZED) {
            moveToLifecycleState(Lifecycle.State.DESTROYED)
        }
    }

    private fun moveToLifecycleState(targetState: Lifecycle.State) {
        // upFrom(DESTROYED) is null. Returning inside moveUp() would spin the loop below.
        if (currentLifecycleState == Lifecycle.State.DESTROYED) return
        while (currentLifecycleState != targetState) {
            when {
                currentLifecycleState < targetState -> moveUp()
                currentLifecycleState > targetState -> moveDown()
            }
        }
    }

    private fun moveDown() {
        val event = Lifecycle.Event.downFrom(currentLifecycleState)
            ?: error("no event down from $currentLifecycleState")
        invokeEvent(event)
    }

    private fun moveUp() {
        val event = Lifecycle.Event.upFrom(currentLifecycleState)
            ?: error("no event up from $currentLifecycleState")
        invokeEvent(event)
    }

    private fun invokeEvent(event: Lifecycle.Event) {
        when (event) {
            Lifecycle.Event.ON_CREATE -> mapView.onCreate(Bundle())
            Lifecycle.Event.ON_START -> mapView.onStart()
            Lifecycle.Event.ON_RESUME -> mapView.onResume()
            Lifecycle.Event.ON_PAUSE -> mapView.onPause()
            Lifecycle.Event.ON_STOP -> mapView.onStop()
            Lifecycle.Event.ON_DESTROY -> mapView.onDestroy()
            else -> error("Unsupported lifecycle event: $event")
        }
        currentLifecycleState = event.targetState
    }
}

/**
 * Enum representing a 1-1 mapping to [com.google.android.gms.maps.model.MapColorScheme].
 *
 * This enum provides equivalent values to facilitate usage with [com.google.maps.android.compose.GoogleMap].
 *
 * @param value The integer value corresponding to each map color scheme.
 */
public enum class ComposeMapColorScheme(public val value: Int) {
    LIGHT(MapColorScheme.LIGHT),
    DARK(MapColorScheme.DARK),
    FOLLOW_SYSTEM(MapColorScheme.FOLLOW_SYSTEM),
}
