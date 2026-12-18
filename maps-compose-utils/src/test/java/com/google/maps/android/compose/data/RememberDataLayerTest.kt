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

package com.google.maps.android.compose.data

import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.AndroidComposeTestRule
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.rules.ActivityScenarioRule
import com.google.maps.android.compose.MapsComposeExperimentalApi
import com.google.maps.android.data.renderer.model.DataLayer
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FileNotFoundException
import java.io.IOException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
internal class RememberDataLayerTest {

    @get:Rule
    internal val composeTestRule: AndroidComposeTestRule<ActivityScenarioRule<ComponentActivity>, ComponentActivity> =
        createAndroidComposeRule<ComponentActivity>()

    @Test
    internal fun testRememberDataLayerStateRetainsPreviousLayerWhileLoadingAndClearsOnFailure() {
        val layerA = DataLayer(features = emptyList(), properties = mapOf("name" to "A"))
        val pendingFailureLoad = CompletableDeferred<DataLayer?>()
        val capturedErrors = mutableListOf<Throwable>()
        var currentSource by mutableStateOf("layer_a.geojson")
        var observedLayer: DataLayer? = null

        composeTestRule.setContent {
            observedLayer = rememberDataLayerState(
                currentSource,
                defaultErrorMessage = "Failed to load DataLayer from asset: $currentSource",
                onError = { capturedErrors += it },
            ) {
                when (currentSource) {
                    "layer_a.geojson" -> layerA
                    else -> pendingFailureLoad.await()
                }
            }
        }

        composeTestRule.waitForIdle()
        assertSame(layerA, observedLayer)
        assertTrue(capturedErrors.isEmpty())

        // Switch to a failing source: while loading, the previous layer stays visible (no flicker).
        currentSource = "broken.geojson"
        composeTestRule.waitForIdle()
        assertSame(layerA, observedLayer)
        assertTrue(capturedErrors.isEmpty())

        // Once the new source fails, the stale previous layer is cleared and onError fires.
        pendingFailureLoad.complete(null)
        composeTestRule.waitForIdle()
        assertNull(observedLayer)
        assertEquals(1, capturedErrors.size)
        assertTrue(capturedErrors.single() is IllegalStateException)
        assertEquals(
            "Failed to load DataLayer from asset: broken.geojson",
            capturedErrors.single().message,
        )
    }

    @Test
    internal fun testRememberDataLayerStateRapidSourceSwitchCancelsPendingLoadWithoutClearing() {
        val layerA = DataLayer(features = emptyList(), properties = mapOf("name" to "A"))
        val layerC = DataLayer(features = emptyList(), properties = mapOf("name" to "C"))
        val observedHistory = mutableListOf<DataLayer?>()
        val capturedErrors = mutableListOf<Throwable>()
        var currentSource by mutableStateOf("layer_a.geojson")

        composeTestRule.setContent {
            val layer = rememberDataLayerState(
                currentSource,
                defaultErrorMessage = "Failed to load DataLayer from asset: $currentSource",
                onError = { capturedErrors += it },
            ) {
                when (currentSource) {
                    "layer_a.geojson" -> layerA
                    "slow_b.geojson" -> awaitCancellation()
                    else -> layerC
                }
            }
            observedHistory += layer
        }

        composeTestRule.waitForIdle()
        assertSame(layerA, observedHistory.last())

        // Start a slow load for B, then immediately switch to C before B completes.
        currentSource = "slow_b.geojson"
        composeTestRule.waitForIdle()
        assertSame(layerA, observedHistory.last())

        val historySizeBeforeSwitchToC = observedHistory.size
        currentSource = "layer_c.geojson"
        composeTestRule.waitForIdle()

        assertTrue(capturedErrors.isEmpty())
        assertSame(layerC, observedHistory.last())
        assertTrue(
            "Cancelled intermediate load should not flash null between layerA and layerC",
            observedHistory.drop(historySizeBeforeSwitchToC).none { it == null },
        )
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    internal fun testRememberDataLayerFromStreamLoadsAndReportsErrors() {
        val validGeoJson = """
            {
              "type": "FeatureCollection",
              "features": [
                {
                  "type": "Feature",
                  "id": "pt-1",
                  "geometry": { "type": "Point", "coordinates": [-122.084, 37.422] },
                  "properties": { "title": "Googleplex" }
                }
              ]
            }
        """.trimIndent()

        var sourceKey by mutableStateOf("valid")
        var observedLayer: DataLayer? = null
        val capturedErrors = mutableListOf<Throwable>()

        composeTestRule.setContent {
            observedLayer = rememberDataLayerFromStream(
                key = sourceKey,
                fileName = "places.geojson",
                ioDispatcher = Dispatchers.Unconfined,
                onError = { capturedErrors += it },
            ) {
                when (sourceKey) {
                    "valid" -> ByteArrayInputStream(validGeoJson.toByteArray())
                    else -> throw IOException("Stream failed")
                }
            }
        }

        composeTestRule.waitForIdle()
        assertNotNull(observedLayer)
        assertEquals(1, observedLayer?.features?.size)
        assertEquals("Googleplex", observedLayer?.features?.first()?.properties?.get("title"))
        assertTrue(capturedErrors.isEmpty())

        sourceKey = "broken"
        composeTestRule.waitForIdle()
        assertNull(observedLayer)
        assertEquals(1, capturedErrors.size)
        assertTrue(capturedErrors.single() is IOException)
    }

    @OptIn(MapsComposeExperimentalApi::class)
    @Test
    internal fun testRememberDataLayerFromUriLoadsFileAndReportsMissingUri() {
        val tempFile = File.createTempFile("sample_layer", ".geojson").apply {
            deleteOnExit()
            writeText(
                """
                {
                  "type": "FeatureCollection",
                  "features": [
                    {
                      "type": "Feature",
                      "id": "uri-pt-1",
                      "geometry": { "type": "Point", "coordinates": [103.87, 1.35] },
                      "properties": { "name": "Singapore" }
                    }
                  ]
                }
                """.trimIndent(),
            )
        }

        var currentUri by mutableStateOf(Uri.fromFile(tempFile))
        var observedLayer: DataLayer? = null
        val capturedErrors = mutableListOf<Throwable>()

        composeTestRule.setContent {
            observedLayer = rememberDataLayer(
                uri = currentUri,
                ioDispatcher = Dispatchers.Unconfined,
                onError = { capturedErrors += it },
            )
        }

        composeTestRule.waitForIdle()
        assertNotNull(observedLayer)
        assertEquals(1, observedLayer?.features?.size)
        assertEquals("Singapore", observedLayer?.features?.first()?.properties?.get("name"))
        assertTrue(capturedErrors.isEmpty())

        currentUri = Uri.fromFile(File(tempFile.parentFile, "does-not-exist.geojson"))
        composeTestRule.waitForIdle()
        assertNull(observedLayer)
        assertEquals(1, capturedErrors.size)
        assertTrue(capturedErrors.single() is FileNotFoundException)
    }
}
