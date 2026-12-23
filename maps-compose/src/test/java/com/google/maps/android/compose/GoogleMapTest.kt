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

package com.google.maps.android.compose

import android.os.Bundle
import android.widget.FrameLayout
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.ReusableContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.MapView
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MapColorScheme
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.circles
import com.google.maps.android.robolectric.clickMarker
import com.google.maps.android.robolectric.createTestMap
import com.google.maps.android.robolectric.markers
import com.google.maps.android.robolectric.truth.GoogleMapSubject.Companion.assertThat
import com.google.maps.android.robolectric.truth.LatLngSubject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

// [START maps_compose_google_map_composable_test]
@RunWith(MapsRobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(MapsComposeExperimentalApi::class)
internal class GoogleMapTest {

    @get:Rule
    internal val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
        createAndroidComposeRule<ComponentActivity>()

    private val sydney: LatLng = LatLng(-33.852, 151.211)

    @Test
    internal fun testGoogleMap_rendersWithMarkersAndCircles() {
        lateinit var cameraState: CameraPositionState
        var underlyingMap: GoogleMap? = null

        composeTestRule.setContent {
            cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(sydney, 11f)
            }
            GoogleMap(
                cameraPositionState = cameraState,
                modifier = Modifier.fillMaxSize(),
            ) {
                MapEffect(Unit) { map ->
                    underlyingMap = map
                }
                Marker(
                    state = rememberUpdatedMarkerState(position = sydney),
                    title = "Sydney Flagship",
                )
                Circle(
                    center = sydney,
                    radius = 1500.0,
                )
            }
        }

        composeTestRule.waitForIdle()

        val map = checkNotNull(underlyingMap)

        // Verify camera position
        LatLngSubject.assertThat(cameraState.position.target)
            .isWithin(1.0)
            .of(sydney)
        assertThat(cameraState.position.zoom).isEqualTo(11f)

        // Verify Marker rendered via MapApplier
        assertThat(map).hasMarkerCount(1)
        assertThat(map).hasMarkerWithTitle("Sydney Flagship")
        val marker = map.markers.first()
        LatLngSubject.assertThat(marker.position)
            .isWithin(1.0)
            .of(sydney)

        // Verify Circle rendered via MapApplier
        assertThat(map).hasCircleCount(1)
        val circle = map.circles.first()
        assertThat(circle.radius).isEqualTo(1500.0)
        LatLngSubject.assertThat(circle.center)
            .isWithin(1.0)
            .of(sydney)
    }

    @Test
    internal fun testGoogleMap_markerClickUpdatesComposeState() {
        var underlyingMap: GoogleMap? = null
        var markerClicked by mutableStateOf(false)

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(sydney, 10f)
            }
            GoogleMap(
                cameraPositionState = cameraState,
                modifier = Modifier.fillMaxSize(),
            ) {
                MapEffect(Unit) { map ->
                    underlyingMap = map
                }
                Marker(
                    state = rememberUpdatedMarkerState(position = sydney),
                    title = "Clickable Marker",
                    onClick = {
                        markerClicked = true
                        true
                    },
                )
            }
        }

        composeTestRule.waitForIdle()

        val map = checkNotNull(underlyingMap)
        val marker = map.markers.first()

        // Simulate user clicking on marker
        map.clickMarker(marker)
        composeTestRule.waitForIdle()

        assertThat(markerClicked).isTrue()
    }

    @Test
    internal fun testGoogleMap_dynamicRecompositionAddsAndRemovesMarker() {
        var underlyingMap: GoogleMap? = null
        var showMarker by mutableStateOf(true)

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(sydney, 10f)
            }
            GoogleMap(
                cameraPositionState = cameraState,
                modifier = Modifier.fillMaxSize(),
            ) {
                MapEffect(Unit) { map ->
                    underlyingMap = map
                }
                if (showMarker) {
                    Marker(
                        state = rememberUpdatedMarkerState(position = sydney),
                        title = "Conditional Marker",
                    )
                }
            }
        }

        composeTestRule.waitForIdle()
        val map = checkNotNull(underlyingMap)
        assertThat(map).hasMarkerCount(1)

        // Mutate Compose state to remove marker
        showMarker = false
        composeTestRule.waitForIdle()

        // Assert that the marker was dynamically removed from the map
        assertThat(map).hasNoMarkers()
    }

    @Test
    internal fun testGoogleMap_customMapViewFactory_preservesBackwardCompatibility() {
        val expectedPosition = CameraPosition.fromLatLngZoom(sydney, 12f)
        var capturedOptions: GoogleMapOptions? = null

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = expectedPosition
            }
            GoogleMap(
                cameraPositionState = cameraState,
                modifier = Modifier.fillMaxSize(),
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }

        composeTestRule.waitForIdle()
        assertThat(capturedOptions).isNotNull()
        assertThat(capturedOptions?.camera).isEqualTo(expectedPosition)
    }

    @Test
    internal fun testGoogleMap_initialCameraOverridesOptionsFactory() {
        val expectedPosition = CameraPosition.fromLatLngZoom(sydney, 12f)
        var capturedOptions: GoogleMapOptions? = null

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = expectedPosition
            }
            GoogleMap(
                cameraPositionState = cameraState,
                googleMapOptionsFactory = {
                    GoogleMapOptions().camera(
                        CameraPosition.fromLatLngZoom(LatLng(35.6762, 139.6503), 5f),
                    )
                },
                mapViewFactory = { context, options ->
                    capturedOptions = options
                    MapView(context, options)
                },
            )
        }

        composeTestRule.waitForIdle()
        assertThat(capturedOptions?.camera).isEqualTo(expectedPosition)
    }

    @Test
    internal fun testGoogleMap_customMapViewDelegateFactory_lifecycleAndMarkerComposable() {
        val expectedPosition = CameraPosition.fromLatLngZoom(sydney, 13f)
        val lifecycleEvents = mutableListOf<String>()
        val fakeGoogleMap = createTestMap()
        var capturedOptions: GoogleMapOptions? = null
        var customDelegate: MapViewDelegate<FrameLayout>? = null

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = expectedPosition
            }
            GoogleMap(
                cameraPositionState = cameraState,
                modifier = Modifier.fillMaxSize(),
                googleMapOptionsFactory = {
                    GoogleMapOptions().camera(
                        CameraPosition.fromLatLngZoom(LatLng(35.6762, 139.6503), 5f),
                    )
                },
                mapViewDelegateFactory = { context, options ->
                    capturedOptions = options
                    object : MapViewDelegate<FrameLayout> {
                        override val mapView: FrameLayout = FrameLayout(context)
                        override fun onCreate(savedInstanceState: Bundle?) {
                            lifecycleEvents.add("onCreate")
                        }
                        override fun onStart() {
                            lifecycleEvents.add("onStart")
                        }
                        override fun onResume() {
                            lifecycleEvents.add("onResume")
                        }
                        override fun onPause() {
                            lifecycleEvents.add("onPause")
                        }
                        override fun onStop() {
                            lifecycleEvents.add("onStop")
                        }
                        override fun onLowMemory() {
                            lifecycleEvents.add("onLowMemory")
                        }
                        override fun onDestroy() {
                            lifecycleEvents.add("onDestroy")
                        }
                        override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                    }.also { customDelegate = it }
                },
            ) {
                Marker(
                    state = rememberUpdatedMarkerState(position = sydney),
                    title = "Delegated Marker",
                )
                MarkerComposable(
                    state = rememberUpdatedMarkerState(position = sydney),
                    title = "Composable Marker",
                ) {
                    Box(modifier = Modifier.size(32.dp).background(Color.Blue))
                }
            }
        }

        composeTestRule.waitForIdle()

        assertThat(customDelegate).isNotNull()
        assertThat(capturedOptions?.camera).isEqualTo(expectedPosition)
        assertThat(lifecycleEvents).containsExactly("onCreate", "onStart", "onResume").inOrder()

        assertThat(fakeGoogleMap).hasMarkerCount(2)
        assertThat(fakeGoogleMap.markers.map { it.title }).containsExactly("Delegated Marker", "Composable Marker")
    }

    @Test
    internal fun testGoogleMap_swappingLocalLifecycleOwnerResubscribesWhileAttached() {
        val lifecycleEvents = mutableListOf<String>()
        val fakeGoogleMap = createTestMap()

        // Create two independent LifecycleOwners to simulate Navigation Compose swapping
        // NavBackStackEntry instances with restoreState = true while MapView stays attached.
        val owner1 = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        val owner2 = object : LifecycleOwner {
            val registry = LifecycleRegistry.createUnsafe(this)
            override val lifecycle: Lifecycle get() = registry
        }
        owner1.registry.currentState = Lifecycle.State.RESUMED
        owner2.registry.currentState = Lifecycle.State.RESUMED

        var currentOwner by mutableStateOf<LifecycleOwner>(owner1)

        composeTestRule.setContent {
            CompositionLocalProvider(LocalLifecycleOwner provides currentOwner) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    mapViewDelegateFactory = { context, _ ->
                        object : MapViewDelegate<FrameLayout> {
                            override val mapView: FrameLayout = FrameLayout(context)
                            override fun onCreate(savedInstanceState: Bundle?) {
                                lifecycleEvents.add("onCreate")
                            }
                            override fun onStart() {
                                lifecycleEvents.add("onStart")
                            }
                            override fun onResume() {
                                lifecycleEvents.add("onResume")
                            }
                            override fun onPause() {
                                lifecycleEvents.add("onPause")
                            }
                            override fun onStop() {
                                lifecycleEvents.add("onStop")
                            }
                            override fun onLowMemory() {
                                lifecycleEvents.add("onLowMemory")
                            }
                            override fun onDestroy() {
                                lifecycleEvents.add("onDestroy")
                            }
                            override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                        }
                    },
                )
            }
        }

        composeTestRule.waitForIdle()
        assertThat(lifecycleEvents).containsExactly("onCreate", "onStart", "onResume").inOrder()

        // Simulate old NavBackStackEntry being destroyed while MapView remains attached.
        owner1.registry.currentState = Lifecycle.State.DESTROYED
        composeTestRule.waitForIdle()
        assertThat(lifecycleEvents).containsExactly(
            "onCreate",
            "onStart",
            "onResume",
            "onPause",
            "onStop",
        ).inOrder()

        // Swap LocalLifecycleOwner to the new RESUMED owner without removing GoogleMap.
        currentOwner = owner2
        composeTestRule.waitForIdle()

        assertThat(lifecycleEvents).containsExactly(
            "onCreate",
            "onStart",
            "onResume",
            "onPause",
            "onStop",
            "onStart",
            "onResume",
        ).inOrder()
        assertThat(lifecycleEvents).doesNotContain("onDestroy")
    }

    @Test
    internal fun testGoogleMap_liteModeDefaultsUnsetColorSchemeToLight() {
        val fakeGoogleMap = createTestMap()
        val capturedOptions = mutableListOf<GoogleMapOptions>()

        composeTestRule.setContent {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                mapColorScheme = ComposeMapColorScheme.DARK,
                mapViewDelegateFactory = { context, options ->
                    capturedOptions.add(options)
                    object : MapViewDelegate<FrameLayout> {
                        override val mapView: FrameLayout = FrameLayout(context)
                        override fun onCreate(savedInstanceState: Bundle?) {}
                        override fun onStart() {}
                        override fun onResume() {}
                        override fun onPause() {}
                        override fun onStop() {}
                        override fun onLowMemory() {}
                        override fun onDestroy() {}
                        override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                    }
                },
            )
        }

        composeTestRule.waitForIdle()

        assertThat(capturedOptions).hasSize(1)
        assertThat(capturedOptions.single().liteMode).isTrue()
        assertThat(capturedOptions.single().mapColorScheme).isEqualTo(MapColorScheme.LIGHT)
        assertThat(fakeGoogleMap.mapColorScheme).isNotEqualTo(MapColorScheme.DARK)
    }

    @Test
    internal fun testGoogleMap_liteModeNullColorSchemeDefaultsToLight() {
        val fakeGoogleMap = createTestMap()
        var capturedOptions: GoogleMapOptions? = null

        composeTestRule.setContent {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                mapColorScheme = null,
                mapViewDelegateFactory = { context, options ->
                    capturedOptions = options
                    object : MapViewDelegate<FrameLayout> {
                        override val mapView: FrameLayout = FrameLayout(context)
                        override fun onCreate(savedInstanceState: Bundle?) {}
                        override fun onStart() {}
                        override fun onResume() {}
                        override fun onPause() {}
                        override fun onStop() {}
                        override fun onLowMemory() {}
                        override fun onDestroy() {}
                        override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                    }
                },
            )
        }

        composeTestRule.waitForIdle()

        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.LIGHT)
    }

    @Test
    internal fun testGoogleMap_liteModePreservesExplicitOptionsColorScheme() {
        val fakeGoogleMap = createTestMap()
        var capturedOptions: GoogleMapOptions? = null

        composeTestRule.setContent {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                googleMapOptionsFactory = {
                    GoogleMapOptions()
                        .liteMode(true)
                        .mapColorScheme(MapColorScheme.DARK)
                },
                mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
                mapViewDelegateFactory = { context, options ->
                    capturedOptions = options
                    object : MapViewDelegate<FrameLayout> {
                        override val mapView: FrameLayout = FrameLayout(context)
                        override fun onCreate(savedInstanceState: Bundle?) {}
                        override fun onStart() {}
                        override fun onResume() {}
                        override fun onPause() {}
                        override fun onStop() {}
                        override fun onLowMemory() {}
                        override fun onDestroy() {}
                        override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                    }
                },
            )
        }

        composeTestRule.waitForIdle()

        assertThat(capturedOptions?.liteMode).isTrue()
        assertThat(capturedOptions?.mapColorScheme).isEqualTo(MapColorScheme.DARK)
    }

    @Test
    internal fun testGoogleMap_liteModeSwappingCameraPositionState_syncsIsLiteMode() {
        val fakeGoogleMap = createTestMap()
        val state1 = CameraPositionState()
        val state2 = CameraPositionState()
        var currentState by mutableStateOf(state1)

        composeTestRule.setContent {
            GoogleMap(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = currentState,
                googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                mapViewDelegateFactory = { context, _ ->
                    object : MapViewDelegate<FrameLayout> {
                        override val mapView: FrameLayout = FrameLayout(context)
                        override fun onCreate(savedInstanceState: Bundle?) {}
                        override fun onStart() {}
                        override fun onResume() {}
                        override fun onPause() {}
                        override fun onStop() {}
                        override fun onLowMemory() {}
                        override fun onDestroy() {}
                        override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                    }
                },
            )
        }

        composeTestRule.waitForIdle()
        assertThat(state1.isLiteMode).isTrue()
        assertThat(state2.isLiteMode).isFalse()

        currentState = state2
        composeTestRule.waitForIdle()

        assertThat(state2.isLiteMode).isTrue()
        assertThat(state1.isLiteMode).isFalse()
    }

    @Test
    internal fun testGoogleMap_liteModeReusedAfterReset_syncsNewCameraPositionState() {
        val fakeGoogleMap = createTestMap()
        val state1 = CameraPositionState()
        val state2 = CameraPositionState()
        var factoryCalls = 0
        var reuseKey by mutableIntStateOf(0)

        composeTestRule.setContent {
            ReusableContent(key = reuseKey) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = if (reuseKey == 0) state1 else state2,
                    googleMapOptionsFactory = { GoogleMapOptions().liteMode(true) },
                    mapViewDelegateFactory = { context, _ ->
                        factoryCalls++
                        object : MapViewDelegate<FrameLayout> {
                            override val mapView: FrameLayout = FrameLayout(context)
                            override fun onCreate(savedInstanceState: Bundle?) {}
                            override fun onStart() {}
                            override fun onResume() {}
                            override fun onPause() {}
                            override fun onStop() {}
                            override fun onLowMemory() {}
                            override fun onDestroy() {}
                            override suspend fun awaitMap(): GoogleMap = fakeGoogleMap
                        }
                    },
                )
            }
        }

        composeTestRule.waitForIdle()
        assertThat(factoryCalls).isEqualTo(1)
        assertThat(state1.isLiteMode).isTrue()

        // Changing ReusableContent key triggers AndroidView.onReset + update with a new
        // CameraPositionState without re-running factory (same reuse path as LazyColumn).
        reuseKey = 1
        composeTestRule.waitForIdle()

        assertThat(factoryCalls).isEqualTo(1)
        assertThat(state2.isLiteMode).isTrue()
        assertThat(state1.isLiteMode).isFalse()
    }
}
// [END maps_compose_google_map_composable_test]
