---
name: android-maps-compose
description: Guide for integrating the android-maps-compose library into an Android application. Use when users ask to add Google Maps Compose to their Android app or set up Maps in Compose.
---

# Android Maps Compose Integration

You are an expert Android developer specializing in Jetpack Compose and modern Android architecture. Follow these instructions carefully to integrate the `android-maps-compose` library into the user's Android application.

## 1. Setup Dependencies

Ensure your project's `minSdk` is set to at least **24** in `app/build.gradle.kts`.

Add the necessary dependencies to the app-level `build.gradle.kts` file. Verify the latest versions if possible, but use these as a baseline:

```kotlin
dependencies {
    // Google Maps Compose library
    implementation("com.google.maps.android:maps-compose:10.1.0") // x-release-please-version

    // Optional: Maps Compose Utilities (for clustering, data layers, heatmaps, etc.)
    // implementation("com.google.maps.android:maps-compose-utils:10.1.0") // x-release-please-version

    // Optional: Maps Compose Widgets (for UI components)
    // implementation("com.google.maps.android:maps-compose-widgets:10.1.0") // x-release-please-version
}
```

## 2. Setup the Secrets Gradle Plugin

Instead of hardcoding the Google Maps API key in `AndroidManifest.xml`, use the Secrets Gradle Plugin for Android to inject the API key securely.

First, add the plugin to the project-level `build.gradle.kts`:

```kotlin
buildscript {
    dependencies {
        classpath("com.google.android.libraries.mapsplatform.secrets-gradle-plugin:secrets-gradle-plugin:2.0.1")
    }
}
```

Then, apply the plugin in the app-level `build.gradle.kts`:

```kotlin
plugins {
    // ...
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin")
}
```

Add the API Key to `local.properties`:

```properties
MAPS_API_KEY=YOUR_API_KEY
```

In `AndroidManifest.xml`, add the required permissions and reference the injected API key meta-data:

```xml
<manifest ...>
    <!-- Required for Google Maps -->
    <uses-permission android:name="android.permission.INTERNET" />
    <uses-permission android:name="android.permission.ACCESS_NETWORK_STATE" />

    <application ...>
        <!-- Google Maps API Key injected by Secrets Gradle Plugin -->
        <meta-data
            android:name="com.google.android.geo.API_KEY"
            android:value="${MAPS_API_KEY}" />
        ...
    </application>
</manifest>
```

## 3. Implement the Map Composable

Create a new file named `MapScreen.kt` (or similar, depending on the app's architecture) and add a basic Jetpack Compose map implementation. 

Use `CameraPositionState` to control the camera and `Marker` to display points of interest.

```kotlin
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.google.android.gms.maps.model.CameraPosition
import com.google.android.gms.maps.model.LatLng
import com.google.maps.android.compose.GoogleMap
import com.google.maps.android.compose.Marker
import com.google.maps.android.compose.MarkerState
import com.google.maps.android.compose.rememberCameraPositionState

@Composable
fun MapScreen() {
    // Default location (e.g., Singapore)
    val defaultLocation = LatLng(1.35, 103.87)
    val cameraPositionState = rememberCameraPositionState {
        position = CameraPosition.fromLatLngZoom(defaultLocation, 10f)
    }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState
    ) {
        Marker(
            state = MarkerState(position = defaultLocation),
            title = "Singapore",
            snippet = "Marker in Singapore"
        )
    }
}
```

## 4. Best Practices & Guidelines
*   **Minimum SDK:** Ensure `minSdk >= 24`.
*   **State Management:** Hoist state (like camera position and marker lists) to the ViewModel if the map is dynamic.
*   **Performance & Clustering:** For large numbers of markers, use the `Clustering` composable from `maps-compose-utils`. When using `Clustering`:
    *   Provide a stable `key` parameter (e.g., `key = { it.id }`) to efficiently handle additions, updates, and removals without unnecessary re-clustering.
    *   Customize cluster and item info windows via `clusterInfoWindow`, `clusterInfoWindowContent`, `clusterItemInfoWindow`, and `clusterItemInfoWindowContent`.
    *   Handle info window interactions with `onClusterInfoWindowClick`, `onClusterInfoWindowLongClick`, `onClusterItemInfoWindowClick`, and `onClusterItemInfoWindowLongClick`.
*   **Data Layers (GeoJSON, KML, GPX):** In `maps-compose-utils`, load spatial data layers asynchronously using `rememberDataLayer` (from assets, raw resources, or URIs) or `rememberDataLayerFromStream`, and render them inside `GoogleMap` using `DataLayerOverlay` (or `DataSceneOverlay`). These composables support Advanced Markers (`useAdvancedMarkers = true`) and interactive feature tap handling via `onFeatureClick = { feature -> ... }`.
*   **Heatmaps:** Render point density heatmaps in `maps-compose-utils` using the `HeatmapTileOverlay` composable with unweighted points (`data = points`) or weighted points (`weightedData = weightedPoints`), supporting reactive parameters for `radius`, `gradient`, `opacity`, and `visible`.
*   **Lifecycle:** `GoogleMap` handles its own lifecycle under the hood in Compose, so you generally don't need to manually manage `MapView` lifecycle events unless doing custom integrations.
*   **Custom Map Views & Navigation SDK (Experimental):** To host a custom `ViewGroup` map container such as the Navigation SDK's `NavigationView` inside `GoogleMap`, opt in to `@MapsComposeExperimentalApi`, implement `MapViewDelegate<out T : ViewGroup>` (wrapping lifecycle, memory callbacks, and `awaitMap()`), and pass it via `GoogleMap(mapViewDelegateFactory = { context, options -> ... })`. When integrating the Navigation SDK:
    *   Exclude `com.google.android.gms:play-services-maps` because `com.google.android.libraries.navigation:navigation` already bundles the Maps SDK:
        ```kotlin
        configurations.all {
            // IMPORTANT: Exclude play-services-maps because the Navigation SDK already bundles the Maps SDK.
            exclude(group = "com.google.android.gms", module = "play-services-maps")
        }
        ```
    *   Enable core library desugaring (`isCoreLibraryDesugaringEnabled = true` with `com.android.tools:desugar_jdk_libs_nio`) when `minSdk < 26`.
    *   Respect `MapViewDelegate` view ownership: `GoogleMap` overwrites `mapView`'s untagged `tag`, attaches an internal child container for Compose markers/info windows, and calls `removeAllViews()` and clears `tag` on release.
    *   Reference the working sample in `navigation-app/` (`NavigationViewDelegate.kt`, `NavigationScreen.kt`, and `navigation-app/README.md`).

## 5. Execution Steps
1. Create a new branch `feature/maps-compose-integration`.
2. Ensure `minSdk` is set to 24 or higher in `app/build.gradle.kts`.
3. Add the Maps Compose dependencies to the app-level `build.gradle.kts`.
4. Set up the Secrets Gradle Plugin in both project-level and app-level `build.gradle.kts`.
5. Update `AndroidManifest.xml` with permissions and the `${MAPS_API_KEY}` placeholder.
6. Create the `MapScreen.kt` composable.
7. Provide a summary of the changes and instruct the user on how to add their API key to `local.properties`.
