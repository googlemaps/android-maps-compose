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

package com.google.maps.android.compose.demo.markerexamples

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.clustering.ClusterManager
import com.google.maps.android.clustering.algo.NonHierarchicalViewBasedAlgorithm
import com.google.maps.android.clustering.view.DefaultClusterRenderer
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.GoogleMapComposable
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.MarkerInfoWindow
import com.google.maps.android.compose.MarkerInfoWindowContent
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.clustering.ClusteringMarkerProperties
import com.google.maps.android.compose.clustering.rememberClusterManager
import com.google.maps.android.compose.clustering.rememberClusterRenderer
import com.google.maps.android.compose.demo.singapore
import com.google.maps.android.compose.demo.singapore2
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import kotlinx.coroutines.delay
import kotlin.random.Random

private val TAG = MarkerClusteringActivity::class.simpleName

class MarkerClusteringActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            GoogleMapClustering()
        }
    }
}

@Composable
fun GoogleMapClustering() {
    val items = remember { mutableStateListOf<MyItem>() }
    LaunchedEffect(Unit) {
        for (i in 1..10) {
            val position = LatLng(
                singapore2.latitude + Random.nextFloat(),
                singapore2.longitude + Random.nextFloat(),
            )
            items.add(MyItem(position, "Marker", "Snippet", 0f))
        }
    }
    Box(
        modifier = Modifier.fillMaxSize()
            .systemBarsPadding(),
    ) {
        GoogleMapClustering(items = items)
    }
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
fun GoogleMapClustering(items: List<MyItem>) {
    var clusteringType by remember {
        mutableStateOf(ClusteringType.Default)
    }
    Box(Modifier.fillMaxSize()) {
        if (clusteringType == ClusteringType.KeyedDiff) {
            KeyedDiffClustering()
        } else {
            ClusteringMap {
                when (clusteringType) {
                    ClusteringType.Default -> DefaultClustering(items)
                    ClusteringType.CustomUi -> CustomUiClustering(items)
                    ClusteringType.CustomRenderer -> CustomRendererClustering(items)
                    ClusteringType.Decorations -> DecorationsClustering(items)
                    ClusteringType.InfoWindows -> InfoWindowsClustering(items)
                    ClusteringType.MarkerItems -> MarkerItemsClustering(items)
                    ClusteringType.KeyedDiff -> Unit
                }
            }
        }

        ClusteringTypeControls(
            modifier = Modifier.align(Alignment.TopCenter),
            onClusteringTypeClick = { clusteringType = it },
        )
    }
}

@Composable
private fun ClusteringMap(
    content:
    @Composable @GoogleMapComposable
    () -> Unit,
) {
    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = rememberCameraPositionState {
            position = CameraPosition.fromLatLngZoom(singapore2, 6f)
        },
    ) {
        content()
        MarkerInfoWindow(
            state = rememberUpdatedMarkerState(position = singapore2),
            onClick = {
                Log.d(TAG, "Non-cluster marker clicked! $it")
                true
            },
        )
    }
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun KeyedDiffClustering(modifier: Modifier = Modifier) {
    val keyedItems = remember {
        mutableStateListOf<MyItem>().apply {
            addAll(
                List(5_000) { index ->
                    val row = index / 100
                    val column = index % 100
                    MyItem(
                        position = LatLng(
                            singapore2.latitude + (row - 25) * 0.001f,
                            singapore2.longitude + (column - 50) * 0.001f,
                        ),
                        title = "item-$index",
                        snippet = "Frequently updated keyed cluster item",
                        zIndex = 0f,
                    )
                },
            )
        }
    }
    var updateCount by remember { mutableIntStateOf(0) }
    var lastUpdatedItemIndex by remember { mutableIntStateOf(-1) }
    var clusterManager by remember { mutableStateOf<ClusterManager<MyItem>?>(null) }

    LaunchedEffect(Unit) {
        var nextItemIndex = 0
        while (true) {
            delay(500)
            repeat(100) {
                val index = nextItemIndex++ % keyedItems.size
                val item = keyedItems[index]
                val direction = if (updateCount % 2 == 0) 1 else -1
                keyedItems[index] = item.copy(
                    position = LatLng(
                        item.position.latitude + direction * 0.0002,
                        item.position.longitude + direction * 0.0002,
                    ),
                )
            }
            lastUpdatedItemIndex = (nextItemIndex - 1) % keyedItems.size
            updateCount++
        }
    }

    Box(modifier.fillMaxSize()) {
        ClusteringMap {
            Clustering(
                items = keyedItems,
                key = { item -> item.title },
                onClusterManager = { clusterManager = it },
            )
        }
        val managerItems = clusterManager?.algorithm?.items.orEmpty()
        val lastUpdatedItem = managerItems.firstOrNull { it.title == "item-$lastUpdatedItemIndex" }
        Surface(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 72.dp),
            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
        ) {
            Column(Modifier.padding(8.dp)) {
                Text("Keyed diff demo: 5,000 items; 100 updates / 500 ms")
                Text(
                    "Update $updateCount · ${managerItems.size} items · " +
                        "item $lastUpdatedItemIndex at ${lastUpdatedItem?.position}",
                )
            }
        }
    }
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun DefaultClustering(items: List<MyItem>) {
    Clustering(
        items = items,
        // Optional: Handle clicks on clusters, cluster items, and cluster item info windows
        onClusterClick = {
            Log.d(TAG, "Cluster clicked! $it")
            false
        },
        onClusterItemClick = {
            Log.d(TAG, "Cluster item clicked! $it")
            false
        },
        onClusterItemInfoWindowClick = {
            Log.d(TAG, "Cluster item info window clicked! $it")
        },
        // Optional: Custom rendering for non-clustered items
        clusterItemContent = null,
    )
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun CustomUiClustering(items: List<MyItem>) {
    var selectedItem by remember { mutableStateOf<MyItem?>(null) }
    Clustering(
        items = items,
        // Optional: Handle clicks on clusters, cluster items, and cluster item info windows
        onClusterClick = {
            Log.d(TAG, "Cluster clicked! $it")
            false
        },
        onClusterItemClick = {
            Log.d(TAG, "Cluster item clicked! $it")
            selectedItem = if (selectedItem == it) null else it
            false
        },
        onClusterItemInfoWindowClick = {
            Log.d(TAG, "Cluster item info window clicked! $it")
        },
        // Optional: Custom rendering for clusters
        clusterContent = { cluster ->
            CircleContent(
                modifier = Modifier.size(40.dp),
                text = "%,d".format(Locale.current.platformLocale, cluster.size),
                color = Color.Blue,
            )
        },
        // Optional: Custom rendering for non-clustered items
        clusterItemContent = { item ->
            val isSelected = item == selectedItem
            if (isSelected) {
                ClusteringMarkerProperties(
                    anchor = Offset(0.5f, 0.5f),
                    zIndex = 1.0f,
                )
            }
            CircleContent(
                modifier = Modifier.size(if (isSelected) 40.dp else 20.dp),
                text = "",
                color = if (isSelected) Color.Red else Color.Green,
            )
        },
        clusterContentAnchor = Offset(0.5f, 0.5f),
        // Optional: Customization hook for clusterManager and renderer when they're ready
        onClusterManager = { clusterManager ->
            (clusterManager.renderer as DefaultClusterRenderer).minClusterSize = 2
        },
    )
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
fun CustomRendererClustering(items: List<MyItem>) {
    val configuration = LocalConfiguration.current
    val screenHeight = configuration.screenHeightDp.dp
    val screenWidth = configuration.screenWidthDp.dp
    val clusterManager = rememberClusterManager<MyItem>()

    // Here the clusterManager is being customized with a NonHierarchicalViewBasedAlgorithm.
    // This speeds up by a factor the rendering of items on the screen.
    clusterManager?.setAlgorithm(
        NonHierarchicalViewBasedAlgorithm(
            screenWidth.value.toInt(),
            screenHeight.value.toInt(),
        ),
    )
    val renderer = rememberClusterRenderer(
        clusterContent = { cluster ->
            CircleContent(
                modifier = Modifier.size(40.dp),
                text = "%,d".format(Locale.current.platformLocale, cluster.size),
                color = Color.Green,
            )
        },
        clusterItemContent = {
            CircleContent(
                modifier = Modifier.size(20.dp),
                text = "",
                color = Color.Green,
            )
        },
        clusterManager = clusterManager,
    )

    SideEffect {
        clusterManager ?: return@SideEffect
        clusterManager.setOnClusterClickListener {
            Log.d(TAG, "Cluster clicked! $it")
            false
        }
        clusterManager.setOnClusterItemClickListener {
            Log.d(TAG, "Cluster item clicked! $it")
            false
        }
        clusterManager.setOnClusterItemInfoWindowClickListener {
            Log.d(TAG, "Cluster item info window clicked! $it")
        }
    }
    SideEffect {
        if (clusterManager?.renderer != renderer) {
            clusterManager?.renderer = renderer ?: return@SideEffect
        }
    }

    if (clusterManager != null) {
        Clustering(
            items = items,
            clusterManager = clusterManager,
        )
    }
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun DecorationsClustering(items: List<MyItem>) {
    Clustering(
        items = items,
        clusterItemDecoration = { item ->
            Circle(
                center = item.position,
                radius = 10000.0,
                fillColor = Color.Blue.copy(alpha = 0.2f),
                strokeColor = Color.Blue,
                strokeWidth = 2f,
            )
        },
    )
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun InfoWindowsClustering(items: List<MyItem>) {
    Clustering(
        items = items,
        // Optional: Handle clicks on the info windows of clusters and cluster items
        onClusterInfoWindowClick = {
            Log.d(TAG, "Cluster info window clicked! $it")
        },
        onClusterItemInfoWindowClick = {
            Log.d(TAG, "Cluster item info window clicked! $it")
        },
        // Optional: Replace the entire info window of a cluster
        clusterInfoWindow = { cluster ->
            Surface(
                shape = RoundedCornerShape(8.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Text(
                    text = "%,d markers".format(Locale.current.platformLocale, cluster.size),
                    modifier = Modifier.padding(8.dp),
                )
            }
        },
        // Optional: Customize the content inside the default info window frame of a cluster item
        clusterItemInfoWindowContent = { item ->
            Column {
                Text(item.title, fontWeight = FontWeight.Bold)
                Text(item.snippet)
            }
        },
    )
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun MarkerItemsClustering(items: List<MyItem>) {
    Clustering(
        items = items,
        clusterContent = { cluster ->
            CircleContent(
                modifier = Modifier.size(40.dp),
                text = "%,d".format(Locale.current.platformLocale, cluster.size),
                color = Color.Blue,
            )
        },
        // Draws each non-clustered item with a real marker composable, so it can use any
        // Marker parameter, its own click callbacks and its own info window.
        clusterItemMarker = { item ->
            MarkerInfoWindowContent(
                state = rememberUpdatedMarkerState(item.position),
                title = item.title,
                snippet = item.snippet,
                zIndex = item.zIndex,
                onClick = {
                    Log.d(TAG, "Marker item clicked! $item")
                    false
                },
            ) {
                Column {
                    Text(item.title, fontWeight = FontWeight.Bold)
                    Text(item.snippet)
                }
            }
        },
    )
}

@Composable
private fun CircleContent(color: Color, text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier,
        shape = CircleShape,
        color = color,
        contentColor = Color.White,
        border = BorderStroke(1.dp, Color.White),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text,
                fontSize = 16.sp,
                fontWeight = FontWeight.Black,
                textAlign = TextAlign.Center,
            )
        }
    }
}

@Composable
private fun ClusteringTypeControls(onClusteringTypeClick: (ClusteringType) -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .fillMaxWidth()
            .horizontalScroll(state = ScrollState(0)),
        horizontalArrangement = Arrangement.Start,
    ) {
        ClusteringType.entries.forEach {
            MapButton(
                text = when (it) {
                    ClusteringType.Default -> "Default"
                    ClusteringType.CustomUi -> "Custom UI"
                    ClusteringType.CustomRenderer -> "Custom Renderer"
                    ClusteringType.Decorations -> "Decorations"
                    ClusteringType.InfoWindows -> "Info windows"
                    ClusteringType.MarkerItems -> "Marker items"
                    ClusteringType.KeyedDiff -> "Keyed diff (5k)"
                },
                onClick = { onClusteringTypeClick(it) },
            )
        }
    }
}

@Composable
private fun MapButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        modifier = modifier.padding(4.dp),
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.onPrimary,
            contentColor = MaterialTheme.colorScheme.primary,
        ),
        onClick = onClick,
    ) {
        Text(text = text, style = MaterialTheme.typography.bodyLarge)
    }
}

private enum class ClusteringType {
    Default,
    CustomUi,
    CustomRenderer,
    Decorations,
    InfoWindows,
    MarkerItems,
    KeyedDiff,
}

data class MyItem(
    override val position: LatLng,
    override val title: String,
    override val snippet: String,
    override val zIndex: Float,
) : ClusterItem
