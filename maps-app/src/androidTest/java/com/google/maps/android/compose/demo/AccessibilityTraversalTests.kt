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

package com.google.maps.android.compose.demo

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerInfoWindowContent
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.demo.markerexamples.MyItem
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Walks the whole accessibility tree, like TalkBack does, while a map with every kind of
 * Compose-rendered marker content is scrolled, recomposed, removed and added again (#404).
 */
class AccessibilityTraversalTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var uiAutomation: UiAutomation
    private var mapNodeSeen = false

    private val sydney = LatLng(-33.852, 151.211)

    @Before
    fun setUp() {
        // Connecting a UiAutomation turns accessibility on for the app under test, which makes
        // Compose populate and serve its accessibility tree. Keep other services such as TalkBack.
        uiAutomation = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        // Read every window, so a system dialog that takes focus does not hide the app window.
        uiAutomation.serviceInfo = uiAutomation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
    }

    @Test
    fun traversingAccessibilityTreeWhileMapContentChangesDoesNotCrash() {
        assumeValidApiKey()

        var showMap by mutableStateOf(true)
        var generation by mutableIntStateOf(0)
        var mapReady by mutableStateOf(false)
        val infoWindowMarkerState = MarkerState(position = LatLng(sydney.latitude, sydney.longitude - 0.002))
        val clusterItems = List(6) { index ->
            MyItem(LatLng(sydney.latitude + index * 0.001, sydney.longitude), "Item $index", "Snippet", 0f)
        }

        val scrollState = ScrollState(initial = 0)
        composeTestRule.setContent {
            Column(Modifier.verticalScroll(scrollState)) {
                Text("Above the map", Modifier.height(200.dp))
                if (showMap) {
                    val cameraPositionState = rememberCameraPositionState {
                        position = CameraPosition.fromLatLngZoom(sydney, 14f)
                    }
                    GoogleMap(
                        modifier = Modifier.fillMaxWidth().height(400.dp),
                        cameraPositionState = cameraPositionState,
                        contentDescription = MAP_DESCRIPTION,
                    ) {
                        MapEffect(Unit) { mapReady = true }
                        val markerState = rememberUpdatedMarkerState(position = sydney)
                        Marker(state = markerState, title = "Plain marker $generation", draggable = true)
                        MarkerComposable(
                            generation,
                            state = rememberUpdatedMarkerState(
                                position = LatLng(
                                    sydney.latitude,
                                    sydney.longitude + 0.002,
                                ),
                            ),
                            title = "Composable marker",
                        ) {
                            Box(Modifier.size(24.dp).background(Color.Red)) { Text("$generation") }
                        }
                        MarkerInfoWindowContent(
                            state = infoWindowMarkerState,
                            title = "Info window marker",
                        ) { Text("Info $generation") }
                        Clustering(
                            items = clusterItems,
                            clusterItemContent = { item -> Text(item.title, Modifier.background(Color.White)) },
                        )
                    }
                }
                Text("Below the map", Modifier.height(1_000.dp))
            }
        }

        composeTestRule.waitUntil(TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)) { mapReady }

        var visited = 0
        repeat(ITERATIONS) { iteration ->
            visited += traverseAccessibilityTree()
            when (iteration % 4) {
                0 -> {
                    generation++
                    composeTestRule.runOnUiThread {
                        if (showMap) infoWindowMarkerState.showInfoWindow()
                    }
                }

                1 -> composeTestRule.runOnUiThread { scrollState.dispatchRawDelta(SCROLL_DELTA) }

                2 -> composeTestRule.runOnUiThread { scrollState.dispatchRawDelta(-SCROLL_DELTA) }

                3 -> showMap = !showMap
            }
            composeTestRule.waitForIdle()
            visited += traverseAccessibilityTree()
        }
        assertThat(visited).isGreaterThan(0)
        assertThat(mapNodeSeen).isTrue()
    }

    /** Visits every node of the app's windows, which makes the app build each node's info. */
    private fun traverseAccessibilityTree(): Int {
        val packageName = InstrumentationRegistry.getInstrumentation().targetContext.packageName
        val roots = uiAutomation.windows.mapNotNull { it.root }.filter { it.packageName == packageName }
        var count = 0
        val queue = ArrayDeque(roots)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            count++
            node.refresh()
            if (node.contentDescription == MAP_DESCRIPTION) mapNodeSeen = true
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::add)
            }
        }
        return count
    }

    private companion object {
        const val ITERATIONS = 24
        const val SCROLL_DELTA = 600f
        const val MAP_DESCRIPTION = "Map of Sydney"
    }
}
