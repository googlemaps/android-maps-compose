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

package com.google.maps.android.compose.clustering

import android.graphics.Bitmap
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.clustering.Cluster
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.clustering.ClusterManager
import com.google.maps.android.clustering.view.ClusterRenderer
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapEffect
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.markers
import com.google.maps.android.robolectric.truth.GoogleMapSubject.Companion.assertThat
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

// [START maps_compose_utils_clustering_test]
@RunWith(MapsRobolectricTestRunner::class)
@Config(sdk = [34])
@OptIn(MapsComposeExperimentalApi::class)
internal class ClusteringTest {

    @get:Rule
    internal val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
        createAndroidComposeRule<ComponentActivity>()

    private data class SampleClusterItem(
        override val position: LatLng,
        override val title: String? = null,
        override val snippet: String? = null,
        override val zIndex: Float? = null,
    ) : ClusterItem

    @Test
    internal fun testClusteringMarkerProperties_updatesCompositionLocal() {
        val properties = ClusteringMarkerProperties()
        assertThat(properties.anchor).isNull()
        assertThat(properties.zIndex).isNull()
        assertThat(properties.rotation).isNull()

        composeTestRule.setContent {
            CompositionLocalProvider(LocalClusteringMarkerProperties provides properties) {
                ClusteringMarkerProperties(
                    anchor = Offset(0.5f, 0.5f),
                    zIndex = 3.0f,
                    rotation = 45f,
                )
            }
        }
        composeTestRule.waitForIdle()

        assertThat(properties.anchor).isEqualTo(Offset(0.5f, 0.5f))
        assertThat(properties.zIndex).isEqualTo(3.0f)
        assertThat(properties.rotation).isEqualTo(45f)
    }

    @Test
    internal fun testClustering_defaultRenderer_rendersItemsAndClusters() {
        var underlyingMap: GoogleMap? = null
        var managerFromCallback: ClusterManager<SampleClusterItem>? = null
        val sfClusterItems = listOf(
            SampleClusterItem(LatLng(37.7749, -122.4194), "SF 1"),
            SampleClusterItem(LatLng(37.7750, -122.4195), "SF 2"),
            SampleClusterItem(LatLng(37.7751, -122.4196), "SF 3"),
            SampleClusterItem(LatLng(37.7752, -122.4197), "SF 4"),
        )
        val nycItem = SampleClusterItem(LatLng(40.7128, -74.0060), "NYC")
        val items = sfClusterItems + nycItem

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(LatLng(39.0, -98.0), 4f)
            }
            GoogleMap(
                cameraPositionState = cameraState,
            ) {
                MapEffect(Unit) { map ->
                    underlyingMap = map
                }
                Clustering(
                    items = items,
                    onClusterManager = { manager ->
                        managerFromCallback = manager
                    },
                )
            }
        }

        composeTestRule.waitForIdle()

        // ClusterManager clusters on a background dispatcher and DefaultClusterRenderer delivers
        // markers onto GoogleMap via the main looper. Idle the looper until both the 4-item SF
        // cluster marker and the unclustered NYC marker are rendered on the map.
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            shadowOf(Looper.getMainLooper()).idle()
            managerFromCallback?.algorithm?.items?.size == items.size &&
                (underlyingMap?.markers?.size ?: 0) >= 2
        }

        val map = checkNotNull(underlyingMap)
        val manager = checkNotNull(managerFromCallback)
        assertThat(manager.algorithm.items).containsExactlyElementsIn(items)
        // 4 nearby SF items collapse into 1 cluster marker + 1 unclustered NYC item marker.
        assertThat(map).hasMarkerCount(2)
        assertThat(map).hasMarkerWithTitle("NYC")
    }

    @Test
    internal fun testClustering_withCustomComposeContent() {
        var underlyingMap: GoogleMap? = null
        val renderedClusters = mutableListOf<Cluster<SampleClusterItem>>()
        val renderedItems = mutableListOf<SampleClusterItem>()
        val decoratedItems = mutableListOf<SampleClusterItem>()
        val sfClusterItems = listOf(
            SampleClusterItem(LatLng(37.7749, -122.4194), "SF 1"),
            SampleClusterItem(LatLng(37.7750, -122.4195), "SF 2"),
            SampleClusterItem(LatLng(37.7751, -122.4196), "SF 3"),
            SampleClusterItem(LatLng(37.7752, -122.4197), "SF 4"),
        )
        val nycItem = SampleClusterItem(LatLng(40.7128, -74.0060), "NYC")
        val items = sfClusterItems + nycItem

        composeTestRule.setContent {
            val cameraState = rememberCameraPositionState {
                position = CameraPosition.fromLatLngZoom(LatLng(39.0, -98.0), 4f)
            }
            GoogleMap(
                cameraPositionState = cameraState,
            ) {
                MapEffect(Unit) { map ->
                    underlyingMap = map
                }
                Clustering(
                    items = items,
                    clusterContent = { cluster ->
                        renderedClusters.add(cluster)
                        ClusteringMarkerProperties(rotation = 10f)
                    },
                    clusterItemContent = { item ->
                        renderedItems.add(item)
                        ClusteringMarkerProperties(rotation = 20f)
                    },
                    clusterItemDecoration = { item ->
                        decoratedItems.add(item)
                    },
                )
            }
        }

        composeTestRule.waitForIdle()
        // ClusterManager computes clusters on a background dispatcher and hands them to the
        // renderer through Dispatchers.Main. Under Robolectric's paused looper that hand-off only
        // runs when the main looper is idled, which waitUntil does not do on its own.
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            shadowOf(Looper.getMainLooper()).idle()
            renderedClusters.isNotEmpty() &&
                renderedItems.isNotEmpty() &&
                decoratedItems.isNotEmpty() &&
                (underlyingMap?.markers?.size ?: 0) >= 2
        }

        val map = checkNotNull(underlyingMap)
        assertThat(renderedClusters.map { it.size }).contains(4)
        assertThat(renderedItems).contains(nycItem)
        assertThat(decoratedItems).contains(nycItem)
        assertThat(map).hasMarkerCount(2)
        assertThat(map.markers.map { it.rotation }).containsExactly(10f, 20f)
    }

    @Test
    internal fun testClustering_drawsFirstClusterAtItsContentSize() {
        val bitmaps = mutableListOf<Bitmap>()
        val items = List(5) { index -> SampleClusterItem(LatLng(37.7749, -122.4194), "SF $index") }

        mockkStatic(BitmapDescriptorFactory::class)
        try {
            every { BitmapDescriptorFactory.fromBitmap(capture(bitmaps)) } answers { callOriginal() }

            composeTestRule.setContent {
                GoogleMap(modifier = Modifier.fillMaxSize()) {
                    Clustering(
                        items = items,
                        clusterContent = { Box(modifier = Modifier.size(48.dp)) },
                    )
                }
            }

            composeTestRule.waitForIdle()
            composeTestRule.waitUntil(timeoutMillis = 5000) {
                shadowOf(Looper.getMainLooper()).idle()
                bitmaps.isNotEmpty()
            }
        } finally {
            unmockkStatic(BitmapDescriptorFactory::class)
        }

        val contentSize = with(composeTestRule.density) { 48.dp.roundToPx() }
        assertThat(bitmaps.first().width).isEqualTo(contentSize)
        assertThat(bitmaps.first().height).isEqualTo(contentSize)
    }

    @Test
    internal fun testClustering_dynamicItemUpdates() {
        var itemsState by mutableStateOf(
            listOf(SampleClusterItem(LatLng(10.0, 10.0), "Initial")),
        )
        var clusterManager: ClusterManager<SampleClusterItem>? = null

        composeTestRule.setContent {
            GoogleMap {
                Clustering(
                    items = itemsState,
                    onClusterManager = { clusterManager = it },
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            clusterManager?.algorithm?.items?.size == 1
        }
        val manager = checkNotNull(clusterManager)
        assertThat(manager.algorithm.items).hasSize(1)

        // Update items list
        val updatedItems = listOf(
            SampleClusterItem(LatLng(20.0, 20.0), "Updated 1"),
            SampleClusterItem(LatLng(20.1, 20.1), "Updated 2"),
        )
        itemsState = updatedItems
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5000) {
            manager.algorithm.items.size == 2
        }
        assertThat(manager.algorithm.items).containsExactlyElementsIn(updatedItems)
    }

    @Test
    internal fun testRememberClusterManagerAndRenderer_nonNullWhenMapReady() {
        var rememberedManager: ClusterManager<SampleClusterItem>? = null
        var rememberedRenderer: ClusterRenderer<SampleClusterItem>? = null

        composeTestRule.setContent {
            GoogleMap {
                val manager = rememberClusterManager<SampleClusterItem>()
                val renderer = rememberClusterRenderer(manager)
                rememberedManager = manager
                rememberedRenderer = renderer
            }
        }

        composeTestRule.waitForIdle()

        assertThat(rememberedManager).isNotNull()
        assertThat(rememberedRenderer).isNotNull()
    }
}
// [END maps_compose_utils_clustering_test]
