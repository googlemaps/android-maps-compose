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

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.SystemClock
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.node.RootForTest
import androidx.compose.ui.platform.ViewRootForTest
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.common.truth.Truth.assertWithMessage
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerComposable
import com.google.maps.android.compose.MarkerInfoWindowContent
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.clustering.Clustering
import com.google.maps.android.compose.demo.markerexamples.MyItem
import com.google.maps.android.compose.rememberCameraPositionState
import com.google.maps.android.compose.rememberUpdatedMarkerState
import org.junit.After
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/**
 * Guards the accessibility code paths involved in #404 ("LayoutNode should be attached to an
 * owner" with TalkBack on) while a map with every kind of Compose-rendered marker content is
 * recomposed, scrolled, removed and added again.
 *
 * Compose only runs its accessibility support (semantics change tracking, accessibility events,
 * hover handling for touch exploration) when an accessibility service such as TalkBack is enabled.
 * A connected [UiAutomation] does not count, and CI runs without TalkBack, so the test forces that
 * support on with [RootForTest.forceAccessibilityForTesting] and checks that Compose sends hover
 * accessibility events, which it only does while the support is on. On top of that the test:
 * - sends hover events across the window in the very frame in which the map is removed or added,
 *   after the change is applied and before that frame's layout pass, and again right after it;
 * - walks the app's accessibility tree through [UiAutomation] after every change, which makes the
 *   app build an [AccessibilityNodeInfo] for every node, and checks that the map node is there
 *   exactly when the map is shown, with its markers back after the map is added again.
 *
 * It does not reproduce #404, which needs TalkBack and a timing this test cannot force; it makes
 * sure these paths keep working with the map in the tree.
 */
class AccessibilityTraversalTests {
    @get:Rule
    val composeTestRule = createComposeRule()

    private lateinit var uiAutomation: UiAutomation
    private var originalServiceInfo: AccessibilityServiceInfo? = null
    private var root: RootForTest? = null
    private val composeHoverEnterEvents = AtomicInteger()
    private val packageName = InstrumentationRegistry.getInstrumentation().targetContext.packageName

    private val sydney = LatLng(-33.852, 151.211)

    @Before
    fun setUp() {
        assumeValidApiKey()
        // Keep other services such as TalkBack running when the test runs on a device with them.
        uiAutomation = InstrumentationRegistry.getInstrumentation()
            .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
        originalServiceInfo = uiAutomation.serviceInfo
        // UiAutomation.getWindows() only returns windows with this flag set.
        uiAutomation.serviceInfo = uiAutomation.serviceInfo.apply {
            flags = flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS
        }
        // The map's own views send hover events whenever accessibility is on, so only count the
        // ones Compose sends for its text nodes.
        uiAutomation.setOnAccessibilityEventListener { event ->
            if (
                event.eventType == AccessibilityEvent.TYPE_VIEW_HOVER_ENTER &&
                event.packageName?.toString() == packageName &&
                event.source?.text?.toString() in COMPOSE_TEXTS
            ) {
                composeHoverEnterEvents.incrementAndGet()
            }
        }
    }

    @After
    fun tearDown() {
        // Every test class of maps-app runs in the same process, so leave accessibility as it was.
        root?.let { forcedRoot -> composeTestRule.runOnUiThread { forcedRoot.forceAccessibilityForTesting(false) } }
        if (::uiAutomation.isInitialized) {
            uiAutomation.setOnAccessibilityEventListener(null)
            originalServiceInfo?.let { uiAutomation.serviceInfo = it }
        }
    }

    @Test
    fun accessibilityWorkWhileMapContentChangesDoesNotCrash() {
        var showMap by mutableStateOf(true)
        var generation by mutableIntStateOf(0)
        var mapLoaded by mutableStateOf(false)
        var mapChangesApplied = 0
        val infoWindowMarkerState = MarkerState(position = LatLng(sydney.latitude, sydney.longitude - 0.002))
        val clusterItems = List(6) { index ->
            MyItem(
                LatLng(sydney.latitude + index * 0.001, sydney.longitude),
                "$CLUSTER_ITEM_TITLE $index",
                "Snippet",
                0f,
            )
        }

        val scrollState = ScrollState(initial = 0)
        composeTestRule.setContent {
            Column(Modifier.verticalScroll(scrollState)) {
                Text(ABOVE_MAP_TEXT, Modifier.fillMaxWidth().height(200.dp))
                if (showMap) {
                    // Runs in the frame that adds or removes the map, once the change is applied
                    // and before that frame's layout pass.
                    DisposableEffect(Unit) {
                        mapChangesApplied++
                        hoverAcrossWindow()
                        onDispose {
                            mapChangesApplied++
                            hoverAcrossWindow()
                        }
                    }
                    val cameraPositionState = rememberCameraPositionState {
                        position = CameraPosition.fromLatLngZoom(sydney, 14f)
                    }
                    GoogleMap(
                        modifier = Modifier.fillMaxWidth().height(400.dp),
                        cameraPositionState = cameraPositionState,
                        contentDescription = MAP_DESCRIPTION,
                        onMapLoaded = { mapLoaded = true },
                    ) {
                        val markerState = rememberUpdatedMarkerState(position = sydney)
                        Marker(state = markerState, title = "Plain marker $generation", draggable = true)
                        MarkerComposable(
                            generation,
                            state = rememberUpdatedMarkerState(
                                position = LatLng(
                                    sydney.latitude,
                                    sydney.longitude + 0.002,
                                ),
                            ),
                            title = "Composable marker",
                        ) {
                            Box(Modifier.size(24.dp).background(Color.Red)) { Text("$generation") }
                        }
                        MarkerInfoWindowContent(
                            state = infoWindowMarkerState,
                            title = "Info window marker",
                        ) { Text("Info $generation") }
                        Clustering(
                            items = clusterItems,
                            clusterItemContent = { item -> Text(item.title, Modifier.background(Color.White)) },
                        )
                    }
                }
                Text(BELOW_MAP_TEXT, Modifier.fillMaxWidth().height(1_000.dp))
            }
        }

        val forcedRoot = checkNotNull(composeTestRule.onNodeWithText(ABOVE_MAP_TEXT).fetchSemanticsNode().root)
        root = forcedRoot
        composeTestRule.runOnUiThread { forcedRoot.forceAccessibilityForTesting(true) }

        // Waits until the map has loaded and the accessibility tree shows its markers. Maps SDK
        // versions describe markers differently, but all of them use the cluster item titles,
        // and the cluster items are the last markers to be rendered.
        fun waitForMap() {
            val timeoutMillis = TimeUnit.SECONDS.toMillis(MAP_LOAD_TIMEOUT_SECONDS)
            composeTestRule.waitUntil("map loaded", timeoutMillis) { mapLoaded }
            composeTestRule.waitUntil("markers in the accessibility tree", timeoutMillis) {
                traverse().descriptions.any { it.startsWith(CLUSTER_ITEM_TITLE) }
            }
            assertTraversal(mapShown = true)
        }

        // Shows or hides the map and, in the same frame, sends hover events before and after the
        // layout pass, so Compose hit tests and lays out while the map view joins or leaves.
        fun setMapShown(shown: Boolean) {
            composeTestRule.mainClock.autoAdvance = false
            try {
                composeTestRule.runOnUiThread {
                    val appliedBefore = mapChangesApplied
                    showMap = shown
                    if (!shown) mapLoaded = false
                    Snapshot.sendApplyNotifications()
                    var frames = 0
                    while (mapChangesApplied == appliedBefore && frames < MAX_FRAMES_PER_CHANGE) {
                        composeTestRule.mainClock.advanceTimeByFrame()
                        frames++
                    }
                    assertWithMessage("map change applied").that(mapChangesApplied).isGreaterThan(appliedBefore)
                    hoverAcrossWindow()
                }
            } finally {
                composeTestRule.mainClock.autoAdvance = true
            }
            composeTestRule.waitForIdle()
        }

        waitForMap()
        hoverOnUiThread()
        assertWithMessage("hover events sent by Compose, which only sends them while accessibility is forced on")
            .that(awaitHoverEnterEvents())
            .isGreaterThan(0)

        // Keeps the map on screen, so it stays in the accessibility tree, on small screens too.
        val scrollDelta = with(composeTestRule.density) { SCROLL_DISTANCE.toPx() }
        repeat(CYCLES) {
            generation++
            composeTestRule.runOnUiThread { infoWindowMarkerState.showInfoWindow() }
            composeTestRule.waitForIdle()
            assertTraversal(mapShown = true)

            composeTestRule.runOnUiThread { scrollState.dispatchRawDelta(scrollDelta) }
            composeTestRule.waitForIdle()
            hoverOnUiThread()
            assertTraversal(mapShown = true)

            composeTestRule.runOnUiThread { scrollState.dispatchRawDelta(-scrollDelta) }
            composeTestRule.waitForIdle()
            hoverOnUiThread()
            assertTraversal(mapShown = true)

            setMapShown(false)
            assertTraversal(mapShown = false)

            setMapShown(true)
            waitForMap()
        }
    }

    private fun hoverOnUiThread() {
        composeTestRule.runOnUiThread { hoverAcrossWindow() }
    }

    /** Waits a little for hover enter events sent by Compose to reach the UiAutomation listener. */
    private fun awaitHoverEnterEvents(): Int {
        val deadline = SystemClock.uptimeMillis() + EVENT_TIMEOUT_MILLIS
        while (composeHoverEnterEvents.get() == 0 && SystemClock.uptimeMillis() < deadline) {
            SystemClock.sleep(EVENT_POLL_MILLIS)
        }
        return composeHoverEnterEvents.get()
    }

    /**
     * Sends touch exploration hover events over a grid that covers the Compose window, the map and
     * its markers included. Must run on the main thread.
     */
    private fun hoverAcrossWindow() {
        val view: View = (root as? ViewRootForTest)?.view ?: return
        if (view.width == 0 || view.height == 0) return
        val downTime = SystemClock.uptimeMillis()
        for (column in 1..HOVER_COLUMNS) {
            val x = view.width * column / (HOVER_COLUMNS + 1f)
            for (row in 0..HOVER_ROWS) {
                val action = when (row) {
                    0 -> MotionEvent.ACTION_HOVER_ENTER
                    HOVER_ROWS -> MotionEvent.ACTION_HOVER_EXIT
                    else -> MotionEvent.ACTION_HOVER_MOVE
                }
                val y = (view.height - 1) * row / HOVER_ROWS.toFloat()
                val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), action, x, y, 0)
                event.source = InputDevice.SOURCE_TOUCHSCREEN
                view.dispatchGenericMotionEvent(event)
                event.recycle()
            }
        }
    }

    /** Visits every node of the app's windows, which makes the app build each node's info. */
    private fun traverse(): Traversal {
        val roots = uiAutomation.windows.mapNotNull { it.root }.filter { it.packageName?.toString() == packageName }
        var visited = 0
        val descriptions = mutableListOf<String>()
        val queue = ArrayDeque(roots)
        while (queue.isNotEmpty()) {
            val node = queue.removeFirst()
            // A node can go away between being listed by its parent and being read; skip it.
            if (!node.refresh()) continue
            visited++
            node.contentDescription?.let { descriptions += it.toString() }
            for (index in 0 until node.childCount) {
                node.getChild(index)?.let(queue::add)
            }
        }
        return Traversal(visited, descriptions)
    }

    /** Walks the tree and checks that it is complete for the current state of the map. */
    private fun assertTraversal(mapShown: Boolean) {
        val traversal = traverse()
        assertWithMessage("accessibility nodes visited").that(traversal.visited).isAtLeast(MIN_VISITED_NODES)
        assertWithMessage("map node reached in ${traversal.descriptions}")
            .that(MAP_DESCRIPTION in traversal.descriptions)
            .isEqualTo(mapShown)
    }

    private class Traversal(val visited: Int, val descriptions: List<String>)

    private companion object {
        const val CYCLES = 4
        val SCROLL_DISTANCE = 150.dp
        const val MAP_DESCRIPTION = "Map of Sydney"
        const val ABOVE_MAP_TEXT = "Above the map"
        const val BELOW_MAP_TEXT = "Below the map"
        val COMPOSE_TEXTS = setOf(ABOVE_MAP_TEXT, BELOW_MAP_TEXT)
        const val CLUSTER_ITEM_TITLE = "Cluster item"
        const val MAX_FRAMES_PER_CHANGE = 10
        const val MIN_VISITED_NODES = 5
        const val HOVER_COLUMNS = 3
        const val HOVER_ROWS = 12
        const val EVENT_TIMEOUT_MILLIS = 5_000L
        const val EVENT_POLL_MILLIS = 50L
    }
}
