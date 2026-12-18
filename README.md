[![Maven Central](https://img.shields.io/maven-central/v/com.google.maps.android/maps-compose)](https://maven-badges.herokuapp.com/maven-central/com.google.maps.android/maps-compose)
[![Publish](https://github.com/googlemaps/android-maps-compose/actions/workflows/publish.yml/badge.svg)](https://github.com/googlemaps/android-maps-compose/actions/workflows/publish.yml)
![Stable](https://img.shields.io/badge/stability-stable-green)
[![Tests/Build](https://github.com/googlemaps/android-maps-compose/actions/workflows/test.yml/badge.svg)](https://github.com/googlemaps/android-maps-compose/actions/workflows/test.yml)
[![Instrumented coverage](https://img.shields.io/endpoint?url=https%3A%2F%2Fraw.githubusercontent.com%2Fgooglemaps%2Fandroid-maps-compose%2Fcoverage-history%2Fcoverage-badge.json)](https://github.com/googlemaps/android-maps-compose/blob/coverage-history/COVERAGE.md)

![Contributors](https://img.shields.io/github/contributors/googlemaps/android-maps-compose?color=green)
[![License](https://img.shields.io/github/license/googlemaps/android-maps-compose?color=blue)][license]
[![StackOverflow](https://img.shields.io/stackexchange/stackoverflow/t/google-maps?color=orange&label=google-maps&logo=stackoverflow)](https://stackoverflow.com/questions/tagged/google-maps)
[![Discord](https://img.shields.io/discord/676948200904589322?color=6A7EC2&logo=discord&logoColor=ffffff)][Discord server]

# Maps Compose 🗺

## Description

This repository contains [Jetpack Compose][jetpack-compose] components for the [Maps SDK for Android][maps-sdk].

## Requirements

* Android API level 24+
* Kotlin-enabled project
* Jetpack Compose-enabled project (see [releases](https://github.com/googlemaps/android-maps-compose/releases) for the required version of Jetpack Compose)
* [Sign up with Google Maps Platform]
* A Google Maps Platform [project] with the **Maps SDK for Android** enabled
- An [API key] associated with the project above ... follow the [API key instructions] if you're new to the process

## Installation

You no longer need to specify the Maps SDK for Android or its Utility Library as separate dependencies, since `maps-compose` and `maps-compose-utils` pull in the appropriate versions of these respectively.

```groovy
dependencies {
    implementation 'com.google.maps.android:maps-compose:10.0.0' // {x-release-please-version}
    // Optionally, you can include the Compose utils library for Clustering,
    // Street View metadata checks, etc.
    implementation 'com.google.maps.android:maps-compose-utils:10.0.0' // {x-release-please-version}
    // Optionally, you can include the widgets library for ScaleBar, etc.
    implementation 'com.google.maps.android:maps-compose-widgets:10.0.0' // {x-release-please-version}
}
```

## Sample Apps

This repository includes two sample apps:

* [`maps-app`](maps-app) — Demos for Maps Compose, `maps-compose-utils`, and `maps-compose-widgets`.
* [`navigation-app`](navigation-app) — Sample app hosting the Navigation SDK for Android's `NavigationView` inside `GoogleMap` via `MapViewDelegate` (see [`navigation-app/README.md`](navigation-app/README.md) for Navigation SDK and Places API setup).

To run the demo apps, ensure you've met the requirements above then:

1. Open the `secrets.properties` file in your top-level directory, and then add the following code. Replace YOUR_API_KEY with your API key. Store your key in this file because secrets.properties is excluded from being checked into a version control system.
   If the `secrets.properties` file does not exist, create it in the same folder as the `local.default.properties` file.
   ```
   MAPS_API_KEY=YOUR_API_KEY
   ```
1. Build and run

## Documentation

See the [documentation] for a full list of classes and their methods.

### Guides
* [Supporting Dark Theme in Lite Mode Maps](docs/lite-mode-dark-theme.md)

## Usage

Adding a map to your app looks like the following:

```kotlin
val singapore = LatLng(1.35, 103.87)
val cameraPositionState = rememberCameraPositionState {
    position = CameraPosition.fromLatLngZoom(singapore, 10f)
}
GoogleMap(
    modifier = Modifier.fillMaxSize(),
    cameraPositionState = cameraPositionState
)
```

<details>
  <summary>Creating and configuring a map</summary>

## Creating and configuring a map

Configuring the map can be done by passing a `MapProperties` object into the
`GoogleMap` composable, or for UI-related configurations, use `MapUiSettings`.
`MapProperties` and `MapUiSettings` should be your first go-to for configuring
the map. For any other configuration not present in those two classes, use
`googleMapOptionsFactory` to provide a `GoogleMapOptions` instance instead.
Typically, anything that can only be provided once (i.e. when the map is
created)—like map ID—should be provided via `googleMapOptionsFactory`.

```kotlin
// Set properties using MapProperties which you can use to recompose the map
var mapProperties by remember {
    mutableStateOf(
        MapProperties(maxZoomPreference = 10f, minZoomPreference = 5f)
    )
}
var mapUiSettings by remember {
    mutableStateOf(
        MapUiSettings(mapToolbarEnabled = false)
    )
}
Box(Modifier.fillMaxSize()) {
    GoogleMap(properties = mapProperties, uiSettings = mapUiSettings)
    Column {
        Button(onClick = {
            mapProperties = mapProperties.copy(
                isBuildingEnabled = !mapProperties.isBuildingEnabled
            )
        }) {
            Text(text = "Toggle isBuildingEnabled")
        }
        Button(onClick = {
            mapUiSettings = mapUiSettings.copy(
                mapToolbarEnabled = !mapUiSettings.mapToolbarEnabled
            )
        }) {
            Text(text = "Toggle mapToolbarEnabled")
        }
    }
}

// ...or initialize the map by providing a googleMapOptionsFactory
// This should only be used for values that do not recompose the map such as
// map ID.
GoogleMap(
    googleMapOptionsFactory = {
        GoogleMapOptions().mapId("MyMapId")
    }
)

```

</details>

<details>
  <summary>Controlling a map's camera</summary>

### Controlling a map's camera

Camera changes and updates can be observed and controlled via `CameraPositionState`.

**Note**: `CameraPositionState` is the source of truth for anything camera
related. So, providing a camera position in `GoogleMapOptions` will be
overridden by `CameraPosition`.

```kotlin
val singapore = LatLng(1.35, 103.87)
val cameraPositionState: CameraPositionState = rememberCameraPositionState {
    position = CameraPosition.fromLatLngZoom(singapore, 11f)
}
Box(Modifier.fillMaxSize()) {
  GoogleMap(cameraPositionState = cameraPositionState)
  Button(onClick = {
    // Move the camera to a new zoom level
    cameraPositionState.move(CameraUpdateFactory.zoomIn())
  }) {
      Text(text = "Zoom In")
  }
}
```

Remember that the map must load before any camera state can be set. If you are using a LaunchedEffect, you must wait until the map has been loaded:

```kotlin
@Composable
fun MapScreen() {
var mapLoaded by remember { mutableStateOf(false) }

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        onMapLoaded = { mapLoaded = true }
    )

    if (mapLoaded) {
        LaunchedEffect(Unit) {
            // here the camera operations
        }
    }
}
```

</details>

<details>
  <summary>Drawing on a map</summary>

### Drawing on a map

Drawing on the map, such as adding markers, can be accomplished by adding child
composable elements to the content of the `GoogleMap`.

```kotlin
GoogleMap(
    googleMapOptionsFactory = {
        GoogleMapOptions().mapId("DEMO_MAP_ID")
    },
    //...
) {
    AdvancedMarker(
        state = MarkerState(position = LatLng(-34, 151)),
        title = "Marker in Sydney"
    )
    AdvancedMarker(
        state = MarkerState(position = LatLng(35.66, 139.6)),
        title = "Marker in Tokyo"
    )
}
```

You can customize a marker by using `PinConfig` with an `AdvancedMarker`.

```kotlin
val state = MyState()

GoogleMap(
    googleMapOptionsFactory = {
        GoogleMapOptions().mapId("DEMO_MAP_ID")
    },
    //...
) {
    val pinConfig = PinConfig.builder()
        .setBackgroundColor(Color.MAGENTA)
        .build()

    AdvancedMarker(
        state = MarkerState(position = LatLng(-34, 151)),
        title = "Magenta marker in Sydney",
        pinConfig = pinConfig
    )
}
```

</details>

<details>
  <summary>Shapes</summary>

### Shapes

A shape is an object on the map, tied to a latitude/longitude coordinate. Currently, android-maps-compose offers `Polyline`, `Polygon` and `Circle`. For all shapes, you can customize their appearance by altering a number of properties.


#### Polyline
A `Polyline` is a series of connected line segments that can form any shape you want and can be used to mark paths and routes on the map:

```kotlin
val polylinePoints = remember { listOf(singapore, singapore5) }

// ... 
Polyline(
    points = polylinePoints
)
```

You can use spans to individually color segments of a polyline, by creating StyleSpan objects:

```kotlin
val styleSpan = StyleSpan(
    StrokeStyle.gradientBuilder(
        Color.Red.toArgb(),
        Color.Green.toArgb(),
    ).build(),
)

// ...

val polylinePoints = remember { listOf(singapore, singapore5) }
val styleSpanList = remember { listOf(styleSpan) }

// ... 

Polyline(
    points = polylinePoints,
    spans = styleSpanList,
)
```

#### Polygon

A `Polygon` is an enclosed shape that can be used to mark areas on the map:

```kotlin
val polygonPoints = remember { listOf(singapore1, singapore2, singapore3) }


// ... 

Polygon(
    points = polygonPoints,
    fillColor = Color.Black.copy(alpha = 0.5f)
)
```

#### Circle

A Circle is a geographically accurate projection of a circle on the Earth's surface drawn on the map:

```kotlin
var circleCenter by remember { mutableStateOf(singapore) }

// ... 

Circle(
    center = circleCenter,
    fillColor = MaterialTheme.colors.secondary,
    strokeColor = MaterialTheme.colors.secondaryVariant,
    radius = 1000.0,
)
```

</details>

<details>
  <summary>Recomposing elements</summary>

### Recomposing elements

Markers and other elements need to be recomposed in the screen. To achieve recomposition, you can set mutable properties of state objects:

```kotlin
val markerState = rememberUpdatedMarkerState(position = singapore)

//...

LaunchedEffect(Unit) {
    repeat(10) {
        delay(5.seconds)
        val old = markerState.position
        markerState.position = LatLng(old.latitude + 1.0, old.longitude + 2.0)
    }
}
```

In the example above, recomposition occurs as `MarkerState.position` is updated with different values over time, shifting the Marker around the screen.


</details>
<details>
  <summary>Customizing a marker's info window</summary>

### Customizing a marker's info window

You can customize a marker's info window contents by using the
`MarkerInfoWindowContent` element, or if you want to customize the entire info
window, use the `MarkerInfoWindow` element instead. Both of these elements
accept a `content` parameter to provide your customization in a composable
lambda expression.

```kotlin
MarkerInfoWindowContent(
    //...
) { marker ->
    Text(marker.title ?: "Default Marker Title", color = Color.Red)
}

MarkerInfoWindow(
    //...
) { marker ->
    // Implement the custom info window here
    Column {
        Text(marker.title ?: "Default Marker Title", color = Color.Red)
        Text(marker.snippet ?: "Default Marker Snippet", color = Color.Red)
    }
}
```

</details>

<details>
  <summary>Street View</summary>

### Street View

You can add a Street View given a location using the `StreetView` composable.

1. Test whether a Street View location is valid with the the
`fetchStreetViewData` utility from the [`maps-compose-utils` library](#maps-compose-utility-library).

```kotlin
 streetViewResult =
    fetchStreetViewData(singapore, BuildConfig.MAPS_API_KEY)
```

2. Once the location is confirmed valid, add a Street View composable by providing a `StreetViewPanoramaOptions` object.

```kotlin
val singapore = LatLng(1.3588227, 103.8742114)
StreetView(
    streetViewPanoramaOptionsFactory = {
        StreetViewPanoramaOptions().position(singapore)
    }
)
```

</details>

<details>
  <summary>Controlling the map directly (experimental)</summary>

## Controlling the map directly (experimental)

Certain use cases may require extending the `GoogleMap` object to decorate / augment
the map. It can be obtained with the `MapEffect` Composable.
Doing so can be dangerous, as the `GoogleMap` object is managed by this library.

```kotlin
GoogleMap(
    // ...
) {
    MapEffect { map ->
        // map is the GoogleMap
    }
}
```

</details>

<details>
  <summary>Custom map views &amp; Navigation SDK (experimental)</summary>

### Custom map views & Navigation SDK (experimental)

To host a custom `ViewGroup` map container inside `GoogleMap`—such as the [Navigation SDK for Android](https://developers.google.com/maps/documentation/navigation/android-sdk)'s `NavigationView`—implement the `@MapsComposeExperimentalApi` `MapViewDelegate<out T : ViewGroup>` interface and pass a `mapViewDelegateFactory` to `GoogleMap` (`DefaultMapViewDelegate` wraps standard `MapView`).

When integrating the Navigation SDK, exclude `com.google.android.gms:play-services-maps` because the Navigation SDK already bundles the Maps SDK (and enable core library desugaring when `minSdk < 26`):

```kotlin
configurations.all {
    // IMPORTANT: Exclude play-services-maps because the Navigation SDK already bundles the Maps SDK.
    exclude(group = "com.google.android.gms", module = "play-services-maps")
}
```

Then pass your `MapViewDelegate` implementation via `mapViewDelegateFactory`:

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

> [!NOTE]
> `GoogleMap` takes ownership of `mapView` for the lifetime of the composable: it overwrites `mapView`'s untagged `tag` property, attaches an internal child container for Compose overlays and info windows, and calls `removeAllViews()` and clears `tag` on release.

See [`NavigationViewDelegate.kt`](navigation-app/src/main/java/com/google/maps/android/compose/navigation/NavigationViewDelegate.kt) and [`navigation-app/README.md`](navigation-app/README.md) for the full working sample.

</details>

## Maps Compose Utility Library

This library provides optional utilities in the `maps-compose-utils` library from the [Maps SDK for Android Utility Library](https://github.com/googlemaps/android-maps-utils).

### Clustering

The marker clustering utility helps you manage multiple markers at different zoom levels.
When a user views the map at a high zoom level, the individual markers show on the map. When the user zooms out, the markers gather together into clusters, to make viewing the map easier.

The [MarkerClusteringActivity](maps-app/src/main/java/com/google/maps/android/compose/demo/markerexamples/MarkerClusteringActivity.kt) demonstrates usage.

```kotlin
Clustering(
    items = items,
    // Optional: Handle clicks on clusters, cluster items, and cluster item info windows
    onClusterClick = { false },
    onClusterItemClick = { false },
    onClusterItemInfoWindowClick = { },
    // Optional: Custom rendering for clusters
    clusterContent = null,
    // Optional: Custom rendering for non-clustered items
    clusterItemContent = null,
    // Optional: Custom info windows for clusters and non-clustered items
    clusterInfoWindow = null,
    clusterItemInfoWindow = null,
)
```

`clusterInfoWindow` and `clusterItemInfoWindow` replace the entire info window, like `MarkerInfoWindow`. `clusterInfoWindowContent` and `clusterItemInfoWindowContent` customize only the content inside the default info window frame, like `MarkerInfoWindowContent`. To handle clicks and long clicks on a cluster's info window, use `onClusterInfoWindowClick` and `onClusterInfoWindowLongClick`.

### Heatmaps (experimental)

The `HeatmapTileOverlay` composable wraps `HeatmapTileProvider` and `TileOverlay` so you can visualize point density declaratively inside a `GoogleMap` from either unweighted `Collection<LatLng>` or weighted `Collection<WeightedLatLng>` data.

The [HeatmapTileOverlayActivity](maps-app/src/main/java/com/google/maps/android/compose/demo/HeatmapTileOverlayActivity.kt) demonstrates unweighted/weighted datasets, custom gradients, and reactive radius/opacity controls.

```kotlin
@OptIn(MapsComposeExperimentalApi::class)
GoogleMap(
    modifier = Modifier.fillMaxSize(),
    cameraPositionState = cameraPositionState,
) {
    HeatmapTileOverlay(
        data = points, // Pass a new immutable List instance when points change
        radius = 30,
        opacity = 0.7,
        gradient = HeatmapTileProvider.DEFAULT_GRADIENT,
    )
}
```

> [!NOTE]
> `HeatmapTileOverlay` detects data changes by reference (`!==`) to avoid scanning large point collections on every recomposition. Pass a new collection instance (for example via `toList()`) whenever the points change; in-place mutations to the same list are not detected.

### Data Layers — GeoJSON, KML, KMZ, and GPX (experimental)

Use `rememberDataLayer` together with `DataLayerOverlay` (single layer) or `DataSceneOverlay` (multiple layers) to asynchronously parse and render GeoJSON, KML, KMZ, and GPX datasets onto a `GoogleMap`.

`rememberDataLayer` / `rememberDataLayerFromStream` support loading from:
- **App assets**: `rememberDataLayer(assetName = "sample_bay_area.geojson")`
- **Raw resources**: `rememberDataLayer(rawResourceId = R.raw.sample_bay_area_kml, fileName = "sample_bay_area_kml.kml")`
- **Content/file URIs**: `rememberDataLayer(uri = selectedUri)`
- **Arbitrary streams** (remote URLs, `File`, or in-memory strings): `rememberDataLayerFromStream(key = url, fileName = "trail.gpx") { openInputStream(url) }`

While a new source is loading, the previously loaded layer remains visible to avoid flickering; if loading or parsing fails, the layer resets to `null` and `onError` is invoked. Pass `onFeatureClick` to handle taps on rendered markers, polylines, and polygons (return `true` on point clicks to suppress the default info window and camera move, or `false` to keep default behavior).

The [DataLayerOverlayActivity](maps-app/src/main/java/com/google/maps/android/compose/demo/DataLayerOverlayActivity.kt) demonstrates switching between GeoJSON, KML, and GPX sources, toggling Advanced Markers, and inspecting clicked features.

```kotlin
@OptIn(MapsComposeExperimentalApi::class)
val layer = rememberDataLayer(
    assetName = "sample_bay_area.geojson",
    onError = { error -> Log.e("DataLayer", "Failed to load layer", error) },
)

GoogleMap(
    modifier = Modifier.fillMaxSize(),
    cameraPositionState = cameraPositionState,
) {
    layer?.let {
        DataLayerOverlay(
            layer = it,
            onFeatureClick = { feature ->
                val title = feature.properties["title"] ?: feature.properties["name"]
                Log.d("DataLayer", "Clicked feature: $title")
                false // Return true to suppress default marker info window & camera move
            },
        )
    }
}
```

### Street View metadata utility

The `fetchStreetViewData` method provides functionality to check whether a location is supported in StreetView. You can avoid errors when adding a Street View panorama to an Android app by calling this metadata utility and only adding a Street View panorama if the response is OK.

> [!IMPORTANT]
> Be sure to [enable Street View Static API](https://goo.gle/enable-sv-static-api) on the project associated with your API key.

You can see example usage
in the [`StreetViewActivity`](https://github.com/googlemaps/android-maps-compose/blob/main/maps-app/src/main/java/com/google/maps/android/compose/demo/StreetViewActivity.kt) of the demo app:

```kotlin
 streetViewResult =
    fetchStreetViewData(singapore, BuildConfig.MAPS_API_KEY)
```

## Maps Compose Widgets

This library also provides optional composable widgets in the `maps-compose-widgets` library that you can use alongside the `GoogleMap` composable.

### ScaleBar

This widget shows the current scale of the map in feet and meters when zoomed into the map, changing to miles and kilometers, respectively, when zooming out. A `DisappearingScaleBar` is also included, which appears when the zoom level of the map changes, and then disappears after a configurable timeout period.

The [ScaleBarActivity](maps-app/src/main/java/com/google/maps/android/compose/demo/ScaleBarActivity.kt) demonstrates both of these, with the `DisappearingScaleBar` in the upper left corner and the normal base `ScaleBar` in the upper right:

![maps-compose-scale-bar-cropped](https://user-images.githubusercontent.com/928045/175665891-a0635004-2201-4392-83b3-0c6553b96926.gif)

Both versions of this widget leverage the `CameraPositionState` in `maps-compose` and therefore are very simple to configure with their defaults:

```kotlin
Box(Modifier.fillMaxSize()) {

    GoogleMap(
        modifier = Modifier.fillMaxSize(),
        cameraPositionState = cameraPositionState
    ) {
        // ... your map composables ...
    }

    ScaleBar(
        modifier = Modifier
            .padding(top = 5.dp, end = 15.dp)
            .align(Alignment.TopEnd),
        cameraPositionState = cameraPositionState
    )

    // OR

    DisappearingScaleBar(
        modifier = Modifier
            .padding(top = 5.dp, end = 15.dp)
            .align(Alignment.TopStart),
        cameraPositionState = cameraPositionState
    )
}
```

The colors of the text, line, and shadow are also all configurable (e.g., based on `isSystemInDarkTheme()` on a dark map). Similarly, the `DisappearingScaleBar` animations can be configured.

## Internal usage attribution ID

This library calls the `addInternalUsageAttributionId` method, which helps Google understand which libraries and samples are helpful to developers and is optional. Instructions for opting out of the identifier are provided below.

If you wish to disable this, you can do so by removing the initializer in your `AndroidManifest.xml` using the `tools:node="remove"` attribute:

```xml
<provider
    android:name="androidx.startup.InitializationProvider"
    android:authorities="${applicationId}.androidx-startup"
    android:exported="false"
    tools:node="merge">
    <meta-data
        android:name="com.google.maps.android.compose.utils.attribution.AttributionIdInitializer"
        tools:node="remove" />
</provider>
```

## Contributing

Contributions are welcome and encouraged! If you'd like to contribute, send us a [pull request] and refer to our [code of conduct] and [contributing guide].

## Terms of Service

This library uses Google Maps Platform services. Use of Google Maps Platform services through this library is subject to the Google Maps Platform [Terms of Service].

If your billing address is in the European Economic Area, effective on 8 July 2025, the [Google Maps Platform EEA Terms of Service](https://cloud.google.com/terms/maps-platform/eea) will apply to your use of the Services. Functionality varies by region. [Learn more](https://developers.google.com/maps/comms/eea/faq).

This library is not a Google Maps Platform Core Service. Therefore, the Google Maps Platform Terms of Service (e.g. Technical Support Services, Service Level Agreements, and Deprecation Policy) do not apply to the code in this library.

## Support

This library is offered via an open source [license]. It is not governed by the Google Maps Platform Support [Technical Support Services Guidelines], the [SLA], or the [Deprecation Policy]. However, any Google Maps Platform services used by the library remain subject to the Google Maps Platform Terms of Service.

This library adheres to [semantic versioning] to indicate when backwards-incompatible changes are introduced. Accordingly, while the library is in version 0.x, backwards-incompatible changes may be introduced at any time.

If you find a bug, or have a feature request, please [file an issue] on GitHub. If you would like to get answers to technical questions from other Google Maps Platform developers, ask through one of our [developer community channels]. If you'd like to contribute, please check the [contributing guide].

You can also discuss this library on our [Discord server].

[API key]: https://developers.google.com/maps/documentation/android-sdk/get-api-key
[API key instructions]: https://developers.google.com/maps/documentation/android-sdk/config#step_3_add_your_api_key_to_the_project
[maps-sdk]: https://developers.google.com/maps/documentation/android-sdk
[documentation]: https://googlemaps.github.io/android-maps-compose
[jetpack-compose]: https://developer.android.com/jetpack/compose

[code of conduct]: ?tab=coc-ov-file#readme
[contributing guide]: CONTRIBUTING.md
[Deprecation Policy]: https://cloud.google.com/maps-platform/terms
[developer community channels]: https://developers.google.com/maps/developer-community
[Discord server]: https://discord.gg/hYsWbmk
[file an issue]: https://github.com/googlemaps/android-maps-compose/issues/new/choose
[license]: LICENSE
[project]: https://developers.google.com/maps/documentation/android-sdk/cloud-setup
[pull request]: https://github.com/googlemaps/android-maps-compose/compare
[semantic versioning]: https://semver.org
[Sign up with Google Maps Platform]: https://console.cloud.google.com/google/maps-apis/start
[similar inquiry]: https://github.com/googlemaps/android-maps-compose/issues
[SLA]: https://cloud.google.com/maps-platform/terms/sla
[Technical Support Services Guidelines]: https://cloud.google.com/maps-platform/terms/tssg
[Terms of Service]: https://cloud.google.com/maps-platform/terms
