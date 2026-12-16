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
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.compose.demo.theme.MapsComposeSampleTheme
import com.google.maps.android.compose.heatmaps.HeatmapTileOverlay
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.heatmaps.Gradient
import com.google.maps.android.heatmaps.HeatmapTileProvider
import com.google.maps.android.heatmaps.WeightedLatLng
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Demonstrates [HeatmapTileOverlay] with both unweighted [LatLng] and weighted [WeightedLatLng]
 * datasets, plus reactive updates to gradient, radius, opacity, and visibility.
 */
class HeatmapTileOverlayActivity : ComponentActivity() {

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
                HeatmapTileOverlayScreen()
            }
        }
    }
}

@OptIn(MapsComposeExperimentalApi::class, ExperimentalLayoutApi::class)
@Composable
private fun HeatmapTileOverlayScreen() {
    val sanFrancisco = LatLng(37.7749, -122.4194)
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(sanFrancisco, 12f)
    }

    val unweightedPoints = remember { generateSampleHeatmapPoints() }
    val weightedPoints = remember { generateSampleWeightedPoints() }
    val coolGradient = remember {
        Gradient(
            intArrayOf(
                Color.rgb(0, 188, 212),
                Color.rgb(33, 150, 243),
                Color.rgb(156, 39, 176),
            ),
            floatArrayOf(0.2f, 0.5f, 1.0f),
        )
    }

    var useWeightedData by remember { mutableStateOf(false) }
    var useCoolGradient by remember { mutableStateOf(false) }
    var visible by remember { mutableStateOf(true) }
    var radius by remember { mutableIntStateOf(30) }
    var opacity by remember { mutableDoubleStateOf(0.7) }

    val activeGradient = if (useCoolGradient) coolGradient else HeatmapTileProvider.DEFAULT_GRADIENT

    Box(modifier = Modifier.fillMaxSize()) {
        GoogleMap(
            modifier = Modifier.fillMaxSize(),
            cameraPositionState = cameraPositionState,
        ) {
            if (useWeightedData) {
                HeatmapTileOverlay(
                    weightedData = weightedPoints,
                    radius = radius,
                    gradient = activeGradient,
                    opacity = opacity,
                    visible = visible,
                )
            } else {
                HeatmapTileOverlay(
                    data = unweightedPoints,
                    radius = radius,
                    gradient = activeGradient,
                    opacity = opacity,
                    visible = visible,
                )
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
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    FilterChip(
                        selected = useWeightedData,
                        onClick = { useWeightedData = !useWeightedData },
                        label = {
                            Text(
                                text = if (useWeightedData) "Weighted" else "Unweighted",
                                maxLines = 1,
                            )
                        },
                    )
                    FilterChip(
                        selected = useCoolGradient,
                        onClick = { useCoolGradient = !useCoolGradient },
                        label = {
                            Text(
                                text = if (useCoolGradient) "Cool Gradient" else "Default Gradient",
                                maxLines = 1,
                            )
                        },
                    )
                    FilterChip(
                        selected = visible,
                        onClick = { visible = !visible },
                        label = {
                            Text(
                                text = if (visible) "Visible" else "Hidden",
                                maxLines = 1,
                            )
                        },
                    )
                }

                Text(
                    text = "Radius: ${radius}px",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = radius.toFloat(),
                    onValueChange = { radius = it.roundToInt() },
                    valueRange = HeatmapTileProvider.MIN_RADIUS.toFloat()..HeatmapTileProvider.MAX_RADIUS.toFloat(),
                )

                Text(
                    text = "Opacity: ${(opacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.labelMedium,
                )
                Slider(
                    value = opacity.toFloat(),
                    onValueChange = { opacity = it.toDouble() },
                    valueRange = 0.2f..1.0f,
                )
            }
        }
    }
}

private fun generateSampleHeatmapPoints(): List<LatLng> {
    val hotspots = listOf(
        Triple(37.7897, -122.4014, 35), // Financial District / Union Square
        Triple(37.7694, -122.4862, 25), // Golden Gate Park
        Triple(37.7599, -122.4148, 30), // Mission District
        Triple(37.8080, -122.4177, 25), // Fisherman's Wharf
        Triple(37.7786, -122.3893, 20), // Mission Bay
    )
    return buildList {
        hotspots.forEachIndexed { clusterIdx, (baseLat, baseLng, count) ->
            for (i in 0 until count) {
                val angle = (i * 137.5 + clusterIdx * 45.0) * Math.PI / 180.0
                val dist = 0.002 + (i % 7) * 0.0018
                add(LatLng(baseLat + sin(angle) * dist, baseLng + cos(angle) * dist * 1.2))
            }
        }
    }
}

private fun generateSampleWeightedPoints(): List<WeightedLatLng> =
    generateSampleHeatmapPoints().mapIndexed { index, latLng ->
        val weight = 1.0 + (index % 5) * 1.5
        WeightedLatLng(latLng, weight)
    }
