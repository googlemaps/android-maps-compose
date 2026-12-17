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

package com.google.maps.android.compose.demo

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReusableContentHost
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.findViewTreeLifecycleOwner
import androidx.savedstate.findViewTreeSavedStateRegistryOwner
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapColorScheme
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.compose.AdvancedMarkerInfoWindow
import com.google.maps.android.compose.AdvancedMarkerInfoWindowContent
import com.google.maps.android.compose.CameraMoveStartedReason
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerInfoWindowComposable
import com.google.maps.android.compose.MarkerInfoWindowContent
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.demo.LatLngSubject.Companion.assertThat
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.runBlocking
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.lang.ref.WeakReference
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.math.abs

class GoogleMapViewTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val startingZoom = 10f
    private val startingPosition = LatLng(1.23, 4.56)
    private lateinit var cameraPositionState: CameraPositionState
    private var mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM

    private fun initMap(content: @Composable () -> Unit = {}) {
        assumeValidApiKey()
        val countDownLatch = CountDownLatch(1)

        val appContext: Context = InstrumentationRegistry.getInstrumentation().targetContext

        composeTestRule.setContent {
            GoogleMapView(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                onMapLoaded = {
                    countDownLatch.countDown()
                },
                mapColorScheme = mapColorScheme,
            ) {
                content.invoke()
            }
        }
        val mapLoaded = countDownLatch.await(MAP_LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        assertThat(mapLoaded).isTrue()
    }

    @Before
    fun setUp() {
        cameraPositionState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(
                startingPosition,
                startingZoom,
            ),
        )
    }

    @Test
    fun testStartingCameraPosition() {
        initMap()
        assertThat(cameraPositionState.position.target).isEqualTo(startingPosition)
    }

    @Test
    fun testInitialCameraPositionIsAppliedToGoogleMapOptions() {
        val expectedPosition = cameraPositionState.position
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                cameraPositionState = cameraPositionState,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }

        assertThat(capturedOptions?.camera).isEqualTo(expectedPosition)
    }

    @Test
    fun testInitialCameraPositionOverridesGoogleMapOptionsFactory() {
        val configuredPosition = LatLng(7.89, 10.11)
        val configuredZoom = 12f
        val expectedPosition = cameraPositionState.position
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                cameraPositionState = cameraPositionState,
                googleMapOptionsFactory = {
                    GoogleMapOptions().camera(
                        CameraPosition.fromLatLngZoom(configuredPosition, configuredZoom),
                    )
                },
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }

        assertThat(capturedOptions?.camera).isEqualTo(expectedPosition)
    }

    @Test
    fun testLoadedCameraPositionOverridesGoogleMapOptionsFactory() {
        assumeValidApiKey()
        val expectedPosition = cameraPositionState.position
        val mapLoaded = CountDownLatch(1)
        var mapView: MapView? = null
        composeTestRule.setContent {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
                googleMapOptionsFactory = {
                    GoogleMapOptions().camera(
                        CameraPosition.fromLatLngZoom(LatLng(7.89, 10.11), 12f),
                    )
                },
                mapViewFactory = { context, options ->
                    MapView(context, options).also { mapView = it }
                },
                onMapLoaded = { mapLoaded.countDown() },
            )
        }
        assertThat(mapLoaded.await(MAP_LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue()

        val cameraChecked = CountDownLatch(1)
        var loadedPosition: CameraPosition? = null
        composeTestRule.runOnIdle {
            checkNotNull(mapView).getMapAsync { map ->
                loadedPosition = map.cameraPosition
                cameraChecked.countDown()
            }
        }
        assertThat(cameraChecked.await(MAP_LOAD_TIMEOUT_SECONDS, TimeUnit.SECONDS)).isTrue()
        val actualPosition = checkNotNull(loadedPosition)
        assertThat(actualPosition.target).isEqualTo(expectedPosition.target)
        assertThat(actualPosition.zoom).isWithin(0.001f).of(expectedPosition.zoom)
        assertThat(actualPosition.tilt).isWithin(0.001f).of(expectedPosition.tilt)
        assertThat(actualPosition.bearing).isWithin(0.001f).of(expectedPosition.bearing)
    }

    @Test
    fun testDefaultColorSchemeIsFollowSystem() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.FOLLOW_SYSTEM)
    }

    @Test
    fun testDefaultColorSchemeWithGoogleMapOptionsFactory() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(false) },
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.FOLLOW_SYSTEM)
    }

    @Test
    fun testRightInitialColorScheme() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.FOLLOW_SYSTEM)
    }

    @Test
    fun testRightColorSchemeAfterChangingIt() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                mapColorScheme = ComposeMapColorScheme.DARK,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.DARK)
    }

    @Test
    fun testColorSchemeInOptionsNotOverwritten() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = {
                    GoogleMapOptions().mapColorScheme(MapColorScheme.DARK)
                },
                mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        // When googleMapOptionsFactory explicitly sets a color scheme (e.g. DARK), it should not be overwritten by mapColorScheme
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.DARK)
    }

    @Test
    fun testLiteModeDoesNotApplyColorSchemeToOptions() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                mapColorScheme = ComposeMapColorScheme.DARK,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(GoogleMapOptions().mapColorScheme)
    }

    @Test
    fun testLiteModeWithTerrainMapTypePreservesOptions() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = {
                    GoogleMapOptions()
                        .liteMode(true)
                        .mapType(GoogleMap.MAP_TYPE_TERRAIN)
                },
                mapColorScheme = ComposeMapColorScheme.DARK,
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapType).isEqualTo(GoogleMap.MAP_TYPE_TERRAIN)
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(GoogleMapOptions().mapColorScheme)
    }

    @Test
    fun testLiteModeDoesNotApplyDefaultColorSchemeToOptions() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(GoogleMapOptions().mapColorScheme)
    }

    @Test
    fun testLiteModePreservesColorSchemeSetInOptions() {
        var capturedOptions: GoogleMapOptions? = null
        composeTestRule.setContent {
            GoogleMap(
                googleMapOptionsFactory = {
                    GoogleMapOptions()
                        .liteMode(true)
                        .mapColorScheme(MapColorScheme.DARK)
                },
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }
        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.DARK)
    }

    @Test
    fun testCameraReportsMoving() {
        initMap()
        assertThat(cameraPositionState.cameraMoveStartedReason).isEqualTo(CameraMoveStartedReason.NO_MOVEMENT_YET)
        zoom(shouldAnimate = true, zoomIn = true) {
            composeTestRule.waitUntil(timeout2) {
                cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.isMoving).isTrue()
            assertThat(
                cameraPositionState.cameraMoveStartedReason,
            ).isEqualTo(CameraMoveStartedReason.DEVELOPER_ANIMATION)
        }
    }

    @Test
    fun testCameraReportsNotMoving() {
        initMap()
        zoom(shouldAnimate = true, zoomIn = true) {
            composeTestRule.waitUntil(timeout2) {
                cameraPositionState.isMoving
            }
            composeTestRule.waitUntil(timeout5) {
                !cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.isMoving).isFalse()
        }
    }

    @Test
    fun testCameraZoomInAnimation() {
        initMap()
        zoom(shouldAnimate = true, zoomIn = true) {
            composeTestRule.waitUntil(timeout2) {
                cameraPositionState.isMoving
            }
            composeTestRule.waitUntil(timeout3) {
                !cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.position.zoom).isWithin(assertRoundingError.toFloat()).of(startingZoom + 1f)
        }
    }

    @Test
    fun testCameraZoomIn() {
        initMap()
        zoom(shouldAnimate = false, zoomIn = true) {
            val expectedZoom = startingZoom + 1f
            // Non-animated camera updates (CameraPositionState.move) execute synchronously via
            // GoogleMap.moveCamera(). The Maps SDK fires OnCameraMoveStartedListener (setting
            // isMoving = true) and OnCameraIdleListener (setting isMoving = false) in rapid succession.
            //
            // Because Compose test polling samples state across frames, polling for the transient
            // `isMoving = true` state is flaky. Instead:
            // 1. We first wait until the zoom transition has actually occurred.
            // 2. We then wait for the camera to settle completely (!isMoving).
            composeTestRule.waitUntil(timeout3) {
                abs(cameraPositionState.position.zoom - expectedZoom) <= assertRoundingError
            }
            assertThat(cameraPositionState.position.zoom).isWithin(assertRoundingError.toFloat()).of(expectedZoom)

            composeTestRule.waitUntil(timeout3) {
                !cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.isMoving).isFalse()
        }
    }

    @Test
    fun testCameraZoomOut() {
        initMap()
        zoom(shouldAnimate = false, zoomIn = false) {
            val expectedZoom = startingZoom - 1f
            // Non-animated camera updates (CameraPositionState.move) execute synchronously via
            // GoogleMap.moveCamera(). The Maps SDK fires OnCameraMoveStartedListener (setting
            // isMoving = true) and OnCameraIdleListener (setting isMoving = false) in rapid succession.
            //
            // Because Compose test polling samples state across frames, polling for the transient
            // `isMoving = true` state is flaky. Instead:
            // 1. We first wait until the zoom transition has actually occurred.
            // 2. We then wait for the camera to settle completely (!isMoving).
            composeTestRule.waitUntil(timeout3) {
                abs(cameraPositionState.position.zoom - expectedZoom) <= assertRoundingError
            }
            assertThat(cameraPositionState.position.zoom).isWithin(assertRoundingError.toFloat()).of(expectedZoom)

            composeTestRule.waitUntil(timeout3) {
                !cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.isMoving).isFalse()
        }
    }

    @Test
    fun testCameraZoomOutAnimation() {
        initMap()
        zoom(shouldAnimate = true, zoomIn = false) {
            composeTestRule.waitUntil(timeout2) {
                cameraPositionState.isMoving
            }
            composeTestRule.waitUntil(timeout3) {
                !cameraPositionState.isMoving
            }
            assertThat(cameraPositionState.position.zoom).isWithin(assertRoundingError.toFloat()).of(startingZoom - 1f)
        }
    }

    @Test
    fun testLatLngInVisibleRegion() {
        initMap()
        composeTestRule.runOnUiThread {
            val projection = cameraPositionState.projection
            assertThat(projection).isNotNull()
            assertThat(
                projection!!.visibleRegion.latLngBounds.contains(startingPosition),
            ).isTrue()
        }
    }

    @Test
    fun testLatLngNotInVisibleRegion() {
        initMap()
        composeTestRule.runOnUiThread {
            val projection = cameraPositionState.projection
            assertThat(projection).isNotNull()
            val latLng = LatLng(23.4, 25.6)
            assertThat(
                projection!!.visibleRegion.latLngBounds.contains(latLng),
            ).isFalse()
        }
    }

    @Test
    fun testCameraZoomLevels() {
        assertThat(cameraPositionState.minZoomLevel).isNull()
        assertThat(cameraPositionState.maxZoomLevel).isNull()

        initMap()

        composeTestRule.runOnUiThread {
            val minZoomLevel = cameraPositionState.minZoomLevel
            val maxZoomLevel = cameraPositionState.maxZoomLevel
            assertThat(minZoomLevel).isNotNull()
            assertThat(maxZoomLevel).isNotNull()
            assertThat(minZoomLevel!!).isAtMost(maxZoomLevel!!)
        }
    }

    @Test(expected = IllegalStateException::class)
    fun testMarkerStateCannotBeReused() {
        initMap {
            val markerState = rememberUpdatedMarkerState()
            Marker(
                state = markerState,
            )
            Marker(
                state = markerState,
            )
        }
    }

    @Test(expected = IllegalStateException::class)
    fun testMarkerStateInsideMarkerComposableCannotBeReused() {
        initMap {
            val markerState = rememberUpdatedMarkerState()
            MarkerComposable(
                keys = arrayOf("marker1"),
                state = markerState,
            ) {
                Box {
                    Text(text = "marker1")
                }
            }
            MarkerComposable(
                keys = arrayOf("marker2"),
                state = markerState,
            ) {
                Box {
                    Text(text = "marker2")
                }
            }
        }
    }

    @Test
    fun testAdvancedMarkerInfoWindowContentDoesNotCrash() {
        // Regression test for https://github.com/googlemaps/android-maps-compose/issues/822:
        // AdvancedMarker didn't expose infoContent/infoWindow customization, even though the
        // underlying implementation already supported it. Custom info window content is
        // rendered to a bitmap by ComposeInfoWindowAdapter (not present in the Compose
        // semantics tree), so this asserts the composable wires up and shows without crashing
        // rather than asserting on-screen content.
        lateinit var markerState: MarkerState

        initMap {
            markerState = rememberUpdatedMarkerState(position = startingPosition)
            AdvancedMarkerInfoWindowContent(state = markerState) {
                Text(text = "custom advanced marker info window")
            }
        }

        composeTestRule.runOnUiThread {
            markerState.showInfoWindow()
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun testAdvancedMarkerInfoWindowDoesNotCrash() {
        // Regression test for https://github.com/googlemaps/android-maps-compose/issues/822:
        // see testAdvancedMarkerInfoWindowContentDoesNotCrash for why this doesn't assert
        // on-screen content.
        lateinit var markerState: MarkerState

        initMap {
            markerState = rememberUpdatedMarkerState(position = startingPosition)
            AdvancedMarkerInfoWindow(state = markerState) {
                Text(text = "custom advanced marker whole info window")
            }
        }

        composeTestRule.runOnUiThread {
            markerState.showInfoWindow()
        }
        composeTestRule.waitForIdle()
    }

    @Test(expected = IllegalStateException::class)
    fun testMarkerStateInsideMarkerInfoWindowComposableCannotBeReused() {
        initMap {
            val markerState = rememberUpdatedMarkerState()
            MarkerInfoWindowComposable(
                keys = arrayOf("marker1"),
                state = markerState,
            ) {
                Box {
                    Text(text = "marker1")
                }
            }
            MarkerInfoWindowComposable(
                keys = arrayOf("marker2"),
                state = markerState,
            ) {
                Box {
                    Text(text = "marker2")
                }
            }
        }
    }

    @Test
    fun testCameraPositionStateMapClears() {
        initMap()
        composeTestRule.onNodeWithTag("mapSettingsButton")
            .performClick()
        composeTestRule.onNodeWithTag("toggleMapVisibility")
            .performClick()
            .performClick()
    }

    @Test
    fun testShowingHidingMapRepeatedlyReleasesMapViews() {
        // Regression test for https://github.com/googlemaps/android-maps-compose/issues/581
        val showMapState = mutableStateOf(true)
        val mapViews = mutableListOf<WeakReference<MapView>>()
        lateinit var markerState: MarkerState

        composeTestRule.setContent {
            markerState = rememberUpdatedMarkerState(position = startingPosition)
            if (showMapState.value) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraPositionState,
                    mapViewFactory = { context, options ->
                        MapView(context, options).also {
                            mapViews.add(WeakReference(it))
                        }
                    },
                ) {
                    MarkerInfoWindowContent(
                        state = markerState,
                        title = "Test",
                    ) {
                        Text("Test Info")
                    }
                }
            }
        }

        // Toggle visibility repeatedly (including rapid cycles before and after map initialization)
        repeat(15) {
            showMapState.value = true
            composeTestRule.waitForIdle()
            Thread.sleep(50)
            showMapState.value = false
            composeTestRule.waitForIdle()
            composeTestRule.runOnUiThread {
                assertThat(cameraPositionState.projection).isNull()
            }
        }

        assertThat(mapViews.size).isAtLeast(15)
        // Deterministically verify every released MapView has cleared its tag, view-tree owners,
        // and internal child view hierarchy without relying on non-deterministic GC timing.
        for (ref in mapViews) {
            val mapView = ref.get()
            if (mapView != null) {
                assertThat(mapView.tag).isNull()
                assertThat(mapView.childCount).isEqualTo(0)
                assertThat(mapView.findViewTreeLifecycleOwner()).isNull()
                assertThat(mapView.findViewTreeSavedStateRegistryOwner()).isNull()
            }
        }
    }

    @Test
    fun testReusableContentHostResetAndReuse() {
        val activeState = mutableStateOf(true)
        lateinit var markerState: MarkerState

        composeTestRule.setContent {
            markerState = rememberUpdatedMarkerState(position = startingPosition)
            ReusableContentHost(active = activeState.value) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraPositionState,
                ) {
                    Marker(
                        state = markerState,
                        title = "Reusable Marker",
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { cameraPositionState.projection != null }
        }

        // Deactivate and reactivate multiple times to exercise AndroidView.onReset -> update
        repeat(3) {
            activeState.value = false
            composeTestRule.waitForIdle()
            composeTestRule.runOnUiThread {
                assertThat(cameraPositionState.projection).isNull()
            }

            activeState.value = true
            composeTestRule.waitForIdle()
            composeTestRule.waitUntil(timeoutMillis = 5_000) {
                composeTestRule.runOnUiThread { cameraPositionState.projection != null }
            }
        }
    }

    @Test
    fun testRememberUpdatedMarkerStateBeUpdate() {
        val testPoint0 = LatLng(0.0, 0.0)
        val testPoint1 = LatLng(37.6281576, -122.4264549)
        val testPoint2 = LatLng(37.500012, 127.0364185)

        val positionState = mutableStateOf(testPoint0)
        lateinit var markerState: MarkerState

        initMap {
            markerState = rememberUpdatedMarkerState(position = positionState.value)
        }

        assertThat(markerState.position).isEqualTo(testPoint0)

        positionState.value = testPoint1
        composeTestRule.waitForIdle()
        assertThat(markerState.position).isEqualTo(testPoint1)

        positionState.value = testPoint2
        composeTestRule.waitForIdle()
        assertThat(markerState.position).isEqualTo(testPoint2)
    }

    private fun zoom(shouldAnimate: Boolean, zoomIn: Boolean, assertionBlock: () -> Unit) {
        composeTestRule.onNodeWithTag("mapSettingsButton")
            .performClick()
        if (!shouldAnimate) {
            composeTestRule.onNodeWithTag("cameraAnimations")
                .assertIsDisplayed()
                .performClick()
        }
        composeTestRule.onNodeWithText(if (zoomIn) "+" else "-")
            .assertIsDisplayed()
            .performClick()

        assertionBlock()
    }
}
