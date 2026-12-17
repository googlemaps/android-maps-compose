# Maps Compose Navigation Sample

This sample app demonstrates how to host the [Navigation SDK for Android](https://developers.google.com/maps/documentation/navigation/android-sdk)'s `NavigationView` inside Maps Compose's `GoogleMap` composable using the experimental `MapViewDelegate` and `mapViewDelegateFactory` APIs (`maps-compose` 10.0.0+).

## What It Demonstrates

* Implementing [`MapViewDelegate<NavigationView>`](src/main/java/com/google/maps/android/compose/navigation/NavigationViewDelegate.kt) to forward lifecycle and memory callbacks, expose `awaitMap()`, and observe `OnNavigationUiChangedListener`.
* Hosting `NavigationView` inside `GoogleMap(mapViewDelegateFactory = ...)` in [`NavigationScreen.kt`](src/main/java/com/google/maps/android/compose/navigation/NavigationScreen.kt) alongside Compose `Marker` composables and `CameraPositionState`.
* Starting simulated turn-by-turn guidance by long-pressing the map or searching for a destination, searching for places along the active route with the Places SDK, and controlling simulation speed, pause/resume, and stop actions.
* Adjusting floating Compose controls above the Navigation SDK's bottom-right UI when turn-by-turn navigation UI is active.

## Prerequisites

* Android API level 24+
* A Google Maps Platform project with the **Navigation SDK for Android** and **Places API (New)** enabled
* An API key configured in `secrets.properties` at the repository root (see [`local.defaults.properties`](../local.defaults.properties)):

```properties
MAPS_API_KEY=YOUR_API_KEY
# Optional: defaults to MAPS_API_KEY when omitted
PLACES_API_KEY=YOUR_PLACES_API_KEY
```

## Key Gradle Configuration

Because `com.google.android.libraries.navigation:navigation` already bundles the Maps SDK for Android, exclude `com.google.android.gms:play-services-maps` from transitive dependencies in your app module (see [`build.gradle.kts`](build.gradle.kts)):

```kotlin
configurations.all {
    // IMPORTANT: Exclude play-services-maps because the Navigation SDK already bundles the Maps SDK.
    exclude(group = "com.google.android.gms", module = "play-services-maps")
}
```

When targeting `minSdk < 26`, also enable core library desugaring (`isCoreLibraryDesugaringEnabled = true` with `coreLibraryDesugaring("com.android.tools:desugar_jdk_libs_nio:...")`), as required by the Navigation SDK AAR metadata.

## How It Works

### 1. Implement `MapViewDelegate<NavigationView>`

Create a delegate that wraps `NavigationView` and forwards lifecycle, memory, and `awaitMap()` calls (from [`NavigationViewDelegate.kt`](src/main/java/com/google/maps/android/compose/navigation/NavigationViewDelegate.kt)):

```kotlin
@OptIn(MapsComposeExperimentalApi::class)
class NavigationViewDelegate(
    override val mapView: NavigationView,
    private val onNavigationUiChanged: ((Boolean) -> Unit)? = null,
) : MapViewDelegate<NavigationView> {
    private var navigationUiListener: OnNavigationUiChangedListener? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        mapView.onCreate(savedInstanceState)
        navigationUiListener?.let { mapView.removeOnNavigationUiChangedListener(it) }
        navigationUiListener = onNavigationUiChanged?.let { callback ->
            callback(mapView.isNavigationUiEnabled)
            OnNavigationUiChangedListener { enabled ->
                callback(enabled)
            }.also { listener ->
                mapView.addOnNavigationUiChangedListener(listener)
            }
        }
    }

    override fun onStart(): Unit = mapView.onStart()
    override fun onResume(): Unit = mapView.onResume()
    override fun onPause(): Unit = mapView.onPause()
    override fun onStop(): Unit = mapView.onStop()

    override fun onLowMemory() {
        mapView.onTrimMemory(ComponentCallbacks2.TRIM_MEMORY_UI_HIDDEN)
    }

    override fun onTrimMemory(level: Int) {
        mapView.onTrimMemory(level)
    }

    override fun onDestroy() {
        navigationUiListener?.let { listener ->
            mapView.removeOnNavigationUiChangedListener(listener)
        }
        navigationUiListener = null
        mapView.onDestroy()
    }

    override suspend fun awaitMap(): GoogleMap = mapView.awaitMap()
}

suspend inline fun NavigationView.awaitMap(): GoogleMap = suspendCancellableCoroutine { continuation ->
    getMapAsync { map ->
        if (continuation.isActive) {
            continuation.resume(map)
        }
    }
}
```

> [!NOTE]
> `GoogleMap` takes ownership of `mapView` for the lifetime of the composable: it uses `mapView`'s untagged `tag` property for internal state, attaches an internal child container for Compose markers and info windows, and calls `removeAllViews()` and clears `tag` on release. Do not rely on `mapView.tag` or assume child views persist across release.

### 2. Pass `mapViewDelegateFactory` to `GoogleMap`

Provide your delegate factory to the `@MapsComposeExperimentalApi` `GoogleMap` overload (from [`NavigationScreen.kt`](src/main/java/com/google/maps/android/compose/navigation/NavigationScreen.kt)):

```kotlin
GoogleMap(
    modifier = Modifier.fillMaxSize(),
    cameraPositionState = cameraPositionState,
    googleMapOptionsFactory = {
        GoogleMapOptions().camera(
            CameraPosition.fromLatLngZoom(
                deviceLocation ?: defaultLocation,
                DEFAULT_MAP_ZOOM,
            ),
        )
    },
    mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM,
    onMapLongClick = onMapDestinationSelected,
    mapViewDelegateFactory = { context, options ->
        NavigationViewDelegate(
            mapView = NavigationView(context, options),
            onNavigationUiChanged = { enabled ->
                isNavigationUiEnabled = enabled
            },
        )
    },
) {
    if (deviceLocation != null) {
        Marker(
            state = rememberUpdatedMarkerState(position = deviceLocation),
            title = "User location",
        )
    }

    placesAlongRoute.forEach { place ->
        val placeLocation = place.location
        if (placeLocation != null) {
            Marker(
                state = rememberUpdatedMarkerState(position = placeLocation),
                title = place.displayName ?: "Place",
                snippet = place.formattedAddress,
            )
        }
    }
}
```

## Running the Sample and Tests

Install and run the debug build on a connected Android device or emulator:

```bash
./gradlew :navigation-app:installDebug
```

Run the headless JVM Robolectric unit test suite (no API key or emulator required):

```bash
./gradlew :navigation-app:testDebugUnitTest
```
