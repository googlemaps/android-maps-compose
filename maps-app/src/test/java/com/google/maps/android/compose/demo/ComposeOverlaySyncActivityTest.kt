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

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class ComposeOverlaySyncActivityTest {

    @Test
    fun singleSampleReturnsZeroHz() {
        val meter = RollingRateMeter(windowNanos = 500_000_000L)

        assertThat(meter.record(1_000_000_000L)).isEqualTo(0f)
    }

    @Test
    fun measuresSixtyHzCallbacksAccurately() {
        val meter = RollingRateMeter(windowNanos = 500_000_000L)
        val stepNanos = 1_000_000_000L / 60L
        var hz = 0f

        for (i in 0 until 20) {
            hz = meter.record(i * stepNanos)
        }

        assertThat(hz).isWithin(1.0f).of(60f)
    }

    @Test
    fun measuresOneTwentyHzFramesAccurately() {
        val meter = RollingRateMeter(windowNanos = 500_000_000L)
        val stepNanos = 1_000_000_000L / 120L
        var hz = 0f

        for (i in 0 until 40) {
            hz = meter.record(i * stepNanos)
        }

        assertThat(hz).isWithin(1.5f).of(120f)
    }

    @Test
    fun prunesSamplesOutsideSlidingWindow() {
        val meter = RollingRateMeter(windowNanos = 200_000_000L)

        // Initial burst at 120 Hz.
        val fastStep = 1_000_000_000L / 120L
        for (i in 0 until 15) {
            meter.record(i * fastStep)
        }

        // Later burst at 60 Hz well past the 200 ms window.
        val slowStart = 1_000_000_000L
        val slowStep = 1_000_000_000L / 60L
        var hz = 0f
        for (i in 0 until 10) {
            hz = meter.record(slowStart + i * slowStep)
        }

        assertThat(hz).isWithin(1.0f).of(60f)
    }

    @Test
    fun resetClearsRecordedSamples() {
        val meter = RollingRateMeter(windowNanos = 500_000_000L)
        meter.record(0L)
        meter.record(16_666_666L)

        meter.reset()

        assertThat(meter.record(100_000_000L)).isEqualTo(0f)
    }

    @Test
    fun gapTrackerFirstSampleHasZeroGap() {
        val tracker = CallbackGapTracker(freezeThresholdMs = 100f)

        assertThat(tracker.record(1_000_000_000L)).isEqualTo(0f)
        assertThat(tracker.callbackCount).isEqualTo(1)
        assertThat(tracker.freezeCount).isEqualTo(0)
    }

    @Test
    fun gapTrackerTracksMaxGapAndFreezeCount() {
        val tracker = CallbackGapTracker(freezeThresholdMs = 100f)

        tracker.record(0L)
        tracker.record(16_000_000L) // 16 ms
        tracker.record(33_000_000L) // 17 ms
        tracker.record(283_000_000L) // 250 ms freeze
        tracker.record(300_000_000L) // 17 ms
        tracker.record(650_000_000L) // 350 ms freeze

        assertThat(tracker.maxGapMs).isWithin(0.1f).of(350f)
        assertThat(tracker.lastGapMs).isWithin(0.1f).of(350f)
        assertThat(tracker.callbackCount).isEqualTo(6)
        assertThat(tracker.freezeCount).isEqualTo(2)
    }

    @Test
    fun gapTrackerEndSessionPreventsIdleIntervalInflation() {
        val tracker = CallbackGapTracker(freezeThresholdMs = 100f)

        tracker.record(0L)
        tracker.record(20_000_000L) // 20 ms
        tracker.endSession()

        // 5 seconds of idle time before the next gesture callback should not inflate maxGapMs.
        tracker.record(5_020_000_000L)
        tracker.record(5_036_000_000L) // 16 ms

        assertThat(tracker.maxGapMs).isWithin(0.1f).of(20f)
        assertThat(tracker.freezeCount).isEqualTo(0)
    }

    @Test
    fun gapTrackerResetClearsAllMetrics() {
        val tracker = CallbackGapTracker(freezeThresholdMs = 100f)
        tracker.record(0L)
        tracker.record(300_000_000L)

        tracker.reset()

        assertThat(tracker.maxGapMs).isEqualTo(0f)
        assertThat(tracker.lastGapMs).isEqualTo(0f)
        assertThat(tracker.callbackCount).isEqualTo(0)
        assertThat(tracker.freezeCount).isEqualTo(0)
    }

    @Test
    fun parsePositioningModeHandlesNamesLabelsAndDefaults() {
        assertThat(parsePositioningMode("composition"))
            .isEqualTo(OverlayPositioningMode.COMPOSITION)
        assertThat(parsePositioningMode("Placement"))
            .isEqualTo(OverlayPositioningMode.PLACEMENT)
        assertThat(parsePositioningMode("GRAPHICS_LAYER"))
            .isEqualTo(OverlayPositioningMode.GRAPHICS_LAYER)
        assertThat(parsePositioningMode("GraphicsLayer"))
            .isEqualTo(OverlayPositioningMode.GRAPHICS_LAYER)
        assertThat(parsePositioningMode(null))
            .isEqualTo(OverlayPositioningMode.COMPOSITION)
        assertThat(parsePositioningMode("unknown"))
            .isEqualTo(OverlayPositioningMode.COMPOSITION)
    }
}
