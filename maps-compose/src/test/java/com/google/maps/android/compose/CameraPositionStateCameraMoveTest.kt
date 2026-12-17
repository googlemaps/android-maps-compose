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

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.ObserverHandle
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat
import com.google.maps.android.robolectric.MapsRobolectricTestRunner
import com.google.maps.android.robolectric.createTestMap
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Checks that a moving camera only writes snapshot state on every frame while something reads
 * [CameraPositionState.position] (#1097).
 */
@RunWith(MapsRobolectricTestRunner::class)
@Config(sdk = [34])
internal class CameraPositionStateCameraMoveTest {

    @get:Rule
    internal val composeTestRule = createComposeRule()

    private lateinit var googleMap: GoogleMap

    private val start: CameraPosition = CameraPosition.fromLatLngZoom(LatLng(48.85, 2.35), 12f)

    // Snapshot apply notifications that contained a change, one per simulated frame at most.
    private var framesWithStateChanges = 0
    private var applyObserver: ObserverHandle? = null

    @Before
    internal fun setUp() {
        googleMap = createTestMap()
    }

    @After
    internal fun tearDown() {
        applyObserver?.dispose()
    }

    private fun startCountingSnapshotChanges() {
        Snapshot.sendApplyNotifications()
        framesWithStateChanges = 0
        applyObserver = Snapshot.registerApplyObserver { changed, _ ->
            if (changed.isNotEmpty()) framesWithStateChanges++
        }
    }

    private fun frame(index: Int): CameraPosition =
        CameraPosition.fromLatLngZoom(LatLng(48.85 + (index + 1) * 0.001, 2.35), 12f)

    @Test
    internal fun unobservedPosition_moveDoesNotWriteSnapshotStatePerFrame() {
        val state = CameraPositionState(start)
        state.setMap(googleMap)
        startCountingSnapshotChanges()

        repeat(FRAMES) { i ->
            state.onCameraMove(frame(i))
            Snapshot.sendApplyNotifications()
        }

        // Main wrote position state on all 120 frames; nothing reads it here, so no frame does.
        assertThat(framesWithStateChanges).isEqualTo(0)
        // A plain read still sees the live position mid-gesture.
        assertThat(state.position).isEqualTo(frame(FRAMES - 1))

        state.onCameraIdle(frame(FRAMES - 1))
        Snapshot.sendApplyNotifications()

        assertThat(state.rawPosition).isEqualTo(frame(FRAMES - 1))
        assertThat(state.position).isEqualTo(frame(FRAMES - 1))
    }

    @Test
    internal fun singleRead_triggersAtMostOneWrite() {
        val state = CameraPositionState(start)
        state.setMap(googleMap)
        startCountingSnapshotChanges()

        // A one-off read, for example from a click handler.
        state.position
        repeat(FRAMES) { i ->
            state.onCameraMove(frame(i))
            Snapshot.sendApplyNotifications()
        }

        assertThat(framesWithStateChanges).isEqualTo(1)
    }

    @Test
    internal fun settledPosition_isPublishedOnIdle() {
        val state = CameraPositionState(start)
        state.setMap(googleMap)
        startCountingSnapshotChanges()

        repeat(FRAMES) { i -> state.onCameraMove(frame(i)) }
        Snapshot.sendApplyNotifications()
        assertThat(framesWithStateChanges).isEqualTo(0)

        state.onCameraIdle(frame(FRAMES))
        Snapshot.sendApplyNotifications()

        assertThat(framesWithStateChanges).isEqualTo(1)
        assertThat(state.rawPosition).isEqualTo(frame(FRAMES))
    }

    @Test
    internal fun unbindingMidMove_publishesLastMovingPosition() {
        val state = CameraPositionState(start)
        state.setMap(googleMap)

        state.onCameraMove(frame(1))
        state.onCameraMove(frame(2))
        state.setMap(null)

        assertThat(state.rawPosition).isEqualTo(frame(2))
        assertThat(state.position).isEqualTo(frame(2))
        assertThat(state.isMoving).isFalse()
    }

    @Test
    internal fun settingPositionWhileUnbound_overridesMovingPosition() {
        val state = CameraPositionState(start)
        state.setMap(googleMap)
        state.onCameraMove(frame(1))
        state.setMap(null)

        state.position = frame(5)

        assertThat(state.position).isEqualTo(frame(5))
    }

    @Test
    internal fun compositionReadingPosition_recomposesOnEveryFrame() {
        val state = CameraPositionState(start)
        var recompositions = 0
        var lastSeen: CameraPosition? = null
        composeTestRule.setContent {
            val position = state.position
            SideEffect {
                recompositions++
                lastSeen = position
            }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()
        val initialRecompositions = recompositions

        repeat(FRAMES) { i ->
            composeTestRule.runOnIdle { state.onCameraMove(frame(i)) }
            composeTestRule.waitForIdle()
        }

        assertThat(recompositions - initialRecompositions).isEqualTo(FRAMES)
        assertThat(lastSeen).isEqualTo(frame(FRAMES - 1))
    }

    @Test
    internal fun derivedStateReadingPosition_keepsTrackingEveryFrame() {
        val state = CameraPositionState(start)
        var lastLatitude = 0.0
        composeTestRule.setContent {
            val latitude by remember { derivedStateOf { state.position.target.latitude } }
            val current = latitude
            SideEffect { lastLatitude = current }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }

        repeat(FRAMES) { i ->
            composeTestRule.runOnIdle { state.onCameraMove(frame(i)) }
            composeTestRule.waitForIdle()
            assertThat(lastLatitude).isEqualTo(frame(i).target.latitude)
        }
    }

    @Test
    internal fun compositionNotReadingPosition_isNotInvalidatedByMoves() {
        val state = CameraPositionState(start)
        var moving = false
        composeTestRule.setContent {
            // Reads isMoving only, like Clustering does.
            moving = state.isMoving
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle { startCountingSnapshotChanges() }

        composeTestRule.runOnIdle {
            state.cameraMoveStartedReason = CameraMoveStartedReason.GESTURE
            state.isMoving = true
        }
        repeat(FRAMES) { i ->
            composeTestRule.runOnIdle { state.onCameraMove(frame(i)) }
            composeTestRule.waitForIdle()
        }
        composeTestRule.runOnIdle {
            state.isMoving = false
            state.onCameraIdle(frame(FRAMES - 1))
        }
        composeTestRule.waitForIdle()

        // One change when the gesture starts and one when it settles, none per frame.
        assertThat(framesWithStateChanges).isEqualTo(2)
        assertThat(moving).isFalse()
        assertThat(state.cameraMoveStartedReason).isEqualTo(CameraMoveStartedReason.GESTURE)
        assertThat(state.position).isEqualTo(frame(FRAMES - 1))
    }

    // The tests below deliver several camera frames between recompositions, as happens when the
    // map reports frames faster than composition runs, so readers do not resubscribe after every
    // frame.

    @Test
    internal fun reader_handedIntermediateFrame_isInvalidatedWhenCameraReturnsToEarlierFrame() {
        val state = CameraPositionState(start)
        var lastSeen: CameraPosition? = null
        composeTestRule.setContent {
            val position = state.position
            SideEffect { lastSeen = position }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()

        // frame(1) is written; frame(2) arrives before the reader recomposes, so it is not.
        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.onCameraMove(frame(2))
        }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(2))

        // The camera comes back to frame(1), for example when panning into a bounds edge, and
        // settles there.
        composeTestRule.runOnIdle { state.onCameraMove(frame(1)) }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(1))

        composeTestRule.runOnIdle { state.onCameraIdle(frame(1)) }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(1))
        assertThat(state.position).isEqualTo(frame(1))
    }

    @Test
    internal fun reader_handedIntermediateFrame_isInvalidatedWhenCameraSettlesOnWrittenFrame() {
        val state = CameraPositionState(start)
        var lastSeen: CameraPosition? = null
        composeTestRule.setContent {
            val position = state.position
            SideEffect { lastSeen = position }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.onCameraMove(frame(2))
        }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(2))

        // Settles directly on the value that was last written to snapshot state.
        composeTestRule.runOnIdle { state.onCameraIdle(frame(1)) }
        composeTestRule.waitForIdle()

        assertThat(lastSeen).isEqualTo(frame(1))
    }

    @Test
    internal fun reader_handedIntermediateFrame_isInvalidatedWhenUnboundOnWrittenFrame() {
        val state = CameraPositionState(start)
        var lastSeen: CameraPosition? = null
        composeTestRule.setContent {
            val position = state.position
            SideEffect { lastSeen = position }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.onCameraMove(frame(2))
        }
        composeTestRule.waitForIdle()
        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.setMap(null)
        }
        composeTestRule.waitForIdle()

        assertThat(lastSeen).isEqualTo(frame(1))
        assertThat(state.position).isEqualTo(frame(1))
    }

    @Test
    internal fun compositionReadingPosition_seesLatestFrameWhenFramesAreCoalesced() {
        val state = CameraPositionState(start)
        var lastSeen: CameraPosition? = null
        composeTestRule.setContent {
            val position = state.position
            SideEffect { lastSeen = position }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()

        for (batch in 0 until BATCHES) {
            composeTestRule.runOnIdle {
                repeat(FRAMES_PER_BATCH) { i -> state.onCameraMove(frame(batch * FRAMES_PER_BATCH + i)) }
            }
            composeTestRule.waitForIdle()
            assertThat(lastSeen).isEqualTo(frame((batch + 1) * FRAMES_PER_BATCH - 1))
        }

        // Go back over earlier frames, ending on one that was written mid-batch, then settle.
        composeTestRule.runOnIdle {
            state.onCameraMove(frame(FRAMES_PER_BATCH))
            state.onCameraMove(frame(0))
        }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(0))
        composeTestRule.runOnIdle { state.onCameraIdle(frame(0)) }
        composeTestRule.waitForIdle()
        assertThat(lastSeen).isEqualTo(frame(0))
    }

    @Test
    internal fun derivedStateReadingPosition_seesLatestFrameWhenFramesAreCoalesced() {
        val state = CameraPositionState(start)
        var lastLatitude = 0.0
        composeTestRule.setContent {
            val latitude by remember { derivedStateOf { state.position.target.latitude } }
            val current = latitude
            SideEffect { lastLatitude = current }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.onCameraMove(frame(2))
        }
        composeTestRule.waitForIdle()
        assertThat(lastLatitude).isEqualTo(frame(2).target.latitude)

        composeTestRule.runOnIdle { state.onCameraMove(frame(1)) }
        composeTestRule.waitForIdle()
        assertThat(lastLatitude).isEqualTo(frame(1).target.latitude)

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(3))
            state.onCameraMove(frame(4))
            state.onCameraMove(frame(1))
            state.onCameraIdle(frame(1))
        }
        composeTestRule.waitForIdle()
        assertThat(lastLatitude).isEqualTo(frame(1).target.latitude)
    }

    @Test
    internal fun snapshotFlowCollectingPosition_seesLatestFrameWhenFramesAreCoalesced() {
        val state = CameraPositionState(start)
        var lastCollected: CameraPosition? = null
        composeTestRule.setContent {
            LaunchedEffect(state) {
                snapshotFlow { state.position }.collect { lastCollected = it }
            }
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.waitForIdle()
        assertThat(lastCollected).isEqualTo(start)

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(1))
            state.onCameraMove(frame(2))
        }
        composeTestRule.waitForIdle()
        assertThat(lastCollected).isEqualTo(frame(2))

        composeTestRule.runOnIdle { state.onCameraMove(frame(1)) }
        composeTestRule.waitForIdle()
        assertThat(lastCollected).isEqualTo(frame(1))

        composeTestRule.runOnIdle {
            state.onCameraMove(frame(3))
            state.onCameraMove(frame(4))
        }
        composeTestRule.waitForIdle()
        assertThat(lastCollected).isEqualTo(frame(4))

        composeTestRule.runOnIdle { state.onCameraIdle(frame(3)) }
        composeTestRule.waitForIdle()
        assertThat(lastCollected).isEqualTo(frame(3))
    }

    @Test
    internal fun readerUpToDate_repeatedEqualFramesDoNotWriteSnapshotState() {
        val state = CameraPositionState(start)
        var recompositions = 0
        composeTestRule.setContent {
            val position = state.position
            SideEffect { recompositions++ }
            check(position.zoom > 0f)
        }
        composeTestRule.runOnIdle { state.setMap(googleMap) }
        composeTestRule.runOnIdle { state.onCameraMove(frame(1)) }
        composeTestRule.waitForIdle()
        val recompositionsBefore = recompositions
        composeTestRule.runOnIdle { startCountingSnapshotChanges() }

        // Pinching at the maximum zoom reports the same position on every frame.
        repeat(FRAMES) {
            composeTestRule.runOnIdle { state.onCameraMove(frame(1)) }
            composeTestRule.waitForIdle()
        }

        assertThat(framesWithStateChanges).isEqualTo(0)
        assertThat(recompositions).isEqualTo(recompositionsBefore)
    }

    private companion object {
        const val FRAMES = 120
        const val BATCHES = 10
        const val FRAMES_PER_BATCH = 5
    }
}
