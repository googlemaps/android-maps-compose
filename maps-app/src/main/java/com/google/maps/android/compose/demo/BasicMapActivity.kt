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

import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.BottomSheetScaffold
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SheetValue
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.rememberBottomSheetScaffoldState
import androidx.compose.material3.rememberStandardBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.MapsInitializer
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.StrokeStyle
import com.google.android.gms.maps.model.StyleSpan
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.Circle
import com.google.maps.android.compose.ComposeMapColorScheme
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.MapProperties
import com.google.maps.android.compose.MapType
import com.google.maps.android.compose.MapUiSettings
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerInfoWindowComposable
import com.google.maps.android.compose.MarkerInfoWindowContent
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.Polygon
import com.google.maps.android.compose.Polyline
import com.google.maps.android.compose.demo.theme.MapsComposeSampleTheme
import com.google.maps.android.compose.rememberCameraPositionState
import kotlinx.coroutines.launch
import java.util.Locale

private const val TAG = "BasicMapActivity"

val singapore = LatLng(1.3588227, 103.8742114)
val singapore2 = LatLng(1.40, 103.77)
val singapore3 = LatLng(1.45, 103.77)
val singapore4 = LatLng(1.50, 103.77)
val singapore5 = LatLng(1.3418, 103.8461)
val singapore6 = LatLng(1.3430, 103.8844)
val singapore7 = LatLng(1.3430, 103.9116)
val singapore8 = LatLng(1.3300, 103.8624)
val singapore9 = LatLng(1.3200, 103.8541)
val singapore10 = LatLng(1.3200, 103.8765)

val defaultCameraPosition = CameraPosition.fromLatLngZoom(singapore, 11f)

val styleSpan = StyleSpan(
    StrokeStyle.gradientBuilder(
        Color.Red.toArgb(),
        Color.Green.toArgb(),
    ).build(),
)

class BasicMapActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        MapsInitializer.initialize(applicationContext, MapsInitializer.Renderer.LATEST, null)
        enableEdgeToEdge()
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        setContent {
            MapsComposeSampleTheme {
                var isMapLoaded by remember { mutableStateOf(false) }
                // Observing and controlling the camera's state can be done with a CameraPositionState
                val cameraPositionState = rememberCameraPositionState {
                    position = defaultCameraPosition
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    GoogleMapView(
                        modifier = Modifier.fillMaxSize(),
                        cameraPositionState = cameraPositionState,
                        onMapLoaded = {
                            isMapLoaded = true
                        },
                    )
                    if (!isMapLoaded) {
                        AnimatedVisibility(
                            modifier = Modifier.matchParentSize(),
                            visible = !isMapLoaded,
                            enter = EnterTransition.None,
                            exit = fadeOut(),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.background)
                                    .wrapContentSize(),
                            )
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleMapView(
    modifier: Modifier = Modifier,
    cameraPositionState: CameraPositionState = rememberCameraPositionState(),
    onMapLoaded: () -> Unit = {},
    mapColorScheme: ComposeMapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
    content: @Composable () -> Unit = {},
) {
    val singaporeState = rememberSaveable(saver = MarkerState.Saver) {
        MarkerState(position = singapore)
    }
    val singapore2State = rememberSaveable(saver = MarkerState.Saver) {
        MarkerState(position = singapore2)
    }
    val singapore3State = rememberSaveable(saver = MarkerState.Saver) {
        MarkerState(position = singapore3)
    }
    val singapore4State = rememberSaveable(saver = MarkerState.Saver) {
        MarkerState(position = singapore4)
    }
    val singapore5State = rememberSaveable(saver = MarkerState.Saver) {
        MarkerState(position = singapore5)
    }

    var circleCenter by remember { mutableStateOf(singapore) }
    if (!singaporeState.isDragging) {
        circleCenter = singaporeState.position
    }

    val polylinePoints = remember { listOf(singapore, singapore5) }
    val polylineSpanPoints = remember { listOf(singapore, singapore6, singapore7) }
    val styleSpanList = remember { listOf(styleSpan) }

    val polygonPoints = remember { listOf(singapore8, singapore9, singapore10) }

    var uiSettings by remember { mutableStateOf(MapUiSettings(compassEnabled = false)) }
    var shouldAnimateZoom by remember { mutableStateOf(true) }
    var ticker by remember { mutableIntStateOf(0) }
    var mapProperties by remember {
        mutableStateOf(MapProperties(mapType = MapType.NORMAL))
    }
    var mapVisible by remember { mutableStateOf(true) }
    var settingsExpanded by remember { mutableStateOf(false) }

    var darkMode by remember { mutableStateOf(mapColorScheme) }
    val systemInDarkTheme = isSystemInDarkTheme()
    val coroutineScope = rememberCoroutineScope()

    val scaffoldState = rememberBottomSheetScaffoldState(
        bottomSheetState = rememberStandardBottomSheetState(
            initialValue = SheetValue.PartiallyExpanded,
        ),
    )

    BottomSheetScaffold(
        modifier = modifier,
        scaffoldState = scaffoldState,
        sheetPeekHeight = 64.dp,
        sheetDragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 4.dp)
                    .size(width = 32.dp, height = 4.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)),
            )
        },
        sheetContent = {
            MapStatusSheetContent(
                cameraPositionState = cameraPositionState,
                markerState = singaporeState,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            if (mapVisible) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraPositionState,
                    properties = mapProperties,
                    uiSettings = uiSettings,
                    onMapLoaded = onMapLoaded,
                    onPOIClick = {
                        Log.d(TAG, "POI clicked: ${it.name}")
                    },
                    mapColorScheme = darkMode,
                ) {
                    // Drawing on the map is accomplished with a child-based API
                    val markerClick: (Marker) -> Boolean = {
                        Log.d(TAG, "${it.title} was clicked")
                        cameraPositionState.projection?.let { projection ->
                            Log.d(TAG, "The current projection is: $projection")
                        }
                        false
                    }
                    MarkerInfoWindowContent(
                        state = singaporeState,
                        title = "Zoom in has been tapped $ticker times.",
                        onClick = markerClick,
                        draggable = true,
                    ) {
                        Text(it.title ?: "Title", color = Color.Red)
                    }
                    MarkerInfoWindowContent(
                        state = singapore2State,
                        title = "Marker with custom info window.\nZoom in has been tapped $ticker times.",
                        icon = BitmapDescriptorFactory.defaultMarker(BitmapDescriptorFactory.HUE_BLUE),
                        onClick = markerClick,
                    ) {
                        Text(it.title ?: "Title", color = Color.Blue)
                    }
                    Marker(
                        state = singapore3State,
                        title = "Marker in Singapore",
                        onClick = markerClick,
                    )
                    MarkerComposable(
                        title = "Marker Composable",
                        keys = arrayOf("singapore4"),
                        state = singapore4State,
                        onClick = markerClick,
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFD32F2F))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Compose Marker",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    MarkerInfoWindowComposable(
                        keys = arrayOf("singapore5"),
                        state = singapore5State,
                        onClick = markerClick,
                        title = "Marker with custom Composable info window",
                        infoContent = {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.surface,
                                shadowElevation = 4.dp,
                            ) {
                                Text(
                                    text = it.title ?: "Title",
                                    color = MaterialTheme.colorScheme.primary,
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                )
                            }
                        },
                    ) {
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(16.dp))
                                .background(Color(0xFFD32F2F))
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "Compose InfoWindow",
                                color = Color.White,
                                style = MaterialTheme.typography.labelMedium,
                                maxLines = 1,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }

                    Circle(
                        center = circleCenter,
                        fillColor = MaterialTheme.colorScheme.secondary,
                        strokeColor = MaterialTheme.colorScheme.secondary,
                        radius = 1000.0,
                    )

                    Polyline(
                        points = polylinePoints,
                        tag = "Polyline A",
                    )

                    Polyline(
                        points = polylineSpanPoints,
                        spans = styleSpanList,
                        tag = "Polyline B",
                    )

                    Polygon(
                        points = polygonPoints,
                        fillColor = Color.Black.copy(alpha = 0.5f),
                    )

                    content()
                }
            }

            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .displayCutoutPadding()
                    .padding(top = 16.dp, end = 16.dp),
                horizontalAlignment = Alignment.End,
            ) {
                FilledTonalIconButton(
                    onClick = { settingsExpanded = !settingsExpanded },
                    modifier = Modifier
                        .size(52.dp)
                        .testTag("mapSettingsButton"),
                ) {
                    Icon(
                        imageVector = if (settingsExpanded) Icons.Filled.Close else Icons.Filled.Settings,
                        contentDescription = if (settingsExpanded) "Close map settings" else "Open map settings",
                        modifier = Modifier.size(26.dp),
                    )
                }

                AnimatedVisibility(visible = settingsExpanded) {
                    MapSettingsPanel(
                        selectedMapType = mapProperties.mapType,
                        selectedColorScheme = darkMode,
                        mapVisible = mapVisible,
                        shouldAnimateZoom = shouldAnimateZoom,
                        zoomControlsEnabled = uiSettings.zoomControlsEnabled,
                        onMapTypeClick = {
                            Log.d("GoogleMap", "Selected map type $it")
                            mapProperties = mapProperties.copy(mapType = it)
                        },
                        onColorSchemeClick = { darkMode = it },
                        onResetMap = {
                            mapProperties = mapProperties.copy(mapType = MapType.NORMAL)
                            cameraPositionState.position = defaultCameraPosition
                            singaporeState.position = singapore
                            singaporeState.hideInfoWindow()
                        },
                        onToggleMap = { mapVisible = !mapVisible },
                        onZoomOut = {
                            if (shouldAnimateZoom) {
                                coroutineScope.launch {
                                    cameraPositionState.animate(CameraUpdateFactory.zoomOut())
                                }
                            } else {
                                cameraPositionState.move(CameraUpdateFactory.zoomOut())
                            }
                        },
                        onZoomIn = {
                            if (shouldAnimateZoom) {
                                coroutineScope.launch {
                                    cameraPositionState.animate(CameraUpdateFactory.zoomIn())
                                }
                            } else {
                                cameraPositionState.move(CameraUpdateFactory.zoomIn())
                            }
                            ticker++
                        },
                        onCameraAnimationCheckedChange = { shouldAnimateZoom = it },
                        onZoomControlsCheckedChange = {
                            uiSettings = uiSettings.copy(zoomControlsEnabled = it)
                        },
                    )
                }
            }
        }
    }
}

@Composable
private fun MapSettingsPanel(
    selectedMapType: MapType,
    selectedColorScheme: ComposeMapColorScheme,
    mapVisible: Boolean,
    shouldAnimateZoom: Boolean,
    zoomControlsEnabled: Boolean,
    onMapTypeClick: (MapType) -> Unit,
    onColorSchemeClick: (ComposeMapColorScheme) -> Unit,
    onResetMap: () -> Unit,
    onToggleMap: () -> Unit,
    onZoomOut: () -> Unit,
    onZoomIn: () -> Unit,
    onCameraAnimationCheckedChange: (Boolean) -> Unit,
    onZoomControlsCheckedChange: (Boolean) -> Unit,
) {
    ElevatedCard(
        modifier = Modifier
            .padding(top = 8.dp)
            .widthIn(max = 300.dp),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = "Map Type",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                MapType.entries.forEach { type ->
                    FilterChip(
                        selected = type == selectedMapType,
                        onClick = { onMapTypeClick(type) },
                        label = { Text(type.name.lowercase().replaceFirstChar(Char::titlecase)) },
                    )
                }
            }

            Text(
                text = "Color Scheme",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                val schemes = listOf(
                    ComposeMapColorScheme.FOLLOW_SYSTEM to "Follow",
                    ComposeMapColorScheme.LIGHT to "Light",
                    ComposeMapColorScheme.DARK to "Dark",
                )
                schemes.forEach { (scheme, label) ->
                    FilterChip(
                        selected = scheme == selectedColorScheme,
                        onClick = { onColorSchemeClick(scheme) },
                        label = { Text(label) },
                        modifier = if (scheme == ComposeMapColorScheme.DARK) {
                            Modifier.testTag("toggleDarkMode")
                        } else {
                            Modifier
                        },
                    )
                }
            }

            HorizontalDivider()

            SettingsSwitchRow(
                label = "Show Map",
                checked = mapVisible,
                onCheckedChange = { onToggleMap() },
                switchModifier = Modifier.testTag("toggleMapVisibility"),
            )
            SettingsSwitchRow(
                label = "Camera Animations",
                checked = shouldAnimateZoom,
                onCheckedChange = onCameraAnimationCheckedChange,
                switchModifier = Modifier.testTag("cameraAnimations"),
            )
            SettingsSwitchRow(
                label = "Zoom Controls",
                checked = zoomControlsEnabled,
                onCheckedChange = onZoomControlsCheckedChange,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Zoom",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                CompactActionButton("-", onZoomOut)
                CompactActionButton("+", onZoomIn)
            }

            CompactActionButton(
                text = "Reset Map",
                onClick = onResetMap,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun SettingsSwitchRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    switchModifier: Modifier = Modifier,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            modifier = switchModifier,
        )
    }
}

@Composable
private fun CompactActionButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Button(
        modifier = modifier,
        colors = ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.secondaryContainer,
            contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        ),
        onClick = onClick,
    ) {
        Text(text = text, style = MaterialTheme.typography.labelMedium, maxLines = 1)
    }
}

@Composable
private fun MapStatusSheetContent(cameraPositionState: CameraPositionState, markerState: MarkerState) {
    val camPos = cameraPositionState.position
    val markerPos = markerState.position

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        // Collapsed peek row: compact visual status for camera and marker.
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            StatusPill(
                label = "Camera",
                active = cameraPositionState.isMoving,
                activeText = "Moving",
                idleText = "Stationary",
            )
            StatusPill(
                label = "Marker",
                active = markerState.isDragging,
                activeText = "Dragging",
                idleText = "Stationary",
            )
        }

        HorizontalDivider()

        // Expanded telemetry: compact coordinates with practical precision.
        TelemetryRow(
            label = "Camera",
            value = String.format(
                Locale.US,
                "%.4f, %.4f · z%.1f · %.0f°t · %.0f°b",
                camPos.target.latitude,
                camPos.target.longitude,
                camPos.zoom,
                camPos.tilt,
                camPos.bearing,
            ),
        )
        TelemetryRow(
            label = "Marker",
            value = String.format(
                Locale.US,
                "%.4f, %.4f",
                markerPos.latitude,
                markerPos.longitude,
            ),
        )
        Spacer(modifier = Modifier.height(8.dp))
    }
}

@Composable
private fun StatusPill(label: String, active: Boolean, activeText: String, idleText: String) {
    val dotColor = if (active) Color(0xFF2E7D32) else MaterialTheme.colorScheme.outline
    Surface(
        shape = RoundedCornerShape(50),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(dotColor),
            )
            Text(
                text = "$label: ${if (active) activeText else idleText}",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            )
        }
    }
}

@Composable
private fun TelemetryRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(56.dp),
        )
        Text(
            text = value,
            style = MaterialTheme.typography.labelMedium,
            fontFamily = FontFamily.Monospace,
            maxLines = 1,
            textAlign = TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

internal fun toggledMapColorScheme(current: ComposeMapColorScheme, systemInDarkTheme: Boolean): ComposeMapColorScheme =
    when (current) {
        ComposeMapColorScheme.LIGHT -> ComposeMapColorScheme.DARK

        ComposeMapColorScheme.DARK -> ComposeMapColorScheme.LIGHT

        ComposeMapColorScheme.FOLLOW_SYSTEM -> if (systemInDarkTheme) {
            ComposeMapColorScheme.LIGHT
        } else {
            ComposeMapColorScheme.DARK
        }
    }

@Preview
@Composable
fun GoogleMapViewPreview() {
    MapsComposeSampleTheme {
        GoogleMapView(Modifier.fillMaxSize())
    }
}
