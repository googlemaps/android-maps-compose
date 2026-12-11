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

plugins {
    id("android.maps.compose.KmpPublishingConventionPlugin")
    kotlin("native.cocoapods")
    alias(libs.plugins.compose.compiler)
}

kotlin {
    android {
        namespace = "com.google.maps.android.compose.multiplatform"
        compileSdk {
            version = release(libs.versions.androidCompileSdk.get().toInt()) {
                minorApiLevel = libs.versions.androidCompileSdkMinor.get().toInt()
            }
        }
        minSdk = libs.versions.androidMinSdk.get().toInt()

        // Runs commonTest on the JVM as well as on the iOS simulator.
        withHostTestBuilder {
        }.configure {
            isReturnDefaultValues = true
        }
    }

    cocoapods {
        summary = "Multiplatform Google Maps wrapper"
        homepage = "https://github.com/googlemaps/android-maps-compose"
        version = project.version.toString()
        ios.deploymentTarget = "16.0"
        pod("GoogleMaps") {
            version = "10.14.0.0"
        }
        framework {
            baseName = "maps_compose_multiplatform"
            isStatic = true
            linkerOpts("-lc++")
            linkerOpts("-framework", "Accelerate")
            linkerOpts("-framework", "CoreData")
            linkerOpts("-framework", "CoreGraphics")
            linkerOpts("-framework", "CoreImage")
            linkerOpts("-framework", "CoreLocation")
            linkerOpts("-framework", "CoreText")
            linkerOpts("-framework", "GLKit")
            linkerOpts("-framework", "ImageIO")
            linkerOpts("-framework", "Metal")
            linkerOpts("-framework", "OpenGLES")
            linkerOpts("-framework", "QuartzCore")
            linkerOpts("-framework", "Security")
            linkerOpts("-framework", "SystemConfiguration")
            linkerOpts("-framework", "UIKit")
        }
    }

    sourceSets {
        commonMain {
            dependencies {
                implementation(libs.compose.multiplatform.runtime)
                implementation(libs.compose.multiplatform.foundation)
                implementation(libs.compose.multiplatform.ui)
                // Multiplatform clustering from the android-maps-utils KMP branch, published as
                // a snapshot (see settings.gradle.kts). It shares its artifactId with the AAR that
                // maps-compose-utils pulls from Maven Central, so the two resolve to one module.
                api(libs.maps.utils.kmp.maps.model)
                api(libs.maps.utils.kmp.core)
                api(libs.maps.utils.kmp.clustering)
            }
        }
        commonTest {
            dependencies {
                implementation(libs.kotlin.test)
                implementation(libs.kotlinx.coroutines.test)
            }
        }
        androidMain {
            dependencies {
                // Link the existing maps-compose module locally
                api(project(":maps-compose"))
            }
        }
        iosMain {
            dependencies {
                // Uses native MapKit via platform libraries
            }
        }
    }
}

mavenPublishing {
    coordinates(artifactId = "maps-compose-multiplatform")
}

// A release must not depend on a snapshot of android-maps-utils: consumers could not resolve it,
// and it would change under them. Move mapsutilsKmp to a release before publishing one.
val mapsUtilsKmpVersion = libs.versions.mapsutilsKmp.get()
tasks.withType<PublishToMavenRepository>().configureEach {
    val releasing = !project.version.toString().endsWith("-SNAPSHOT")
    doFirst {
        check(!(releasing && mapsUtilsKmpVersion.endsWith("-SNAPSHOT"))) {
            "Cannot publish ${project.version} of maps-compose-multiplatform against " +
                "android-maps-utils $mapsUtilsKmpVersion. Update mapsutilsKmp in " +
                "gradle/libs.versions.toml to a released version first."
        }
    }
}
