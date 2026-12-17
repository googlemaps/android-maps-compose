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

package com.google.maps.android.compose.clustering

import android.content.Context
import android.graphics.Canvas
import android.view.View
import android.view.ViewGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.AbstractComposeView
import androidx.core.graphics.applyCanvas
import androidx.core.graphics.createBitmap
import androidx.core.view.doOnAttach
import androidx.core.view.doOnDetach
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.model.BitmapDescriptor
import com.google.android.gms.maps.model.BitmapDescriptorFactory
import com.google.android.gms.maps.model.Marker
import com.google.android.gms.maps.model.MarkerOptions
import com.google.maps.android.clustering.Cluster
import com.google.maps.android.clustering.ClusterItem
import com.google.maps.android.clustering.ClusterManager
import com.google.maps.android.clustering.view.DefaultClusterRenderer
import com.google.maps.android.compose.ComposeUiViewRenderer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.android.awaitFrame
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicBoolean

internal interface ClusterRendererItemState<T : ClusterItem> {
    val unclusteredItems: State<Set<T>>
}

internal interface DisposableClusterRenderer {
    fun dispose()
}

/**
 * Implementation of [ClusterRenderer] that renders marker bitmaps from Compose UI content.
 * [clusterContentState] renders clusters, and [clusterItemContentState] renders non-clustered
 * items.
 *
 * If [hidesClusterItemMarkers] is true, the renderer hides the markers it draws for non-clustered
 * items, so that map content composed by [Clustering] can draw those items instead. A hidden
 * marker stays on the map, so the renderer keeps its position and cache, but it is invisible and
 * the map does not deliver clicks to it. The renderer also skips rendering clusterItemContent for
 * it. The value is fixed for the lifetime of the renderer, so a renderer that does not hide its
 * item markers never changes their visibility.
 */
internal class ComposeUiClusterRenderer<T : ClusterItem> :
    DefaultClusterRenderer<T>,
    ClusterRendererItemState<T>,
    DisposableClusterRenderer {

    private val context: Context
    private val scope: CoroutineScope
    private val viewRendererState: State<ComposeUiViewRenderer>
    private val clusterContentState: State<@Composable ((Cluster<T>) -> Unit)?>
    private val clusterItemContentState: State<@Composable ((T) -> Unit)?>
    private val clusterContentAnchorState: State<Offset>
    private val clusterItemContentAnchorState: State<Offset>
    private val clusterContentZIndexState: State<Float>
    private val clusterItemContentZIndexState: State<Float>
    private val clusterContentRotationState: State<Float>
    private val clusterItemContentRotationState: State<Float>
    val hidesClusterItemMarkers: Boolean

    constructor(
        context: Context,
        scope: CoroutineScope,
        map: GoogleMap,
        clusterManager: ClusterManager<T>,
        viewRendererState: State<ComposeUiViewRenderer>,
        clusterContentState: State<@Composable ((Cluster<T>) -> Unit)?>,
        clusterItemContentState: State<@Composable ((T) -> Unit)?>,
        clusterContentAnchorState: State<Offset>,
        clusterItemContentAnchorState: State<Offset>,
        clusterContentZIndexState: State<Float>,
        clusterItemContentZIndexState: State<Float>,
        clusterContentRotationState: State<Float>,
        clusterItemContentRotationState: State<Float>,
        hidesClusterItemMarkers: Boolean = false,
    ) : super(context, map, clusterManager) {
        this.context = context
        this.scope = scope
        this.viewRendererState = viewRendererState
        this.clusterContentState = clusterContentState
        this.clusterItemContentState = clusterItemContentState
        this.clusterContentAnchorState = clusterContentAnchorState
        this.clusterItemContentAnchorState = clusterItemContentAnchorState
        this.clusterContentZIndexState = clusterContentZIndexState
        this.clusterItemContentZIndexState = clusterItemContentZIndexState
        this.clusterContentRotationState = clusterContentRotationState
        this.clusterItemContentRotationState = clusterItemContentRotationState
        this.hidesClusterItemMarkers = hidesClusterItemMarkers
        startObservingProperties()
    }

    constructor(
        context: Context,
        scope: CoroutineScope,
        map: GoogleMap,
        clusterManager: ClusterManager<T>,
        viewRendererState: State<ComposeUiViewRenderer>,
        clusterContentState: State<@Composable ((Cluster<T>) -> Unit)?>,
        clusterItemContentState: State<@Composable ((T) -> Unit)?>,
        clusterContentAnchorState: State<Offset>,
        clusterItemContentAnchorState: State<Offset>,
        clusterContentZIndexState: State<Float>,
        clusterItemContentZIndexState: State<Float>,
        clusterContentRotationState: State<Float>,
        clusterItemContentRotationState: State<Float>,
        executor: Executor,
        hidesClusterItemMarkers: Boolean = false,
    ) : super(context, map, clusterManager, executor) {
        this.context = context
        this.scope = scope
        this.viewRendererState = viewRendererState
        this.clusterContentState = clusterContentState
        this.clusterItemContentState = clusterItemContentState
        this.clusterContentAnchorState = clusterContentAnchorState
        this.clusterItemContentAnchorState = clusterItemContentAnchorState
        this.clusterContentZIndexState = clusterContentZIndexState
        this.clusterItemContentZIndexState = clusterItemContentZIndexState
        this.clusterContentRotationState = clusterContentRotationState
        this.clusterItemContentRotationState = clusterItemContentRotationState
        this.hidesClusterItemMarkers = hidesClusterItemMarkers
        startObservingProperties()
    }

    override val unclusteredItems = mutableStateOf(emptySet<T>())

    private val isDisposed = AtomicBoolean(false)
    private val isRendererActive: Boolean
        get() = !isDisposed.get() && scope.isActive

    private val fakeCanvas = Canvas()
    private val keysToViews = mutableMapOf<ViewKey<T>, ViewInfo>()

    internal val trackedViewCount: Int
        get() = keysToViews.size

    override fun dispose() {
        if (isDisposed.compareAndSet(false, true)) {
            clearViews()
        }
    }

    private fun clearViews() {
        val iterator = keysToViews.iterator()
        while (iterator.hasNext()) {
            val (_, viewInfo) = iterator.next()
            iterator.remove()
            viewInfo.onRemove()
        }
    }

    override fun onRemove() {
        dispose()
        super.onRemove()
    }

    private val fakeLifecycleOwner = object : LifecycleOwner {
        val lifecycleRegistry = LifecycleRegistry(this)
        override val lifecycle: Lifecycle get() = lifecycleRegistry
    }

    private val fakeSavedStateRegistryOwner = object : SavedStateRegistryOwner {
        private val controller = SavedStateRegistryController.create(this).apply {
            performAttach()
            performRestore(null)
        }
        override val savedStateRegistry: SavedStateRegistry get() = controller.savedStateRegistry
        override val lifecycle: Lifecycle get() = fakeLifecycleOwner.lifecycle
        init {
            fakeLifecycleOwner.lifecycleRegistry.currentState = Lifecycle.State.RESUMED
        }
    }

    private fun startObservingProperties() {
        // Observe top-level Clustering property state updates across rotation, anchor, and zIndex.
        // When these states update from a parent recomposition, actively push the updated values
        // to any existing Marker objects currently on the map.
        scope.launch {
            snapshotFlow {
                listOf(
                    clusterContentRotationState.value,
                    clusterItemContentRotationState.value,
                    clusterContentAnchorState.value,
                    clusterItemContentAnchorState.value,
                    clusterContentZIndexState.value,
                    clusterItemContentZIndexState.value,
                )
            }.collect {
                if (!isRendererActive) return@collect
                for ((key, viewInfo) in keysToViews) {
                    when (key) {
                        is ViewKey.Cluster -> {
                            getMarker(key.cluster)?.let { marker ->
                                applyClusterMarkerProperties(
                                    marker = marker,
                                    properties = viewInfo.view.properties,
                                    defaultAnchor = clusterContentAnchorState.value,
                                    defaultZIndex = clusterContentZIndexState.value,
                                    defaultRotation = clusterContentRotationState.value,
                                )
                            }
                        }

                        is ViewKey.Item -> {
                            getMarker(key.item)?.let { marker ->
                                applyClusterMarkerProperties(
                                    marker = marker,
                                    properties = viewInfo.view.properties,
                                    defaultAnchor = clusterItemContentAnchorState.value,
                                    defaultZIndex = clusterItemContentZIndexState.value,
                                    defaultRotation = clusterItemContentRotationState.value,
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    override fun onClustersChanged(clusters: Set<Cluster<T>>) {
        if (!isRendererActive) return
        super.onClustersChanged(clusters)
        unclusteredItems.value = clusters.filter { !shouldRenderAsCluster(it) }
            .flatMap { it.items }
            .toSet()

        if (keysToViews.isEmpty()) return

        // Only evict views for clusters/items no longer in the active set. New views are created
        // lazily in getDescriptorForCluster / onBeforeClusterItemRendered so DefaultClusterRenderer's
        // frame-budgeted MarkerModifier can spread Compose view creation across frames instead of
        // synchronously composing every cluster and item on the main thread in a single pass.
        val keys = clusters.flatMapTo(mutableSetOf()) { it.computeViewKeys() }

        val iterator = keysToViews.iterator()
        while (iterator.hasNext()) {
            val (key, viewInfo) = iterator.next()
            if (key !in keys) {
                iterator.remove()
                viewInfo.onRemove()
            }
        }
    }

    /**
     * A [Cluster] is represented by one or more elements on screen. Even if a cluster contains
     * multiple items, it still might only need a single element, depending on
     * [shouldRenderAsCluster].
     * @return a set of [ViewKey]s for each element.
     */
    private fun Cluster<T>.computeViewKeys(): Set<ViewKey<T>> = if (shouldRenderAsCluster(this)) {
        if (clusterContentState.value != null) {
            setOf(ViewKey.Cluster(this))
        } else {
            emptySet()
        }
    } else {
        if (clusterItemContentState.value != null && !hidesClusterItemMarkers) {
            items.mapTo(mutableSetOf()) { ViewKey.Item(it) }
        } else {
            emptySet()
        }
    }

    private fun createAndAddView(key: ViewKey<T>): ViewInfo {
        val view = InvalidatingComposeView(
            context,
            getRotationOverride = {
                when (key) {
                    is ViewKey.Cluster -> clusterContentRotationState.value
                    is ViewKey.Item -> clusterItemContentRotationState.value
                }
            },
            getAnchor = {
                when (key) {
                    is ViewKey.Cluster -> clusterContentAnchorState.value
                    is ViewKey.Item -> clusterItemContentAnchorState.value
                }
            },
            getZIndex = {
                when (key) {
                    is ViewKey.Cluster -> clusterContentZIndexState.value
                    is ViewKey.Item -> clusterItemContentZIndexState.value
                }
            },
            content = when (key) {
                is ViewKey.Cluster -> {
                    { clusterContentState.value?.invoke(key.cluster) }
                }

                is ViewKey.Item -> {
                    { clusterItemContentState.value?.invoke(key.item) }
                }
            },
        )
        view.setViewTreeLifecycleOwner(fakeLifecycleOwner)
        view.setViewTreeSavedStateRegistryOwner(fakeSavedStateRegistryOwner)
        val renderHandle = viewRendererState.value.startRenderingView(view)
        val rerenderJob = scope.launch {
            collectInvalidationsAndRerender(key, view)
        }

        val viewInfo = ViewInfo(
            view,
            onRemove = {
                rerenderJob.cancel()
                renderHandle.dispose()
            },
        )
        keysToViews[key] = viewInfo
        return viewInfo
    }

    /** Re-render the corresponding marker whenever [view] invalidates */
    private suspend fun collectInvalidationsAndRerender(key: ViewKey<T>, view: InvalidatingComposeView) {
        callbackFlow {
            // When invalidated, emit on the next frame
            var invalidated = false
            view.onInvalidate = {
                if (!invalidated) {
                    launch {
                        awaitFrame()
                        trySend(Unit)
                        invalidated = false
                    }
                    invalidated = true
                }
            }
            view.doOnAttach {
                view.doOnDetach { close() }
            }
            awaitClose()
        }
            .collectLatest {
                if (!isRendererActive) return@collectLatest
                when (key) {
                    is ViewKey.Cluster -> {
                        getMarker(key.cluster)?.let { marker ->
                            marker.setIcon(renderViewToBitmapDescriptor(view))
                            applyClusterMarkerProperties(
                                marker = marker,
                                properties = view.properties,
                                defaultAnchor = clusterContentAnchorState.value,
                                defaultZIndex = clusterContentZIndexState.value,
                                defaultRotation = clusterContentRotationState.value,
                            )
                        }
                    }

                    is ViewKey.Item -> {
                        getMarker(key.item)?.let { marker ->
                            applyClusterItemMarkerProperties(
                                marker = marker,
                                icon = renderViewToBitmapDescriptor(view),
                                properties = view.properties,
                                defaultAnchor = clusterItemContentAnchorState.value,
                                defaultZIndex = clusterItemContentZIndexState.value,
                                defaultRotation = clusterItemContentRotationState.value,
                            )
                        }
                    }
                }
            }
    }

    public override fun onBeforeClusterRendered(cluster: Cluster<T>, markerOptions: MarkerOptions) {
        if (!isRendererActive) return
        super.onBeforeClusterRendered(cluster, markerOptions)
        if (clusterContentState.value != null) {
            val viewInfo = keysToViews[ViewKey.Cluster(cluster)]
            val props = viewInfo?.view?.properties
            val anchor = props?.anchor ?: clusterContentAnchorState.value
            markerOptions.anchor(anchor.x, anchor.y)
            markerOptions.zIndex(props?.zIndex ?: clusterContentZIndexState.value)
            markerOptions.rotation(props?.rotation ?: clusterContentRotationState.value)
            val contentDesc = props?.contentDescription
            if (!contentDesc.isNullOrEmpty()) {
                markerOptions.contentDescription(contentDesc)
            }
        }
    }

    public override fun getDescriptorForCluster(cluster: Cluster<T>): BitmapDescriptor {
        if (!isRendererActive) return super.getDescriptorForCluster(cluster)
        return if (clusterContentState.value != null) {
            val viewInfo = keysToViews[ViewKey.Cluster(cluster)]

            if (viewInfo != null) {
                renderViewToBitmapDescriptor(viewInfo.view)
            } else {
                cluster.computeViewKeys().firstOrNull()?.let { key ->
                    renderViewToBitmapDescriptor(createAndAddView(key).view)
                } ?: super.getDescriptorForCluster(cluster)
            }
        } else {
            super.getDescriptorForCluster(cluster)
        }
    }

    public override fun onBeforeClusterItemRendered(item: T, markerOptions: MarkerOptions) {
        if (!isRendererActive) return
        super.onBeforeClusterItemRendered(item, markerOptions)
        if (hidesClusterItemMarkers) {
            markerOptions.visible(false)
            return
        }

        val contentDesc = if (clusterItemContentState.value != null) {
            val viewInfo = keysToViews[ViewKey.Item(item)] ?: createAndAddView(ViewKey.Item(item))
            markerOptions.icon(renderViewToBitmapDescriptor(viewInfo.view))

            val props = viewInfo.view.properties
            val anchor = props.anchor ?: clusterItemContentAnchorState.value
            markerOptions.anchor(anchor.x, anchor.y)
            markerOptions.zIndex(props.zIndex ?: clusterItemContentZIndexState.value)
            markerOptions.rotation(props.rotation ?: clusterItemContentRotationState.value)
            resolveItemContentDescription(item, props.contentDescription)
        } else {
            resolveItemContentDescription(item, null)
        }

        if (!contentDesc.isNullOrEmpty()) {
            markerOptions.contentDescription(contentDesc)
        }
    }

    public override fun onClusterUpdated(cluster: Cluster<T>, marker: Marker) {
        if (!isRendererActive) return
        super.onClusterUpdated(cluster, marker)
        if (clusterContentState.value != null) {
            val viewInfo = keysToViews[ViewKey.Cluster(cluster)]
            applyClusterMarkerProperties(
                marker = marker,
                properties = viewInfo?.view?.properties,
                defaultAnchor = clusterContentAnchorState.value,
                defaultZIndex = clusterContentZIndexState.value,
                defaultRotation = clusterContentRotationState.value,
            )
        }
    }

    public override fun onClusterItemUpdated(item: T, marker: Marker) {
        if (!isRendererActive) return
        super.onClusterItemUpdated(item, marker)
        if (hidesClusterItemMarkers) {
            if (marker.isVisible) marker.isVisible = false
            return
        }
        if (clusterItemContentState.value != null) {
            val existingViewInfo = keysToViews[ViewKey.Item(item)]
            val viewInfo = existingViewInfo ?: createAndAddView(ViewKey.Item(item))
            applyClusterItemMarkerProperties(
                marker = marker,
                icon = if (existingViewInfo == null) renderViewToBitmapDescriptor(viewInfo.view) else null,
                properties = viewInfo.view.properties,
                defaultAnchor = clusterItemContentAnchorState.value,
                defaultZIndex = clusterItemContentZIndexState.value,
                defaultRotation = clusterItemContentRotationState.value,
            )
        }
    }

    private fun renderViewToBitmapDescriptor(view: AbstractComposeView): BitmapDescriptor {
        /* AndroidComposeView triggers LayoutNode's layout phase in the View draw phase,
           so trigger a draw to an empty canvas to force that */
        view.draw(fakeCanvas)
        val viewParent =
            view.parent as? ViewGroup ?: return createBitmap(20, 20)
                .let(BitmapDescriptorFactory::fromBitmap)
        view.measure(
            View.MeasureSpec.makeMeasureSpec(viewParent.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(viewParent.height, View.MeasureSpec.AT_MOST),
        )
        view.layout(0, 0, view.measuredWidth, view.measuredHeight)
        val bitmap = createBitmap(
            view.measuredWidth.takeIf { it > 0 } ?: 1,
            view.measuredHeight.takeIf { it > 0 } ?: 1,
        )
        bitmap.applyCanvas {
            view.draw(this)
        }

        return BitmapDescriptorFactory.fromBitmap(bitmap)
    }

    private sealed class ViewKey<T : ClusterItem> {
        data class Cluster<T : ClusterItem>(val cluster: com.google.maps.android.clustering.Cluster<T>) : ViewKey<T>()

        data class Item<T : ClusterItem>(val item: T) : ViewKey<T>()
    }

    private class ViewInfo(val view: InvalidatingComposeView, val onRemove: () -> Unit)

    /**
     * An [AbstractComposeView] that calls [onInvalidate] whenever the Compose render layer is
     * invalidated. Works by reporting invalidations from its inner AndroidComposeView.
     */
    private class InvalidatingComposeView(
        context: Context,
        private val getRotationOverride: () -> Float,
        private val getAnchor: () -> Offset,
        private val getZIndex: () -> Float,
        private val content: @Composable () -> Unit,
    ) : AbstractComposeView(context) {

        val properties = ClusteringMarkerProperties()
        var onInvalidate: (() -> Unit)? = null

        @Composable
        override fun Content() {
            val rotation = getRotationOverride()
            val anchor = getAnchor()
            val zIndex = getZIndex()
            LaunchedEffect(
                properties.anchor,
                properties.zIndex,
                properties.rotation,
                properties.contentDescription,
                rotation,
                anchor,
                zIndex,
            ) {
                invalidate()
            }
            CompositionLocalProvider(
                LocalClusteringMarkerProperties provides properties,
            ) {
                content()
            }
        }

        override fun invalidate() {
            super.invalidate()
            onInvalidate?.invoke()
        }

        override fun onDescendantInvalidated(child: View, target: View) {
            super.onDescendantInvalidated(child, target)
            onInvalidate?.invoke()
        }
    }
}

/**
 * Resolves the accessibility content description for an individual [ClusterItem].
 * If a custom [customContentDescription] is provided, it takes precedence; otherwise falls back to [ClusterItem.getTitle].
 */
internal fun <T : ClusterItem> resolveItemContentDescription(item: T, customContentDescription: String?): String? =
    customContentDescription ?: item.title

internal fun applyClusterMarkerProperties(
    marker: Marker,
    properties: ClusteringMarkerProperties?,
    defaultAnchor: Offset,
    defaultZIndex: Float,
    defaultRotation: Float,
) {
    val anchor = properties?.anchor ?: defaultAnchor
    marker.setAnchor(anchor.x, anchor.y)
    marker.zIndex = properties?.zIndex ?: defaultZIndex
    marker.rotation = properties?.rotation ?: defaultRotation
}

internal fun applyClusterItemMarkerProperties(
    marker: Marker,
    icon: BitmapDescriptor? = null,
    properties: ClusteringMarkerProperties,
    defaultAnchor: Offset,
    defaultZIndex: Float,
    defaultRotation: Float,
) {
    if (icon != null) {
        marker.setIcon(icon)
    }
    applyClusterMarkerProperties(
        marker = marker,
        properties = properties,
        defaultAnchor = defaultAnchor,
        defaultZIndex = defaultZIndex,
        defaultRotation = defaultRotation,
    )
}
