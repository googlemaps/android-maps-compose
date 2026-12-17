// Copyright 2021 Google LLC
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

package com.google.maps.android.compose

import androidx.annotation.UiThread
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.StateFactoryMarker
import androidx.compose.runtime.staticCompositionLocalOf
import com.google.android.gms.maps.CameraUpdate
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.Projection
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.suspendCancellableCoroutine
import java.lang.Integer.MAX_VALUE
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Creates and remembers a [CameraPositionState] using [rememberSaveable].
 *
 * The camera position state is saved across configuration changes and process death,
 * ensuring the map retains its last position.
 *
 * @param init A lambda that is called when the [CameraPositionState] is first created to
 * configure its initial state, such as its position or zoom level.
 */
@Composable
public inline fun rememberCameraPositionState(
    crossinline init: CameraPositionState.() -> Unit = {},
): CameraPositionState = rememberSaveable(saver = CameraPositionState.Saver) {
    CameraPositionState().apply(init)
}

/**
 * Create and [rememberSaveable] a [CameraPositionState] using [CameraPositionState.Saver].
 * [init] will be called when the [CameraPositionState] is first created to configure its
 * initial state. Remember that the camera state can be applied when the map has been
 * loaded.
 */
@Deprecated(
    message = "The 'key' parameter is deprecated. " +
        "Please use the new `rememberCameraPositionState` function without a key.",
    replaceWith = ReplaceWith(
        "rememberCameraPositionState(init)",
        "com.google.maps.android.compose.rememberCameraPositionState",
    ),
)
// This deprecated overload exists to pass the custom `key` to rememberSaveable, so it keeps doing
// so until the overload itself is removed. Dropping the key here would silently change behaviour
// for apps that still call it.
@Suppress("DEPRECATION")
@Composable
public inline fun rememberCameraPositionState(
    key: String? = null,
    crossinline init: CameraPositionState.() -> Unit = {},
): CameraPositionState = rememberSaveable(key = key, saver = CameraPositionState.Saver) {
    CameraPositionState().apply(init)
}

/**
 * A state object that can be hoisted to control and observe the map's camera state.
 * A [CameraPositionState] may only be used by a single [GoogleMap] composable at a time
 * as it reflects instance state for a single view of a map.
 *
 * @param position the initial camera position
 */
public class CameraPositionState private constructor(
    position: CameraPosition = CameraPosition(LatLng(0.0, 0.0), 0f, 0f, 0f),
) {
    internal var isLiteMode: Boolean = false

    /**
     * Whether the camera is currently moving or not. This includes any kind of movement:
     * panning, zooming, or rotation.
     */
    public var isMoving: Boolean by mutableStateOf(false)
        internal set

    /**
     * The reason for the start of the most recent camera moment, or
     * [CameraMoveStartedReason.NO_MOVEMENT_YET] if the camera hasn't moved yet or
     * [CameraMoveStartedReason.UNKNOWN] if an unknown constant is received from the Maps SDK.
     */
    public var cameraMoveStartedReason: CameraMoveStartedReason by mutableStateOf(
        CameraMoveStartedReason.NO_MOVEMENT_YET,
    )
        internal set

    /**
     * Returns the current [Projection] to be used for converting between screen
     * coordinates and lat/lng.
     */
    public val projection: Projection?
        get() = map?.projection

    /**
     * The minimum zoom level for the currently bound map, or `null` if this state is not currently
     * bound to a [GoogleMap].
     */
    public val minZoomLevel: Float?
        get() = map?.minZoomLevel

    /**
     * The maximum zoom level for the currently bound map, or `null` if this state is not currently
     * bound to a [GoogleMap].
     */
    public val maxZoomLevel: Float?
        get() = map?.maxZoomLevel

    /**
     * Local source of truth for the current camera position.
     * While [map] is non-null this reflects the current position of [map] as it changes.
     * While [map] is null it reflects the last known map position, or the last value set by
     * explicitly setting [position].
     *
     * While the camera moves, this state is only written when [position] has been read since the
     * previous write (see [onCameraMove]), so that a moving camera does not invalidate the
     * snapshot system on every frame when nothing observes [position]. [movingPosition] holds the
     * latest position in the meantime.
     */
    internal var rawPosition by mutableStateOf(position)

    // The latest position reported by the bound map while the camera is moving, or null once the
    // camera has settled and [rawPosition] is up to date. Written on the main thread, read from
    // any thread through [position].
    @Volatile
    private var movingPosition: CameraPosition? = null

    // Whether [position] has been read since [rawPosition] was last written during a camera move.
    private val positionReadSinceLastWrite = AtomicBoolean(false)

    /**
     * Current position of the camera on the map.
     *
     * Reading [position] always returns the latest known camera position, including while the
     * camera is moving. Snapshot observers that read it (composition, layout, draw,
     * `derivedStateOf`, `snapshotFlow`) are notified on every camera frame while a gesture or
     * animation is in progress, as before.
     *
     * To keep panning smooth, the underlying snapshot state is only written on camera frames
     * when [position] has been read since the previous write. While nothing reads [position],
     * a moving camera does not write snapshot state on every frame; the state is updated once
     * the camera settles. One consequence: a read inside an explicitly taken snapshot (for
     * example [androidx.compose.runtime.snapshots.Snapshot.takeSnapshot]) during a camera move
     * returns the live camera position rather than the value captured when that snapshot was
     * taken.
     *
     * Setting [position] moves the bound map's camera immediately (see [move]); if no map is
     * bound yet, the value is applied when one is.
     */
    public var position: CameraPosition
        get() {
            positionReadSinceLastWrite.set(true)
            return latestPosition
        }
        set(value) {
            synchronized(lock) {
                val map = map
                movementOwner = null
                if (map == null) {
                    // An explicit position overrides any pending move or animation.
                    onMapChanged?.onCancelLocked()
                    onMapChanged = null
                    movingPosition = null
                    rawPosition = value
                } else {
                    map.moveCamera(CameraUpdateFactory.newCameraPosition(value))
                }
            }
        }

    /**
     * The latest known camera position. Unlike [position], reading this does not ask
     * [onCameraMove] to keep writing snapshot state, so internal one-off reads use it.
     */
    internal val latestPosition: CameraPosition
        get() {
            // Read movingPosition before rawPosition: onCameraIdle writes rawPosition before it
            // clears movingPosition, so a concurrent reader never sees a stale settled value.
            val moving = movingPosition
            val settled = rawPosition
            return moving ?: settled
        }

    /**
     * Called by the bound map on every camera frame while the camera moves.
     *
     * Writes [rawPosition] only if [position] was read since the previous write, so snapshot
     * observers of [position] are still notified on every frame, while a map nobody observes does
     * not invalidate the snapshot system on every frame (#1097).
     */
    internal fun onCameraMove(newPosition: CameraPosition) {
        movingPosition = newPosition
        // Only consume the read flag for a write that actually changes the state. A write of an
        // equal value does not invalidate readers, so they would not read again and set the flag.
        if (newPosition != rawPosition && positionReadSinceLastWrite.getAndSet(false)) {
            rawPosition = newPosition
        }
    }

    /**
     * Called by the bound map when the camera has settled. Always publishes [newPosition] to
     * snapshot state.
     */
    internal fun onCameraIdle(newPosition: CameraPosition) {
        rawPosition = newPosition
        movingPosition = null
    }

    // Used to perform side effects thread-safely.
    // Guards all mutable properties that are not `by mutableStateOf`.
    private val lock = Unit

    // The map currently associated with this CameraPositionState.
    // Guarded by `lock`.
    private var map: GoogleMap? by mutableStateOf(null)

    // An action to run when the map becomes available or unavailable.
    // represents a mutually exclusive mutation to perform while holding `lock`.
    // Guarded by `lock`.
    private var onMapChanged: OnMapChangedCallback? by mutableStateOf(null)

    /**
     * Set [onMapChanged] to [callback], invoking the current callback's
     * [OnMapChangedCallback.onCancelLocked] if one is present.
     */
    private fun doOnMapChangedLocked(callback: OnMapChangedCallback) {
        onMapChanged?.onCancelLocked()
        onMapChanged = callback
    }

    // A token representing the current owner of any ongoing motion in progress.
    // Used to determine if map animation should stop when calls to animate end.
    // Guarded by `lock`.
    private var movementOwner: Any? by mutableStateOf(null)

    /**
     * Used with [onMapChangedLocked] to execute one-time actions when a map becomes available
     * or is made unavailable. Cancellation is provided in order to resume suspended coroutines
     * that are awaiting the execution of one of these callbacks that will never come.
     */
    private fun interface OnMapChangedCallback {
        fun onMapChangedLocked(newMap: GoogleMap?)
        fun onCancelLocked() {}
    }

    // The current map is set and cleared by side effect.
    // There can be only one associated at a time.
    internal fun setMap(map: GoogleMap?) {
        synchronized(lock) {
            if (this.map == null && map == null) return
            if (this.map != null && map != null) {
                error("CameraPositionState may only be associated with one GoogleMap at a time")
            }
            this.map = map
            if (map == null) {
                isMoving = false
                // Publish the last position seen during a move that the map did not settle.
                movingPosition?.let { rawPosition = it }
                movingPosition = null
            } else {
                map.moveCamera(CameraUpdateFactory.newCameraPosition(latestPosition))
            }
            onMapChanged?.let {
                // Clear this first since the callback itself might set it again for later
                onMapChanged = null
                it.onMapChangedLocked(map)
            }
        }
    }

    /**
     * Animate the camera position as specified by [update], returning once the animation has
     * completed. [position] will reflect the position of the camera as the animation proceeds.
     *
     * [animate] will throw [CancellationException] if the animation does not fully complete.
     * This can happen if:
     *
     * * The user manipulates the map directly
     * * [position] is set explicitly, e.g. `state.position = CameraPosition(...)`
     * * [animate] is called again before an earlier call to [animate] returns
     * * [move] is called
     * * The calling job is [cancelled][kotlinx.coroutines.Job.cancel] externally
     *
     * If this [CameraPositionState] is not currently bound to a [GoogleMap] this call will
     * suspend until a map is bound and animation will begin.
     *
     * This method should only be called from a dispatcher bound to the map's UI thread.
     *
     * @param update the change that should be applied to the camera
     * @param durationMs The duration of the animation in milliseconds. If [Int.MAX_VALUE] is
     * provided, the default animation duration will be used. Otherwise, the value provided must be
     * strictly positive, otherwise an [IllegalArgumentException] will be thrown.
     */
    @UiThread
    public suspend fun animate(update: CameraUpdate, durationMs: Int = MAX_VALUE) {
        val myJob = currentCoroutineContext()[Job]
        try {
            suspendCancellableCoroutine<Unit> { continuation ->
                synchronized(lock) {
                    movementOwner = myJob
                    val map = map
                    if (map == null) {
                        // Do it later
                        val animateOnMapAvailable = object : OnMapChangedCallback {
                            override fun onMapChangedLocked(newMap: GoogleMap?) {
                                if (newMap == null) {
                                    // Cancel the animate caller and crash the map setter
                                    @Suppress("ThrowableNotThrown")
                                    continuation.resumeWithException(
                                        CancellationException("internal error; no GoogleMap available"),
                                    )
                                    error(
                                        "internal error; no GoogleMap available to animate position",
                                    )
                                }
                                performAnimateCameraLocked(newMap, update, durationMs, myJob, continuation)
                            }

                            override fun onCancelLocked() {
                                continuation.resumeWithException(
                                    CancellationException("Animation cancelled"),
                                )
                            }
                        }
                        doOnMapChangedLocked(animateOnMapAvailable)
                        continuation.invokeOnCancellation {
                            synchronized(lock) {
                                if (onMapChanged === animateOnMapAvailable) {
                                    // External cancellation shouldn't invoke onCancel
                                    // so we set this to null directly instead of going through
                                    // doOnMapChangedLocked(null).
                                    onMapChanged = null
                                }
                            }
                        }
                    } else {
                        performAnimateCameraLocked(map, update, durationMs, myJob, continuation)
                    }
                }
            }
        } finally {
            // continuation.invokeOnCancellation might be called from any thread, so stop the
            // animation in progress here where we're guaranteed to be back on the right dispatcher.
            synchronized(lock) {
                if (myJob != null && movementOwner === myJob) {
                    movementOwner = null
                    map?.stopAnimation()
                }
            }
        }
    }

    private fun performAnimateCameraLocked(
        map: GoogleMap,
        update: CameraUpdate,
        durationMs: Int,
        myJob: Job?,
        continuation: CancellableContinuation<Unit>,
    ) {
        if (isLiteMode) {
            if (myJob != null && movementOwner === myJob) {
                movementOwner = null
            }
            map.moveCamera(update)
            continuation.resume(Unit)
            return
        }

        val stopOnMapRemoved = OnMapChangedCallback { newMap ->
            check(newMap == null) {
                "New GoogleMap unexpectedly set while an animation was still running"
            }
            map.stopAnimation()
        }

        fun releaseOwnershipLocked() {
            if (myJob != null && movementOwner === myJob) {
                movementOwner = null
            }
            if (onMapChanged === stopOnMapRemoved) {
                onMapChanged = null
            }
        }

        val cancelableCallback = object : GoogleMap.CancelableCallback {
            override fun onCancel() {
                // Clear movementOwner before resuming so animate()'s finally block does not
                // call map.stopAnimation() re-entrantly while the Maps SDK is cancelling the
                // animation, which throws "Camera stopped during a cancellation".
                synchronized(lock) {
                    releaseOwnershipLocked()
                }
                if (continuation.isActive) {
                    continuation.resumeWithException(CancellationException("Animation cancelled"))
                }
            }

            override fun onFinish() {
                synchronized(lock) {
                    releaseOwnershipLocked()
                }
                if (continuation.isActive) {
                    continuation.resume(Unit)
                }
            }
        }

        // Register before animateCamera so synchronous callbacks (a superseded animation's
        // onCancel or an immediate onFinish/onCancel for this call) cannot clear the wrong
        // callback or leave a stale stopOnMapRemoved registered after the animation ends.
        doOnMapChangedLocked(stopOnMapRemoved)
        try {
            if (durationMs == MAX_VALUE) {
                map.animateCamera(update, cancelableCallback)
            } else {
                map.animateCamera(update, durationMs, cancelableCallback)
            }
        } catch (t: Throwable) {
            releaseOwnershipLocked()
            throw t
        }
    }

    /**
     * Move the camera instantaneously as specified by [update]. Any calls to [animate] in progress
     * will be cancelled. [position] will be updated when the bound map's position has been updated,
     * or if the map is currently unbound, [update] will be applied when a map is next bound.
     * Other calls to [move], [animate], or setting [position] will override an earlier pending
     * call to [move].
     *
     * This method must be called from the map's UI thread.
     */
    @UiThread
    public fun move(update: CameraUpdate) {
        synchronized(lock) {
            val map = map
            movementOwner = null
            if (map == null) {
                // Do it when we have a map available
                doOnMapChangedLocked { it?.moveCamera(update) }
            } else {
                map.moveCamera(update)
            }
        }
    }

    public companion object {
        /**
         * Creates a new [CameraPositionState] object
         *
         * @param position the initial camera position
         */
        @StateFactoryMarker
        public operator fun invoke(
            position: CameraPosition = CameraPosition(LatLng(0.0, 0.0), 0f, 0f, 0f),
        ): CameraPositionState = CameraPositionState(position)

        /**
         * The default saver implementation for [CameraPositionState]
         */
        public val Saver: Saver<CameraPositionState, CameraPosition> = Saver(
            save = { it.position },
            restore = { CameraPositionState(it) },
        )
    }
}

/** Provides the [CameraPositionState] used by the map. */
internal val LocalCameraPositionState = staticCompositionLocalOf { CameraPositionState() }

/** The current [CameraPositionState] used by the map. */
public val currentCameraPositionState: CameraPositionState
    @[GoogleMapComposable ReadOnlyComposable Composable]
    get() = LocalCameraPositionState.current
