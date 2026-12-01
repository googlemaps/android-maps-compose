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

package com.google.maps.android.compose.widgets

import android.graphics.Point
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.Projection
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.compose.CameraPositionState
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.robolectric.annotation.EnableMapsShadows
import com.google.maps.android.robolectric.ktx.createTestMap
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Adversarial and edge-case tests for [calculateDistance], [ScaleBar], and [DisappearingScaleBar].
 *
 * Targets real failure modes beyond basic smoke checks: antimeridian wrapping, odd pixel widths
 * and high screen densities, degenerate/extreme map geometry, live `GoogleMap` binding and
 * `derivedStateOf` reactivity, `measureAtCenter` divergence across latitudes, and timer
 * cancellation/interruption in [DisappearingScaleBar].
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
@EnableMapsShadows
internal class ScaleBarAdversarialTest {

    @get:Rule
    internal val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
        createAndroidComposeRule<ComponentActivity>()

    @Test
    internal fun calculateDistance_antimeridianCrossing_measuresShortSpanNotWorldWrap() {
        val projection = mockk<Projection>()
        every { projection.fromScreenLocation(Point(0, 0)) } returns LatLng(0.0, 179.999)
        every { projection.fromScreenLocation(Point(100, 0)) } returns LatLng(0.0, -179.999)

        val result = calculateDistance(
            projection = projection,
            width = 100.dp,
            density = Density(1f, 1f),
        )

        // 0.002 deg across the antimeridian at the equator is ~222.39 m; 8/9 of that is ~197 m.
        // A naive longitude-subtraction bug would measure ~39,999 km instead.
        assertThat(result).isEqualTo(197)
    }

    @Test
    internal fun calculateDistance_oddWidthAndHighDensity_preservesExactPixelSpan() {
        val target = LatLng(0.0, 0.0)
        val center = Point(500, 400)

        // Odd defaultWidth (65.dp at 1x density): half = 32, so span MUST be [468, 533] (65 px),
        // not [468, 532] (64 px). Using a strict mock ensures off-by-1 coordinates fail immediately.
        val oddProjection = mockk<Projection>()
        every { oddProjection.toScreenLocation(target) } returns center
        every { oddProjection.fromScreenLocation(Point(468, 400)) } returns LatLng(0.0, 0.0)
        every { oddProjection.fromScreenLocation(Point(533, 400)) } returns LatLng(0.0, 0.001)

        val oddResult = calculateDistance(
            projection = oddProjection,
            width = 65.dp,
            density = Density(1f, 1f),
            target = target,
        )

        assertThat(oddResult).isEqualTo(98)
        verify(exactly = 1) { oddProjection.fromScreenLocation(Point(468, 400)) }
        verify(exactly = 1) { oddProjection.fromScreenLocation(Point(533, 400)) }

        // High density (3x): 100.dp == 300 px -> centered span [350, 650], producing 3x the distance.
        val density3Projection = mockk<Projection>()
        every { density3Projection.toScreenLocation(target) } returns center
        every { density3Projection.fromScreenLocation(Point(350, 400)) } returns LatLng(0.0, 0.0)
        every { density3Projection.fromScreenLocation(Point(650, 400)) } returns LatLng(0.0, 0.003)

        val density3Result = calculateDistance(
            projection = density3Projection,
            width = 100.dp,
            density = Density(3f, 1f),
            target = target,
        )

        // 0.003 deg at equator is ~333.58 m; 8/9 is ~296 m.
        assertThat(density3Result).isEqualTo(296)
    }

    @Test
    internal fun calculateDistance_zeroAndSubPixelWidth_returnsZero() {
        val projection = mockk<Projection>()
        val target = LatLng(37.7749, -122.4194)
        every { projection.toScreenLocation(target) } returns Point(200, 200)
        every { projection.fromScreenLocation(Point(200, 200)) } returns target
        every { projection.fromScreenLocation(Point(0, 0)) } returns target

        assertThat(
            calculateDistance(projection, width = 0.dp, density = Density(1f, 1f), target = target),
        ).isEqualTo(0)

        assertThat(
            calculateDistance(projection, width = 1.dp, density = Density(0.5f, 1f), target = null),
        ).isEqualTo(0)
    }

    @Test
    internal fun calculateDistance_extremeZoomAndNearPolarLatitude_staysFiniteAndMonotonic() {
        val density = Density(1f, 1f)
        val width = 100.dp
        val equator = LatLng(0.0, 0.0)
        val nearPole = LatLng(85.0, 0.0)

        val zoom2Map = createTestMap(width = 1000, height = 1000).apply {
            moveCamera(CameraUpdateFactory.newLatLngZoom(equator, 2f))
        }
        val zoom12Map = createTestMap(width = 1000, height = 1000).apply {
            moveCamera(CameraUpdateFactory.newLatLngZoom(equator, 12f))
        }
        val zoom18Map = createTestMap(width = 1000, height = 1000).apply {
            moveCamera(CameraUpdateFactory.newLatLngZoom(equator, 18f))
        }
        val nearPoleMap = createTestMap(width = 1000, height = 1000).apply {
            moveCamera(CameraUpdateFactory.newLatLngZoom(nearPole, 12f))
        }

        val zoom2Distance = calculateDistance(zoom2Map.projection, width, density, target = equator)
        val zoom12Distance = calculateDistance(zoom12Map.projection, width, density, target = equator)
        val zoom18Distance = calculateDistance(zoom18Map.projection, width, density, target = equator)
        val nearPoleDistance = calculateDistance(nearPoleMap.projection, width, density, target = nearPole)

        // Continental zoom 2 must remain positive without Int overflow.
        assertThat(zoom2Distance).isGreaterThan(1_000_000)
        // Zooming in must strictly decrease the ground distance represented by the same bar width.
        assertThat(zoom2Distance).isGreaterThan(zoom12Distance)
        assertThat(zoom12Distance).isGreaterThan(zoom18Distance)
        assertThat(zoom18Distance).isGreaterThan(0)
        // At 85 deg latitude, cos(85 deg) ~= 0.087, so zoom 12 distance is < 10% of equator (~296 m).
        assertThat(nearPoleDistance).isIn(200..400)
    }

    @Test
    internal fun scaleBar_boundToGoogleMap_rendersRealDistanceAndUpdatesOnZoomAndPan() {
        val cameraState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(LatLng(0.0, 0.0), 12f),
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.size(400.dp)) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraState,
                )
                ScaleBar(
                    modifier = Modifier.testTag("scaleBar"),
                    width = 100.dp,
                    cameraPositionState = cameraState,
                )
            }
        }

        composeTestRule.waitForIdle()
        val equatorZoom12Labels = readScaleBarTexts("scaleBar")
        assertThat(equatorZoom12Labels).doesNotContain("0 m")
        assertThat(equatorZoom12Labels).doesNotContain("0 ft")
        assertThat(equatorZoom12Labels.any { it.endsWith(" km") }).isTrue()
        assertThat(equatorZoom12Labels.any { it.endsWith(" mi") }).isTrue()

        // Zoom in to street level (zoom 17): labels must reactively transition from km/mi to m/ft.
        Snapshot.withMutableSnapshot {
            cameraState.position = CameraPosition.fromLatLngZoom(LatLng(0.0, 0.0), 17f)
        }
        composeTestRule.waitForIdle()
        val streetLevelLabels = readScaleBarTexts("scaleBar")
        assertThat(streetLevelLabels).doesNotContain("0 m")
        assertThat(streetLevelLabels.any { it.endsWith(" m") }).isTrue()
        assertThat(streetLevelLabels.any { it.endsWith(" ft") }).isTrue()

        // Pan to 60 deg latitude at zoom 12: displayed metric distance must shrink (~half of equator).
        Snapshot.withMutableSnapshot {
            cameraState.position = CameraPosition.fromLatLngZoom(LatLng(60.0, 0.0), 12f)
        }
        composeTestRule.waitForIdle()
        val highLatZoom12Labels = readScaleBarTexts("scaleBar")
        val equatorKm = parseLeadingNumber(equatorZoom12Labels.first { it.endsWith(" km") })
        val highLatKm = parseLeadingNumber(highLatZoom12Labels.first { it.endsWith(" km") })
        assertThat(highLatKm).isLessThan(equatorKm * 0.6)
        assertThat(highLatKm).isGreaterThan(equatorKm * 0.4)
    }

    @Test
    internal fun scaleBar_projectionTransitionNullToBound_updatesFromZeroFallbackToRealLabels() {
        val cameraState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(LatLng(0.0, 0.0), 12f),
        )
        var attachMap by mutableStateOf(false)

        composeTestRule.setContent {
            Box(modifier = Modifier.size(400.dp)) {
                if (attachMap) {
                    GoogleMap(
                        modifier = Modifier.fillMaxSize(),
                        cameraPositionState = cameraState,
                    )
                }
                ScaleBar(
                    modifier = Modifier.testTag("scaleBar"),
                    width = 100.dp,
                    cameraPositionState = cameraState,
                )
            }
        }

        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()
        composeTestRule.onNodeWithText("0 ft").assertIsDisplayed()

        // Attach the GoogleMap without changing cameraState.position; ScaleBar must observe the
        // non-null projection and replace the 0 fallback with real formatted distances.
        attachMap = true
        composeTestRule.waitForIdle()

        assertThat(composeTestRule.onAllNodesWithText("0 m").fetchSemanticsNodes()).isEmpty()
        val boundLabels = readScaleBarTexts("scaleBar")
        assertThat(boundLabels.any { it.endsWith(" km") }).isTrue()
        assertThat(boundLabels.any { it.endsWith(" mi") }).isTrue()
    }

    @Test
    internal fun scaleBar_measureAtCenterTrueVsFalse_divergesWhenTopEdgeDiffersInLatitude() {
        // At zoom 3 centered on the equator, the top edge of a tall viewport lies at a much higher
        // northern latitude than the center, so Web Mercator cos(lat) foreshortening makes the
        // top-edge distance substantially smaller than the center distance.
        val cameraState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(LatLng(0.0, 0.0), 3f),
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.size(600.dp)) {
                GoogleMap(
                    modifier = Modifier.fillMaxSize(),
                    cameraPositionState = cameraState,
                )
                ScaleBar(
                    modifier = Modifier.testTag("centerScale"),
                    width = 100.dp,
                    cameraPositionState = cameraState,
                    measureAtCenter = true,
                )
                ScaleBar(
                    modifier = Modifier.testTag("topEdgeScale"),
                    width = 100.dp,
                    cameraPositionState = cameraState,
                    measureAtCenter = false,
                )
            }
        }

        composeTestRule.waitForIdle()
        val centerKm = parseLeadingNumber(readScaleBarTexts("centerScale").first { it.endsWith(" km") })
        val topEdgeKm = parseLeadingNumber(readScaleBarTexts("topEdgeScale").first { it.endsWith(" km") })

        assertThat(topEdgeKm).isGreaterThan(0.0)
        assertThat(centerKm).isGreaterThan(topEdgeKm)
    }

    @Test
    internal fun disappearingScaleBar_rapidCameraMoves_cancelsPreviousTimerAndResetsWindow() {
        composeTestRule.mainClock.autoAdvance = false
        val cameraState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 10f),
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                DisappearingScaleBar(
                    cameraPositionState = cameraState,
                    visibilityDurationMillis = 1_000,
                )
            }
        }

        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()

        // Advance 700 ms (before the 1,000 ms timeout) and trigger a new camera move.
        composeTestRule.mainClock.advanceTimeBy(700L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()

        Snapshot.withMutableSnapshot {
            cameraState.position = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 12f)
        }
        composeTestRule.mainClock.advanceTimeByFrame()

        // Advance 600 ms (total 1,300 ms — past the original 1,000 ms deadline). Because the second
        // move cancelled the first LaunchedEffect, the scale bar must STILL be displayed.
        composeTestRule.mainClock.advanceTimeBy(600L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()

        // Advance past the reset 1,000 ms window + exit fade; now it must disappear.
        composeTestRule.mainClock.advanceTimeBy(1_500L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertDoesNotExist()
    }

    @Test
    internal fun disappearingScaleBar_cameraMoveDuringExitFade_recoversVisibility() {
        composeTestRule.mainClock.autoAdvance = false
        val cameraState = CameraPositionState(
            position = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 10f),
        )

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                DisappearingScaleBar(
                    cameraPositionState = cameraState,
                    visibilityDurationMillis = 1_000,
                )
            }
        }

        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()

        // Advance slightly past visibilityDurationMillis so the exit fadeOut animation is in-flight.
        composeTestRule.mainClock.advanceTimeBy(1_050L)
        composeTestRule.mainClock.advanceTimeByFrame()

        // Interrupt the fade-out with a new camera movement.
        Snapshot.withMutableSnapshot {
            cameraState.position = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 14f)
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(500L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertIsDisplayed()

        // Once the new duration finishes, it must hide cleanly.
        composeTestRule.mainClock.advanceTimeBy(1_500L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertDoesNotExist()
    }

    @Test
    internal fun disappearingScaleBar_zeroDurationAndEqualPositionUpdate_staysHidden() {
        composeTestRule.mainClock.autoAdvance = false
        val initialPosition = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 10f)
        val cameraState = CameraPositionState(position = initialPosition)

        composeTestRule.setContent {
            Box(modifier = Modifier.fillMaxSize()) {
                DisappearingScaleBar(
                    cameraPositionState = cameraState,
                    visibilityDurationMillis = 0,
                )
            }
        }

        // With 0 ms duration, advancing past the exit fade must hide without crashing.
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(1_000L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertDoesNotExist()

        // Re-assigning an equal CameraPosition must not re-trigger the LaunchedEffect.
        Snapshot.withMutableSnapshot {
            cameraState.position = CameraPosition.fromLatLngZoom(LatLng(37.7749, -122.4194), 10f)
        }
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.mainClock.advanceTimeBy(200L)
        composeTestRule.mainClock.advanceTimeByFrame()
        composeTestRule.onNodeWithText("0 m").assertDoesNotExist()
    }

    private fun readScaleBarTexts(tag: String): List<String> {
        val node = composeTestRule.onNodeWithTag(tag, useUnmergedTree = true).fetchSemanticsNode()
        return collectTexts(node)
    }

    private fun collectTexts(node: SemanticsNode): List<String> {
        val own = node.config.getOrNull(SemanticsProperties.Text)?.map { it.text }.orEmpty()
        return own + node.children.flatMap { collectTexts(it) }
    }

    private fun parseLeadingNumber(label: String): Double = label.substringBefore(' ').toDouble()
}
