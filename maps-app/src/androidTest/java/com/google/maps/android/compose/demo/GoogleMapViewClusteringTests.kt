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

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.unit.dp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.clustering.Cluster
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.clustering.ClusterManager
import com.google.maps.android.collections.MarkerManager
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.MarkerInfoWindowComposable
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.clustering.ClusteringMarkerProperties
import com.google.maps.android.compose.demo.markerexamples.MyItem
import com.google.maps.android.compose.rememberComposeBitmapDescriptor
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit

class GoogleMapViewClusteringTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val startingPosition = LatLng(1.23, 4.56)
    private lateinit var cameraPositionState: CameraPositionState

    @Before
    fun setUp() {
        cameraPositionState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(startingPosition, 12f),
        )
    }

    private fun initMapAndGetMarker(
        clusterManagerHolder: Array<ClusterManager<MyItem>?>,
        markerCollection: (ClusterManager<MyItem>) -> MarkerManager.Collection = { it.markerCollection },
        content: @Composable () -> Unit,
    ): Marker {
        assumeValidApiKey()

        composeTestRule.setContent {
            GoogleMapView(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
            ) {
                content()
            }
        }

        // Wait for the clustered marker itself rather than for onMapLoaded. Markers are added once
        // the map is ready, while onMapLoaded also waits for every tile to render, which can take
        // longer than the timeout on a slow CI emulator and made these tests flaky.
        val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                val cm = clusterManagerHolder[0]
                cm != null && markerCollection(cm).getMarkers().isNotEmpty()
            }
        }

        return composeTestRule.runOnUiThread {
            markerCollection(checkNotNull(clusterManagerHolder[0])).getMarkers().first()
        }
    }

    private fun initMapAndGetClusterMarker(
        clusterManagerHolder: Array<ClusterManager<MyItem>?>,
        content: @Composable () -> Unit,
    ): Marker = initMapAndGetMarker(clusterManagerHolder, { it.clusterMarkerCollection }, content)

    private fun itemsThatCluster(): List<MyItem> = List(5) { index ->
        MyItem(startingPosition, "Item $index", "Snippet", 0f)
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusteringParametersRotationUpdatesMarker() {
        val rotationState = mutableFloatStateOf(45f)
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = listOf(MyItem(startingPosition, "Item", "Snippet", 0f))

        val marker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterItemContentRotation = rotationState.floatValue,
                clusterItemContentAnchor = Offset(0.5f, 0.5f),
                clusterItemContent = {
                    Surface(modifier = Modifier.size(20.dp)) {
                        Text("X")
                    }
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread {
            assertThat(marker.rotation).isEqualTo(45f)
        }

        rotationState.floatValue = 180f
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { marker.rotation == 180f }
        }

        composeTestRule.runOnUiThread {
            assertThat(marker.rotation).isEqualTo(180f)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusteringMarkerPropertiesRotationUpdatesMarker() {
        val rotationState = mutableFloatStateOf(45f)
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = listOf(MyItem(startingPosition, "Item", "Snippet", 0f))

        val marker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterItemContentAnchor = Offset(0.5f, 0.5f),
                clusterItemContent = {
                    ClusteringMarkerProperties(
                        rotation = rotationState.floatValue,
                        anchor = Offset(0.5f, 0.5f),
                    )
                    Surface(modifier = Modifier.size(20.dp)) {
                        Text("X")
                    }
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread {
            assertThat(marker.rotation).isEqualTo(45f)
        }

        rotationState.floatValue = 180f
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { marker.rotation == 180f }
        }

        composeTestRule.runOnUiThread {
            assertThat(marker.rotation).isEqualTo(180f)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testKeyedClusteringAppliesAdditionsRemovalsAndUpdates() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val firstItem = MyItem(startingPosition, "first", "Snippet", 0f)
        val items = mutableStateOf(listOf(firstItem))

        composeTestRule.setContent {
            GoogleMapView(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
            ) {
                Clustering(
                    items = items.value,
                    key = MyItem::title,
                    onClusterManager = { clusterManagerHolder[0] = it },
                )
            }
        }

        val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                clusterManagerHolder[0]?.algorithm?.items?.size == 1
            }
        }

        val updatedPosition = LatLng(2.34, 5.67)
        val addedItem = MyItem(LatLng(3.45, 6.78), "added", "Snippet", 0f)
        items.value = listOf(firstItem.copy(position = updatedPosition), addedItem)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                val currentItems = clusterManagerHolder[0]?.algorithm?.items.orEmpty()
                currentItems.size == 2 &&
                    currentItems.any { it.title == "first" && it.position == updatedPosition } &&
                    currentItems.any { it.title == "added" }
            }
        }

        items.value = listOf(addedItem)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                val currentItems = clusterManagerHolder[0]?.algorithm?.items.orEmpty()
                currentItems.size == 1 && currentItems.single().title == "added"
            }
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testKeyedClusteringLeavesUnchangedItemsAlone() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val initialItem = MyItem(startingPosition, "same", "Snippet", 0f)
        val items = mutableStateOf(listOf(initialItem))

        composeTestRule.setContent {
            GoogleMapView(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
            ) {
                Clustering(
                    items = items.value,
                    key = MyItem::title,
                    onClusterManager = { clusterManagerHolder[0] = it },
                )
            }
        }

        val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
        // The renderer adds markers asynchronously after the algorithm has the item, so wait for
        // the marker itself before reading it.
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                val cm = clusterManagerHolder[0]
                cm != null && cm.algorithm.items.size == 1 && cm.markerCollection.getMarkers().size == 1
            }
        }
        val marker = composeTestRule.runOnUiThread {
            clusterManagerHolder[0]!!.markerCollection.getMarkers().single()
        }

        items.value = listOf(initialItem.copy())
        composeTestRule.waitForIdle()

        composeTestRule.runOnUiThread {
            assertThat(clusterManagerHolder[0]?.algorithm?.items).containsExactly(initialItem)
            assertThat(clusterManagerHolder[0]?.markerCollection?.getMarkers()).contains(marker)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testUnkeyedClusteringStillUpdatesItemsByEquality() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val initialItem = MyItem(startingPosition, "first", "Snippet", 0f)
        val items = mutableStateOf(listOf(initialItem))

        composeTestRule.setContent {
            GoogleMapView(
                modifier = Modifier.fillMaxSize(),
                cameraPositionState = cameraPositionState,
            ) {
                Clustering(
                    items = items.value,
                    onClusterManager = { clusterManagerHolder[0] = it },
                )
            }
        }

        val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                clusterManagerHolder[0]?.algorithm?.items?.size == 1
            }
        }

        val updatedItem = initialItem.copy(position = LatLng(2.34, 5.67))
        val addedItem = MyItem(LatLng(3.45, 6.78), "added", "Snippet", 0f)
        items.value = listOf(updatedItem, addedItem)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                val currentItems = clusterManagerHolder[0]?.algorithm?.items.orEmpty()
                currentItems.size == 2 &&
                    currentItems.any { it.title == "first" && it.position == updatedItem.position } &&
                    currentItems.any { it.title == "added" }
            }
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterItemContentUsingRememberComposeBitmapDescriptorDoesNotCrash() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = listOf(MyItem(startingPosition, "Item", "Snippet", 0f))

        // Regression test for https://github.com/googlemaps/android-maps-compose/issues/694:
        // rememberComposeBitmapDescriptor used to throw "measured to have a width or height of
        // zero" when called from content composed inside Clustering's clusterItemContent,
        // because its parent (InvalidatingComposeView) hadn't been through an Android layout
        // pass yet at that point.
        val marker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterItemContent = {
                    rememberComposeBitmapDescriptor {
                        Surface(modifier = Modifier.size(20.dp)) {
                            Text("X")
                        }
                    }
                    Surface(modifier = Modifier.size(20.dp)) {
                        Text("X")
                    }
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread {
            assertThat(marker.isVisible).isTrue()
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterItemMarkerDrawsItemsWithMarkerComposable() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = listOf(MyItem(startingPosition, "Item", "Snippet", 0f))
        val composedItems = mutableListOf<MyItem>()
        var markerState: MarkerState? = null
        var composedMarker: Marker? = null

        // Marker and MarkerComposable used to throw "Invalid applier" in clusterItemContent
        // (#310, #409). clusterItemMarker composes them as map content instead.
        // MarkerInfoWindowComposable draws its icon from composable content like
        // MarkerComposable, and its info window content gets the marker it draws.
        val rendererMarker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterItemMarker = { item ->
                    composedItems.add(item)
                    val state = rememberUpdatedMarkerState(item.position)
                    markerState = state
                    MarkerInfoWindowComposable(
                        state = state,
                        title = "Composed ${item.title}",
                        infoContent = { marker ->
                            composedMarker = marker
                            Text(marker.title.orEmpty())
                        },
                    ) {
                        Surface(modifier = Modifier.size(20.dp)) {
                            Text("X")
                        }
                    }
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { composedItems.isNotEmpty() && markerState != null }
        }
        composeTestRule.runOnUiThread {
            // The renderer keeps a hidden marker for the item, which the composed marker replaces.
            assertThat(rendererMarker.isVisible).isFalse()
            assertThat(composedItems).contains(items.single())
        }

        // Showing the info window renders its content with the marker that the composable drew
        // on the map, which proves that this marker exists.
        val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
        composeTestRule.waitUntil(timeoutMillis = timeoutMillis) {
            composeTestRule.runOnUiThread {
                checkNotNull(markerState).showInfoWindow()
                composedMarker != null
            }
        }

        composeTestRule.runOnUiThread {
            val marker = checkNotNull(composedMarker)
            assertThat(marker).isNotEqualTo(rendererMarker)
            assertThat(marker.isVisible).isTrue()
            assertThat(marker.isInfoWindowShown).isTrue()
            assertThat(marker.title).isEqualTo("Composed Item")
            assertThat(marker.position.latitude).isWithin(1e-6).of(startingPosition.latitude)
            assertThat(marker.position.longitude).isWithin(1e-6).of(startingPosition.longitude)
        }
    }

    /**
     * Inspects non-null String fields on [MarkerOptions] to extract contentDescription
     * dynamically without hardcoding obfuscated Play services field names.
     */
    private fun MarkerOptions.findCustomContentDescription(): String? {
        for (field in MarkerOptions::class.java.declaredFields) {
            if (field.type == String::class.java) {
                field.isAccessible = true
                val value = field.get(this) as? String
                if (value != null && value != this.title && value != this.snippet) {
                    return value
                }
            }
        }
        return null
    }

    private fun MarkerOptions.countStringFieldOccurrences(target: String): Int {
        var count = 0
        for (field in MarkerOptions::class.java.declaredFields) {
            if (field.type == String::class.java) {
                field.isAccessible = true
                if (field.get(this) == target) {
                    count++
                }
            }
        }
        return count
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusteringPropagatesItemTitleToMarkerContentDescription() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = listOf(MyItem(startingPosition, "Store Location 42", "Snippet", 0f))

        initMapAndGetMarker(clusterManagerHolder) {
            Clustering<MyItem>(
                items = items,
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread {
            val cm = clusterManagerHolder[0]!!
            val renderer = cm.renderer
            val method = renderer.javaClass.methods.firstOrNull {
                it.name == "onBeforeClusterItemRendered" && it.parameterTypes.size == 2
            } ?: renderer.javaClass.getDeclaredMethod(
                "onBeforeClusterItemRendered",
                ClusterItem::class.java,
                MarkerOptions::class.java,
            ).apply { isAccessible = true }

            val markerOptions = MarkerOptions()
            method.invoke(renderer, items.first(), markerOptions)

            // When no custom description is supplied, fallback to item.title is populated on MarkerOptions.
            // Both title and contentDescription fields hold "Store Location 42" (count == 2),
            // whereas before the fix contentDescription remained null (count == 1).
            assertThat(markerOptions.countStringFieldOccurrences("Store Location 42")).isEqualTo(2)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusteringMarkerPropertiesCustomContentDescription() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        // Item title is deliberately distinct from the custom contentDescription
        val items = listOf(MyItem(startingPosition, "Store Location 42", "Snippet", 0f))

        initMapAndGetMarker(clusterManagerHolder) {
            Clustering<MyItem>(
                items = items,
                clusterItemContent = {
                    ClusteringMarkerProperties(
                        contentDescription = "Custom Accessibility Pin Description",
                    )
                    Surface(modifier = Modifier.size(20.dp)) {
                        Text("X")
                    }
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread {
            val cm = clusterManagerHolder[0]!!
            val renderer = cm.renderer
            val method = renderer.javaClass.methods.firstOrNull {
                it.name == "onBeforeClusterItemRendered" && it.parameterTypes.size == 2
            } ?: renderer.javaClass.getDeclaredMethod(
                "onBeforeClusterItemRendered",
                ClusterItem::class.java,
                MarkerOptions::class.java,
            ).apply { isAccessible = true }

            val markerOptions = MarkerOptions()
            method.invoke(renderer, items.first(), markerOptions)

            assertThat(markerOptions.findCustomContentDescription()).isEqualTo("Custom Accessibility Pin Description")
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterInfoWindowClicksReachTheirListeners() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = itemsThatCluster()
        val clickedClusters = mutableListOf<Cluster<MyItem>>()
        val longClickedClusters = mutableListOf<Cluster<MyItem>>()

        val clusterMarker = initMapAndGetClusterMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                onClusterInfoWindowClick = { clickedClusters += it },
                onClusterInfoWindowLongClick = { longClickedClusters += it },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        // Clustering forwards the map's info window clicks to the MarkerManager, so this call acts as a tap.
        composeTestRule.runOnUiThread {
            checkNotNull(clusterManagerHolder[0]).markerManager.onInfoWindowClick(clusterMarker)
        }
        assertThat(clickedClusters.single().items).containsExactlyElementsIn(items)
        assertThat(longClickedClusters).isEmpty()

        composeTestRule.runOnUiThread {
            checkNotNull(clusterManagerHolder[0]).markerManager.onInfoWindowLongClick(clusterMarker)
        }
        assertThat(clickedClusters).hasSize(1)
        assertThat(longClickedClusters.single().items).containsExactlyElementsIn(items)
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusteringLeavesClusterInfoWindowListenersItWasNotGiven() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val itemsState = mutableStateOf(itemsThatCluster())
        val clickedClusters = mutableListOf<Cluster<MyItem>>()
        val longClickedClusters = mutableListOf<Cluster<MyItem>>()

        initMapAndGetClusterMarker(clusterManagerHolder) {
            Clustering(
                items = itemsState.value,
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }
        composeTestRule.runOnUiThread {
            val clusterManager = checkNotNull(clusterManagerHolder[0])
            clusterManager.setOnClusterInfoWindowClickListener { clickedClusters += it }
            clusterManager.setOnClusterInfoWindowLongClickListener { longClickedClusters += it }
        }

        // A change to the items recomposes Clustering after the test sets the listeners.
        itemsState.value = itemsThatCluster().map { it.copy(snippet = "Recomposed") }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread {
                val currentItems = clusterManagerHolder[0]?.algorithm?.items.orEmpty()
                currentItems.size == 5 && currentItems.all { it.snippet == "Recomposed" }
            }
        }

        composeTestRule.runOnUiThread {
            val clusterManager = checkNotNull(clusterManagerHolder[0])
            val clusterMarker = clusterManager.clusterMarkerCollection.getMarkers().first()
            clusterManager.markerManager.onInfoWindowClick(clusterMarker)
            clusterManager.markerManager.onInfoWindowLongClick(clusterMarker)
        }
        assertThat(clickedClusters).hasSize(1)
        assertThat(longClickedClusters).hasSize(1)
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterInfoWindowOverridesContentForTheShownCluster() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = itemsThatCluster()
        val windowClusters = mutableListOf<Cluster<MyItem>>()
        val contentClusters = mutableListOf<Cluster<MyItem>>()

        val clusterMarker = initMapAndGetClusterMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterInfoWindow = { cluster ->
                    windowClusters += cluster
                    Text("${cluster.size} items")
                },
                clusterInfoWindowContent = { cluster ->
                    contentClusters += cluster
                    Text("${cluster.size} items")
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread { clusterMarker.showInfoWindow() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { windowClusters.isNotEmpty() }
        }

        composeTestRule.runOnUiThread {
            assertThat(clusterMarker.isInfoWindowShown).isTrue()
            assertThat(windowClusters.last().items).containsExactlyElementsIn(items)
            assertThat(contentClusters).isEmpty()
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterInfoWindowContentRendersForTheShownCluster() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val items = itemsThatCluster()
        val contentClusters = mutableListOf<Cluster<MyItem>>()

        val clusterMarker = initMapAndGetClusterMarker(clusterManagerHolder) {
            Clustering(
                items = items,
                clusterInfoWindowContent = { cluster ->
                    contentClusters += cluster
                    Text("${cluster.size} items")
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread { clusterMarker.showInfoWindow() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { contentClusters.isNotEmpty() }
        }

        composeTestRule.runOnUiThread {
            assertThat(clusterMarker.isInfoWindowShown).isTrue()
            assertThat(contentClusters.last().items).containsExactlyElementsIn(items)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterItemInfoWindowOverridesContentForTheShownItem() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val item = MyItem(startingPosition, "Item", "Snippet", 0f)
        val windowItems = mutableListOf<MyItem>()
        val contentItems = mutableListOf<MyItem>()

        val itemMarker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = listOf(item),
                clusterItemInfoWindow = { shownItem ->
                    windowItems += shownItem
                    Text(shownItem.title)
                },
                clusterItemInfoWindowContent = { shownItem ->
                    contentItems += shownItem
                    Text(shownItem.title)
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread { itemMarker.showInfoWindow() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { windowItems.isNotEmpty() }
        }

        composeTestRule.runOnUiThread {
            assertThat(itemMarker.isInfoWindowShown).isTrue()
            assertThat(windowItems.last()).isEqualTo(item)
            assertThat(contentItems).isEmpty()
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testClusterItemInfoWindowContentRendersForTheShownItem() {
        val clusterManagerHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val item = MyItem(startingPosition, "Item", "Snippet", 0f)
        val contentItems = mutableListOf<MyItem>()

        val itemMarker = initMapAndGetMarker(clusterManagerHolder) {
            Clustering(
                items = listOf(item),
                clusterItemInfoWindowContent = { shownItem ->
                    contentItems += shownItem
                    Text(shownItem.title)
                },
                onClusterManager = { cm ->
                    clusterManagerHolder[0] = cm
                },
            )
        }

        composeTestRule.runOnUiThread { itemMarker.showInfoWindow() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { contentItems.isNotEmpty() }
        }

        composeTestRule.runOnUiThread {
            assertThat(itemMarker.isInfoWindowShown).isTrue()
            assertThat(contentItems.last()).isEqualTo(item)
        }
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    fun testEachClusteringRendersInfoWindowsForItsOwnMarkers() {
        val clusteredHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val singleHolder = arrayOfNulls<ClusterManager<MyItem>>(1)
        val singleItem = MyItem(LatLng(1.231, 4.561), "Single", "Snippet", 0f)
        val clusteredWindows = mutableListOf<String>()
        val singleWindows = mutableListOf<String>()

        val singleItemMarker = initMapAndGetMarker(singleHolder) {
            Clustering(
                items = itemsThatCluster(),
                clusterInfoWindow = { cluster ->
                    clusteredWindows += "cluster of ${cluster.size}"
                    Text("${cluster.size} items")
                },
                clusterItemInfoWindow = { shownItem ->
                    clusteredWindows += shownItem.title
                    Text(shownItem.title)
                },
                onClusterManager = { cm ->
                    clusteredHolder[0] = cm
                },
            )
            Clustering(
                items = listOf(singleItem),
                clusterInfoWindow = { cluster ->
                    singleWindows += "cluster of ${cluster.size}"
                    Text("${cluster.size} items")
                },
                clusterItemInfoWindow = { shownItem ->
                    singleWindows += shownItem.title
                    Text(shownItem.title)
                },
                onClusterManager = { cm ->
                    singleHolder[0] = cm
                },
            )
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread {
                clusteredHolder[0]?.clusterMarkerCollection?.getMarkers()?.isNotEmpty() == true
            }
        }
        val clusterMarker = composeTestRule.runOnUiThread {
            checkNotNull(clusteredHolder[0]).clusterMarkerCollection.getMarkers().first()
        }

        composeTestRule.runOnUiThread { clusterMarker.showInfoWindow() }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { clusteredWindows.isNotEmpty() || singleWindows.isNotEmpty() }
        }
        // An info window can render more than once, so compare the rendered windows as a set.
        composeTestRule.runOnUiThread {
            assertThat(clusteredWindows.toSet()).containsExactly("cluster of 5")
            assertThat(singleWindows).isEmpty()
            clusteredWindows.clear()
            singleItemMarker.showInfoWindow()
        }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule.runOnUiThread { clusteredWindows.isNotEmpty() || singleWindows.isNotEmpty() }
        }
        composeTestRule.runOnUiThread {
            assertThat(singleWindows.toSet()).containsExactly("Single")
            assertThat(clusteredWindows).isEmpty()
        }
    }
}
