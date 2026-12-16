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

import android.graphics.Color
import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.gms.maps.GoogleMapOptions
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.data.DataLayerOverlay
import com.google.maps.android.compose.data.rememberDataLayer
import com.google.maps.android.compose.demo.theme.MapsComposeSampleTheme
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.data.renderer.model.DataLayer
import com.google.maps.android.data.renderer.model.Feature
import com.google.maps.android.data.renderer.model.PointGeometry
import com.google.maps.android.data.renderer.model.PointStyle
import java.io.ByteArrayInputStream

/**
 * Demonstrates [rememberDataLayer] (from assets, raw resources, and arbitrary streams) and
 * [DataLayerOverlay] with [Feature] click handling across GeoJSON, KML, and GPX datasets.
 */
class DataLayerOverlayActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        WindowInsetsControllerCompat(window, window.decorView).apply {
            hide(WindowInsetsCompat.Type.systemBars())
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        setContent {
            MapsComposeSampleTheme {
                DataLayerOverlayScreen()
            }
        }
    }
}

private enum class SampleDataSource(val label: String, val sourceDescription: String, val defaultPointColor: Int) {
    GEOJSON_ASSET("GeoJSON", "Asset", Color.rgb(57, 73, 171)),
    KML_RAW("KML", "Raw Res", Color.rgb(26, 115, 232)),
    GPX_STREAM("GPX", "Stream", Color.rgb(0, 137, 123)),
}

@OptIn(MapsComposeExperimentalApi::class)
@Composable
private fun DataLayerOverlayScreen() {
    val sanFrancisco = LatLng(37.7950, -122.4450)
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(sanFrancisco, 12f)
    }

    var selectedSource by remember { mutableStateOf(SampleDataSource.GEOJSON_ASSET) }
    var useAdvancedMarkers by remember { mutableStateOf(false) }
    var selectedFeature by remember { mutableStateOf<Feature?>(null) }
    var loadError by remember { mutableStateOf<String?>(null) }

    val rawLayer = when (selectedSource) {
        SampleDataSource.GEOJSON_ASSET -> rememberDataLayer(
            assetName = "sample_bay_area.geojson",
            onError = { loadError = it.message },
        )

        SampleDataSource.KML_RAW -> rememberDataLayer(
            rawResourceId = R.raw.sample_bay_area_kml,
            fileName = "sample_bay_area_kml.kml",
            onError = { loadError = it.message },
        )

        SampleDataSource.GPX_STREAM -> rememberDataLayer(
            key = "sample_bay_trail_gpx",
            fileName = "bay_trail.gpx",
            onError = { loadError = it.message },
        ) {
            ByteArrayInputStream(SAMPLE_GPX.toByteArray())
        }
    }

    // Apply a default PointStyle to unstyled point features so toggling Advanced Markers visibly
    // contrasts classic hue-tinted MarkerOptions pins with styled PinConfig Advanced Markers.
    val activeLayer = remember(rawLayer, selectedSource) {
        rawLayer?.withDefaultPointStyle(PointStyle(color = selectedSource.defaultPointColor))
    }

    Box(modifier = Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            googleMapOptionsFactory = {
                GoogleMapOptions().mapId("DEMO_MAP_ID")
            },
            cameraPositionState = cameraPositionState,
        ) {
            activeLayer?.let { layer ->
                DataLayerOverlay(
                    layer = layer,
                    useAdvancedMarkers = useAdvancedMarkers,
                    onFeatureClick = { feature ->
                        selectedFeature = feature
                    },
                )
            }
        }

        Card(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .displayCutoutPadding()
                .padding(12.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                SingleChoiceSegmentedButtonRow(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    SampleDataSource.entries.forEachIndexed { index, source ->
                        SegmentedButton(
                            shape = SegmentedButtonDefaults.itemShape(
                                index = index,
                                count = SampleDataSource.entries.size,
                            ),
                            selected = selectedSource == source,
                            onClick = {
                                selectedSource = source
                                selectedFeature = null
                                loadError = null
                            },
                            label = {
                                Text(
                                    text = source.label,
                                    maxLines = 1,
                                )
                            },
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Loaded via: ${selectedSource.sourceDescription}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "Advanced Markers",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        Switch(
                            checked = useAdvancedMarkers,
                            onCheckedChange = { useAdvancedMarkers = it },
                        )
                    }
                }
            }
        }

        Card(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .displayCutoutPadding()
                .padding(12.dp)
                .fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.94f),
            ),
        ) {
            Column(
                modifier = Modifier.padding(12.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                val errorMessage = loadError
                val feature = selectedFeature
                when {
                    errorMessage != null -> {
                        Text(
                            text = "Load error: $errorMessage",
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodyMedium,
                        )
                    }

                    feature != null -> {
                        val title = (feature.properties["title"] ?: feature.properties["name"])
                            ?.toString()
                            ?: feature.geometry::class.simpleName.orEmpty()
                        val description = (feature.properties["description"] ?: feature.properties["snippet"])
                            ?.toString()
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                            )
                            TextButton(onClick = { selectedFeature = null }) {
                                Text("Dismiss")
                            }
                        }
                        if (!description.isNullOrBlank()) {
                            Text(
                                text = description,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text(
                            text = "Geometry: ${feature.geometry::class.simpleName}",
                            style = MaterialTheme.typography.labelSmall,
                        )
                    }

                    else -> {
                        Text(
                            text = "Tap any point, route, or polygon on the map to inspect its feature properties.",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                }
            }
        }
    }
}

private fun DataLayer.withDefaultPointStyle(defaultStyle: PointStyle): DataLayer = copy(
    features = features.map { feature ->
        if (feature.geometry is PointGeometry && feature.style == null) {
            feature.copy(style = defaultStyle)
        } else {
            feature
        }
    },
)

private val SAMPLE_GPX = """
    <?xml version="1.0" encoding="UTF-8"?>
    <gpx version="1.1" creator="MapsComposeDemo" xmlns="http://www.topografix.com/GPX/1/1">
      <wpt lat="37.8087" lon="-122.4104">
        <name>Pier 39 Start</name>
        <desc>Waterfront trailhead along the Bay Trail.</desc>
      </wpt>
      <wpt lat="37.8068" lon="-122.4700">
        <name>Crissy Field Beach</name>
        <desc>Scenic finish overlooking the Golden Gate Bridge.</desc>
      </wpt>
      <trk>
        <name>San Francisco Bay Trail</name>
        <desc>Waterfront running and cycling track from Pier 39 to Fort Point.</desc>
        <trkseg>
          <trkpt lat="37.8087" lon="-122.4104" />
          <trkpt lat="37.8083" lon="-122.4215" />
          <trkpt lat="37.8065" lon="-122.4328" />
          <trkpt lat="37.8055" lon="-122.4470" />
          <trkpt lat="37.8045" lon="-122.4590" />
          <trkpt lat="37.8068" lon="-122.4700" />
          <trkpt lat="37.8105" lon="-122.4770" />
        </trkseg>
      </trk>
    </gpx>
""".trimIndent()
