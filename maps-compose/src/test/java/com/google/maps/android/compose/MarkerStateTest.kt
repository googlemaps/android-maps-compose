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

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionContext
import androidx.compose.runtime.Recomposer
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.SaverScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.MarkerOptions
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.clickMarker
import com.google.maps.android.robolectric.createTestMapView
import com.google.maps.android.robolectric.getMapBlocking
import com.google.maps.android.robolectric.markers
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import kotlin.coroutines.EmptyCoroutineContext

@RunWith(MapsRobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(MapsComposeExperimentalApi::class)
internal class MarkerStateTest {

    @get:Rule
    internal val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
        createAndroidComposeRule<ComponentActivity>()

    private lateinit var googleMap: GoogleMap
    private lateinit var applier: MapApplier

    private val sydney: LatLng = LatLng(-33.852, 151.211)
    private val perth: LatLng = LatLng(-31.952, 115.857)

    private val allowAllSaverScope = SaverScope { true }

    @Before
    internal fun setUp() {
        val (map, mapApplier) = createMapAndApplier()
        googleMap = map
        applier = mapApplier
    }

    private fun createMapAndApplier(): Pair<GoogleMap, MapApplier> {
        val mapView = createTestMapView()
        val map = mapView.getMapBlocking()
        val mapApplier = MapApplier(map, mapView, MapClickListeners(), isLiteMode = false)
        return map to mapApplier
    }

    private fun createMarkerNode(
        map: GoogleMap = googleMap,
        markerState: MarkerState,
        title: String = "Test Marker",
    ): MarkerNode {
        val marker = checkNotNull(
            map.addMarker(MarkerOptions().position(markerState.position).title(title)),
        )
        val dummyContext: CompositionContext = Recomposer(EmptyCoroutineContext)
        return MarkerNode(
            compositionContext = dummyContext,
            marker = marker,
            markerState = markerState,
            onMarkerClick = { false },
            onInfoWindowClick = {},
            onInfoWindowClose = {},
            onInfoWindowLongClick = {},
            infoWindow = null,
            infoContent = null,
        )
    }

    private fun saveAndRestore(state: MarkerState): MarkerState {
        val saved = with(MarkerState.SaverWithInfoWindow) { allowAllSaverScope.save(state) }
        assertThat(saved).isNotNull()
        return checkNotNull(MarkerState.SaverWithInfoWindow.restore(checkNotNull(saved)))
    }

    @Test
    internal fun saver_preservesLatLngTypedContract() {
        val saver: Saver<MarkerState, LatLng> = MarkerState.Saver
        val originalState = MarkerState(sydney)

        val saved: LatLng? = with(saver) { allowAllSaverScope.save(originalState) }
        assertThat(saved).isEqualTo(sydney)

        val restored = checkNotNull(saver.restore(checkNotNull(saved)))
        assertThat(restored.position).isEqualTo(sydney)
    }

    @Test
    internal fun saverWithInfoWindow_restoresLegacyLatLngSavedState() {
        val restored = checkNotNull(MarkerState.SaverWithInfoWindow.restore(sydney))
        assertThat(restored.position).isEqualTo(sydney)

        val node = createMarkerNode(markerState = restored)
        applier.insertBottomUp(0, node)
        assertThat(node.marker.isInfoWindowShown).isFalse()
    }

    @Test
    internal fun saverWithInfoWindow_returnsNullForInvalidSavedState() {
        assertThat(MarkerState.SaverWithInfoWindow.restore("unexpected")).isNull()
        assertThat(MarkerState.SaverWithInfoWindow.restore(emptyList<Any>())).isNull()
        assertThat(MarkerState.SaverWithInfoWindow.restore(listOf("not-a-latlng", true))).isNull()
    }

    @Test
    internal fun saver_preservesInfoWindowShown_acrossSaveAndRestore() {
        val originalState = MarkerState(sydney)
        val originalNode = createMarkerNode(markerState = originalState)
        applier.insertBottomUp(0, originalNode)

        originalState.showInfoWindow()
        assertThat(originalNode.marker.isInfoWindowShown).isTrue()

        val restoredState = saveAndRestore(originalState)
        assertThat(restoredState.position).isEqualTo(sydney)

        val (newMap, newApplier) = createMapAndApplier()
        val restoredNode = createMarkerNode(map = newMap, markerState = restoredState)
        newApplier.insertBottomUp(0, restoredNode)

        assertThat(restoredNode.marker.isInfoWindowShown).isTrue()
    }

    @Test
    internal fun saver_preservesInfoWindowHidden_acrossSaveAndRestore() {
        val originalState = MarkerState(sydney)
        val originalNode = createMarkerNode(markerState = originalState)
        applier.insertBottomUp(0, originalNode)

        originalState.showInfoWindow()
        originalState.hideInfoWindow()
        assertThat(originalNode.marker.isInfoWindowShown).isFalse()

        val restoredState = saveAndRestore(originalState)
        assertThat(restoredState.position).isEqualTo(sydney)

        val (newMap, newApplier) = createMapAndApplier()
        val restoredNode = createMarkerNode(map = newMap, markerState = restoredState)
        newApplier.insertBottomUp(0, restoredNode)

        assertThat(restoredNode.marker.isInfoWindowShown).isFalse()
    }

    @Test
    internal fun saver_preservesInfoWindowShown_whenOpenedDirectlyOnMarker() {
        val originalState = MarkerState(sydney)
        val originalNode = createMarkerNode(markerState = originalState)
        applier.insertBottomUp(0, originalNode)

        // Simulates user tapping the marker so the Maps SDK opens its info window directly.
        originalNode.marker.showInfoWindow()
        assertThat(originalNode.marker.isInfoWindowShown).isTrue()

        val restoredState = saveAndRestore(originalState)

        val (newMap, newApplier) = createMapAndApplier()
        val restoredNode = createMarkerNode(map = newMap, markerState = restoredState)
        newApplier.insertBottomUp(0, restoredNode)

        assertThat(restoredNode.marker.isInfoWindowShown).isTrue()
    }

    @Test
    internal fun showInfoWindow_beforeAttach_appliesWhenMarkerAttaches() {
        val state = MarkerState(sydney)
        state.showInfoWindow()

        val node = createMarkerNode(markerState = state)
        applier.insertBottomUp(0, node)

        assertThat(node.marker.isInfoWindowShown).isTrue()
    }

    @Test
    internal fun hideInfoWindow_beforeAttach_cancelsPendingShowInfoWindow() {
        val state = MarkerState(sydney)
        state.showInfoWindow()
        state.hideInfoWindow()

        val node = createMarkerNode(markerState = state)
        applier.insertBottomUp(0, node)

        assertThat(node.marker.isInfoWindowShown).isFalse()
    }

    @Test
    internal fun saver_preservesPendingShowInfoWindow_whenSavedBeforeAttach() {
        val originalState = MarkerState(sydney)
        originalState.showInfoWindow()

        val restoredState = saveAndRestore(originalState)

        val node = createMarkerNode(markerState = restoredState)
        applier.insertBottomUp(0, node)

        assertThat(node.marker.isInfoWindowShown).isTrue()
    }

    @Test
    internal fun reattachAfterDetach_doesNotReshowConsumedInfoWindow() {
        val originalState = MarkerState(sydney)
        originalState.showInfoWindow()

        val firstNode = createMarkerNode(markerState = originalState)
        applier.insertBottomUp(0, firstNode)
        assertThat(firstNode.marker.isInfoWindowShown).isTrue()

        applier.remove(0, 1)

        val secondNode = createMarkerNode(markerState = originalState)
        applier.insertBottomUp(0, secondNode)
        assertThat(secondNode.marker.isInfoWindowShown).isFalse()
    }

    @Test
    internal fun multipleMarkers_onlyShownMarkerRestoresInfoWindow() {
        val sydneyState = MarkerState(sydney)
        val perthState = MarkerState(perth)
        val sydneyNode = createMarkerNode(markerState = sydneyState, title = "Sydney")
        val perthNode = createMarkerNode(markerState = perthState, title = "Perth")
        applier.insertBottomUp(0, sydneyNode)
        applier.insertBottomUp(1, perthNode)

        sydneyState.showInfoWindow()
        perthState.showInfoWindow()
        assertThat(sydneyNode.marker.isInfoWindowShown).isFalse()
        assertThat(perthNode.marker.isInfoWindowShown).isTrue()

        val restoredSydneyState = saveAndRestore(sydneyState)
        val restoredPerthState = saveAndRestore(perthState)

        val (newMap, newApplier) = createMapAndApplier()
        val restoredSydneyNode = createMarkerNode(map = newMap, markerState = restoredSydneyState, title = "Sydney")
        val restoredPerthNode = createMarkerNode(map = newMap, markerState = restoredPerthState, title = "Perth")
        newApplier.insertBottomUp(0, restoredSydneyNode)
        newApplier.insertBottomUp(1, restoredPerthNode)

        assertThat(restoredSydneyNode.marker.isInfoWindowShown).isFalse()
        assertThat(restoredPerthNode.marker.isInfoWindowShown).isTrue()
    }

    @Test
    internal fun stateRestoration_preservesDefaultMarkerInfoWindowAcrossConfigChange() {
        val restorationTester = StateRestorationTester(composeTestRule)
        var currentMap: GoogleMap? = null

        restorationTester.setContent {
            val markerState = rememberSaveable(saver = MarkerState.SaverWithInfoWindow) {
                MarkerState(sydney)
            }
            GoogleMap(modifier = Modifier.fillMaxSize()) {
                MapEffect(Unit) { map ->
                    currentMap = map
                }
                Marker(
                    state = markerState,
                    title = "Sydney",
                )
            }
        }
        composeTestRule.waitForIdle()

        val mapBefore = checkNotNull(currentMap)
        mapBefore.clickMarker("Sydney")
        assertThat(mapBefore.markers.single().isInfoWindowShown).isTrue()

        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        val mapAfter = checkNotNull(currentMap)
        assertThat(mapAfter).isNotSameInstanceAs(mapBefore)
        assertThat(mapAfter.markers.single().isInfoWindowShown).isTrue()
    }

    @Test
    internal fun stateRestoration_preservesCustomMarkerInfoWindowContentAcrossConfigChange() {
        val restorationTester = StateRestorationTester(composeTestRule)
        var currentMap: GoogleMap? = null

        restorationTester.setContent {
            val markerState = rememberSaveable(saver = MarkerState.SaverWithInfoWindow) {
                MarkerState(sydney)
            }
            GoogleMap(modifier = Modifier.fillMaxSize()) {
                MapEffect(Unit) { map ->
                    currentMap = map
                }
                MarkerInfoWindowContent(
                    state = markerState,
                    title = "Sydney Custom",
                ) {
                    Box(modifier = Modifier.size(40.dp))
                }
            }
        }
        composeTestRule.waitForIdle()

        val mapBefore = checkNotNull(currentMap)
        mapBefore.clickMarker("Sydney Custom")
        assertThat(mapBefore.markers.single().isInfoWindowShown).isTrue()

        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        val mapAfter = checkNotNull(currentMap)
        assertThat(mapAfter).isNotSameInstanceAs(mapBefore)
        assertThat(mapAfter.markers.single().isInfoWindowShown).isTrue()
    }

    @Test
    internal fun stateRestoration_markerStateInsideGoogleMap_preservesInfoWindow() {
        val restorationTester = StateRestorationTester(composeTestRule)
        var currentMap: GoogleMap? = null

        restorationTester.setContent {
            GoogleMap(modifier = Modifier.fillMaxSize()) {
                MapEffect(Unit) { map ->
                    currentMap = map
                }
                val markerState = rememberSaveable(saver = MarkerState.SaverWithInfoWindow) {
                    MarkerState(sydney)
                }
                Marker(
                    state = markerState,
                    title = "Sydney Inside",
                )
            }
        }
        composeTestRule.waitForIdle()

        val mapBefore = checkNotNull(currentMap)
        mapBefore.clickMarker("Sydney Inside")
        assertThat(mapBefore.markers.single().isInfoWindowShown).isTrue()

        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        val mapAfter = checkNotNull(currentMap)
        assertThat(mapAfter).isNotSameInstanceAs(mapBefore)
        assertThat(mapAfter.markers.single().isInfoWindowShown).isTrue()
    }

    @Test
    @Suppress("DEPRECATION")
    internal fun stateRestoration_rememberMarkerState_preservesInfoWindowAcrossConfigChange() {
        val restorationTester = StateRestorationTester(composeTestRule)
        var currentMap: GoogleMap? = null

        restorationTester.setContent {
            val markerState = rememberMarkerState(key = "sydney", position = sydney)
            GoogleMap(modifier = Modifier.fillMaxSize()) {
                MapEffect(Unit) { map ->
                    currentMap = map
                }
                Marker(
                    state = markerState,
                    title = "Sydney Legacy",
                )
            }
        }
        composeTestRule.waitForIdle()

        val mapBefore = checkNotNull(currentMap)
        mapBefore.clickMarker("Sydney Legacy")
        assertThat(mapBefore.markers.single().isInfoWindowShown).isTrue()

        restorationTester.emulateSavedInstanceStateRestore()
        composeTestRule.waitForIdle()

        val mapAfter = checkNotNull(currentMap)
        assertThat(mapAfter).isNotSameInstanceAs(mapBefore)
        assertThat(mapAfter.markers.single().isInfoWindowShown).isTrue()
    }
}
