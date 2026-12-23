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

import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertThat
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Before
import org.junit.Test

/**
 * Regression tests for https://github.com/googlemaps/android-maps-compose/issues/52.
 *
 * The Maps SDK throws "Camera stopped during a cancellation" if [GoogleMap.stopAnimation] is
 * invoked re-entrantly from inside [GoogleMap.CancelableCallback.onCancel]. When
 * [CameraPositionState.animate] resumes synchronously on cancellation (e.g. on an immediate
 * dispatcher or unconfined resumption), its `finally` block must not call `stopAnimation()`
 * when the Maps SDK has already ended the animation via `onCancel()` or `onFinish()`.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class CameraPositionStateAnimateCancellationTest {

    private lateinit var map: GoogleMap
    private lateinit var state: CameraPositionState
    private lateinit var defaultUpdate: CameraUpdate

    @Before
    internal fun setUp() {
        defaultUpdate = mockk()
        val initialPositionUpdate: CameraUpdate = mockk()
        mockkStatic(CameraUpdateFactory::class)
        every { CameraUpdateFactory.newCameraPosition(any()) } returns initialPositionUpdate

        map = mockk(relaxed = true)
        state = CameraPositionState()
        state.setMap(map)
    }

    @After
    internal fun tearDown() {
        unmockkStatic(CameraUpdateFactory::class)
    }

    @Test
    internal fun animate_whenMapsSdkCancelsAnimation_doesNotCallStopAnimationDuringOnCancel() =
        runTest(UnconfinedTestDispatcher()) {
            val callbackSlot = slot<GoogleMap.CancelableCallback>()
            var isCancelling = false

            every { map.animateCamera(any(), capture(callbackSlot)) } returns Unit
            every { map.stopAnimation() } answers {
                if (isCancelling) {
                    throw IllegalStateException("Camera stopped during a cancellation")
                }
            }

            var caughtCancellation: CancellationException? = null
            val job = launch {
                try {
                    state.animate(defaultUpdate)
                } catch (e: CancellationException) {
                    caughtCancellation = e
                    throw e
                }
            }

            assertThat(callbackSlot.isCaptured).isTrue()

            // Simulate the Maps SDK cancelling the animation (e.g. user taps the map).
            isCancelling = true
            try {
                callbackSlot.captured.onCancel()
            } finally {
                isCancelling = false
            }

            assertThat(job.isCancelled).isTrue()
            assertThat(caughtCancellation).isNotNull()
            verify(exactly = 0) { map.stopAnimation() }
        }

    @Test
    internal fun animateWithDuration_whenMapsSdkCancelsAnimation_doesNotCallStopAnimation() =
        runTest(UnconfinedTestDispatcher()) {
            val callbackSlot = slot<GoogleMap.CancelableCallback>()
            var isCancelling = false

            every { map.animateCamera(any(), any(), capture(callbackSlot)) } returns Unit
            every { map.stopAnimation() } answers {
                if (isCancelling) {
                    throw IllegalStateException("Camera stopped during a cancellation")
                }
            }

            val job = launch {
                state.animate(defaultUpdate, durationMs = 500)
            }

            assertThat(callbackSlot.isCaptured).isTrue()

            isCancelling = true
            try {
                callbackSlot.captured.onCancel()
            } finally {
                isCancelling = false
            }

            assertThat(job.isCancelled).isTrue()
            verify(exactly = 0) { map.stopAnimation() }
        }

    @Test
    internal fun animate_whenMapsSdkCancelsAnimationAsynchronously_doesNotCallStopAnimation() =
        runTest(StandardTestDispatcher()) {
            val callbackSlot = slot<GoogleMap.CancelableCallback>()
            every { map.animateCamera(any(), capture(callbackSlot)) } returns Unit

            val job = launch {
                state.animate(defaultUpdate)
            }
            advanceUntilIdle()
            assertThat(callbackSlot.isCaptured).isTrue()

            callbackSlot.captured.onCancel()
            advanceUntilIdle()

            assertThat(job.isCancelled).isTrue()
            verify(exactly = 0) { map.stopAnimation() }
        }

    @Test
    internal fun animate_whenMapsSdkFinishesAnimation_doesNotCallStopAnimation() = runTest(UnconfinedTestDispatcher()) {
        val callbackSlot = slot<GoogleMap.CancelableCallback>()
        every { map.animateCamera(any(), capture(callbackSlot)) } returns Unit

        val job = launch {
            state.animate(defaultUpdate)
        }
        assertThat(callbackSlot.isCaptured).isTrue()

        callbackSlot.captured.onFinish()

        assertThat(job.isCompleted).isTrue()
        assertThat(job.isCancelled).isFalse()
        verify(exactly = 0) { map.stopAnimation() }
    }

    @Test
    internal fun animate_whenPositionSetWhileAnimating_doesNotCallStopAnimationDuringOnCancel() =
        runTest(UnconfinedTestDispatcher()) {
            val callbackSlot = slot<GoogleMap.CancelableCallback>()
            var isCancelling = false

            every { map.animateCamera(any(), capture(callbackSlot)) } returns Unit
            every { map.moveCamera(any()) } answers {
                if (callbackSlot.isCaptured) {
                    isCancelling = true
                    try {
                        callbackSlot.captured.onCancel()
                    } finally {
                        isCancelling = false
                    }
                }
            }
            every { map.stopAnimation() } answers {
                if (isCancelling) {
                    throw IllegalStateException("Camera stopped during a cancellation")
                }
            }

            val job = launch {
                state.animate(defaultUpdate)
            }
            assertThat(callbackSlot.isCaptured).isTrue()

            state.position = CameraPosition.fromLatLngZoom(LatLng(37.422, -122.084), 12f)

            assertThat(job.isCancelled).isTrue()
            verify(exactly = 0) { map.stopAnimation() }
        }

    @Test
    internal fun animate_whenCoroutineCancelledExternally_callsStopAnimationOnce() =
        runTest(UnconfinedTestDispatcher()) {
            val callbackSlot = slot<GoogleMap.CancelableCallback>()
            var isCancelling = false

            every { map.animateCamera(any(), capture(callbackSlot)) } returns Unit
            every { map.stopAnimation() } answers {
                if (isCancelling) {
                    throw IllegalStateException("Camera stopped during a cancellation")
                }
                if (callbackSlot.isCaptured) {
                    isCancelling = true
                    try {
                        callbackSlot.captured.onCancel()
                    } finally {
                        isCancelling = false
                    }
                }
            }

            val job = launch {
                state.animate(defaultUpdate)
            }
            assertThat(callbackSlot.isCaptured).isTrue()

            job.cancel()

            assertThat(job.isCancelled).isTrue()
            verify(exactly = 1) { map.stopAnimation() }
        }

    @Test
    internal fun animate_whenSupersededBySecondAnimate_doesNotStopSecondAnimation() =
        runTest(UnconfinedTestDispatcher()) {
            val callbacks = mutableListOf<GoogleMap.CancelableCallback>()
            var isCancelling = false

            every { map.animateCamera(any(), any<GoogleMap.CancelableCallback>()) } answers {
                val previous = callbacks.lastOrNull()
                val next = secondArg<GoogleMap.CancelableCallback>()
                callbacks += next
                if (previous != null) {
                    isCancelling = true
                    try {
                        previous.onCancel()
                    } finally {
                        isCancelling = false
                    }
                }
            }
            every { map.stopAnimation() } answers {
                if (isCancelling) {
                    throw IllegalStateException("Camera stopped during a cancellation")
                }
            }

            val firstJob = launch { state.animate(defaultUpdate) }
            val secondJob = launch { state.animate(defaultUpdate) }

            assertThat(firstJob.isCancelled).isTrue()
            assertThat(secondJob.isActive).isTrue()
            verify(exactly = 0) { map.stopAnimation() }

            callbacks.last().onFinish()
            assertThat(secondJob.isCompleted).isTrue()
            assertThat(secondJob.isCancelled).isFalse()
            verify(exactly = 0) { map.stopAnimation() }
        }

    @Test
    internal fun animate_inLiteMode_doesNotCallStopAnimation() = runTest(UnconfinedTestDispatcher()) {
        state.isLiteMode = true

        state.animate(defaultUpdate)

        verify(exactly = 1) { map.moveCamera(defaultUpdate) }
        verify(exactly = 0) { map.stopAnimation() }
    }

    @Test
    internal fun animate_queuedBeforeAttachToLiteModeMap_usesMoveCameraAndResetsOnDetach() =
        runTest(UnconfinedTestDispatcher()) {
            val unboundState = CameraPositionState()
            val animateJob = launch { unboundState.animate(defaultUpdate) }
            assertThat(animateJob.isCompleted).isFalse()

            unboundState.setMap(map, isLiteMode = true)

            assertThat(animateJob.isCompleted).isTrue()
            assertThat(unboundState.isLiteMode).isTrue()
            verify(exactly = 1) { map.moveCamera(defaultUpdate) }
            verify(exactly = 0) { map.animateCamera(any(), any(), any()) }
            verify(exactly = 0) { map.animateCamera(any(), any()) }

            unboundState.setMap(null)
            assertThat(unboundState.isLiteMode).isFalse()
        }
}
