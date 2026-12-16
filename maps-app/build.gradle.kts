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

import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("com.google.android.libraries.mapsplatform.secrets-gradle-plugin")
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.screenshot)
    // Builds the release variants that :baselineprofile runs to generate the libraries' profiles.
    id("androidx.baselineprofile")
    jacoco
}

android {
    lint {
        sarifOutput = layout.buildDirectory.file("reports/lint-results.sarif").get().asFile
    }

    buildTypes {
        getByName("debug") {
            enableAndroidTestCoverage = true
        }
        getByName("release") {
            enableAndroidTestCoverage = true
        }
        // Used by :baselineprofile to generate the libraries' Baseline Profiles and to benchmark them.
        // The androidx.baselineprofile plugin does not add these on this AGP version, so they are
        // declared here, matching what it would create: release, not minified, not instrumented
        // for coverage, profileable and signed with the debug key.
        listOf("nonMinifiedRelease", "benchmarkRelease").forEach { name ->
            create(name) {
                initWith(getByName("release"))
                matchingFallbacks += "release"
                isMinifyEnabled = false
                isShrinkResources = false
                isDebuggable = false
                isProfileable = true
                enableAndroidTestCoverage = false
                enableUnitTestCoverage = false
                signingConfig = signingConfigs.getByName("debug")
            }
        }
    }

    namespace = "com.google.maps.android.compose.demo"
    compileSdk {
        version = release(libs.versions.androidCompileSdk.get().toInt()) {
            minorApiLevel = libs.versions.androidCompileSdkMinor.get().toInt()
        }
    }

    // Needed by the legacy map renderer on devices with older Google Play services.
    // See the <uses-library> comment in AndroidManifest.xml.
    useLibrary("org.apache.http.legacy")

    defaultConfig {
        // Kept from before the demo moved to its own namespace, so installs and CI keep working.
        applicationId = "com.google.maps.android.compose"
        minSdk = libs.versions.androidMinSdk.get().toInt()
        targetSdk = libs.versions.androidTargetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Resource-enabled host tests do not receive the Secrets plugin's variant placeholders.
        // The plugin overrides this fallback for app variants when a real key is configured.
        manifestPlaceholders["MAPS_API_KEY"] = "YOUR_API_KEY"
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    @Suppress("UnstableApiUsage")
    experimentalProperties["android.experimental.enableScreenshotTest"] = true

    packaging {
        resources {
            pickFirsts += listOf(
                "META-INF/LICENSE.md",
                "META-INF/LICENSE-notice.md"
            )
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        freeCompilerArgs.addAll(
            "-opt-in=kotlin.RequiresOptIn"
        )
    }
}

screenshotTests {
    imageDifferenceThreshold = 0.035f // 3.5%
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material)
    implementation(libs.androidx.compose.material3)
    implementation(libs.kotlin)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.compose.ui.preview.tooling)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.material)
    implementation(libs.androidx.compose.material.icons.extended.android)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.test.compose.ui.manifest)
    debugImplementation(libs.leakcanary.android)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso)
    androidTestImplementation(libs.androidx.test.junit.ktx)
    androidTestImplementation(libs.test.junit)
    androidTestImplementation(libs.androidx.test.compose.ui)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.truth)
    androidTestImplementation(libs.mockk.android)

    testImplementation(kotlin("test"))
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.compose.ui)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.maps.testing.golden)
    testImplementation(libs.maps.testing.robolectric)
    testImplementation(libs.mockk)
    testImplementation(libs.robolectric)
    testImplementation(libs.test.junit)
    testImplementation(libs.truth)

    screenshotTestImplementation(kotlin("test"))
    screenshotTestImplementation(libs.androidx.compose.ui.tooling)
    screenshotTestImplementation(libs.mockk.android)
    screenshotTestImplementation(libs.screenshot.validation.api)

    // Instead of the lines below, regular apps would load these libraries from Maven according to
    // the README installation instructions
    implementation(project(":maps-compose"))
    implementation(project(":maps-compose-widgets"))
    implementation(project(":maps-compose-utils"))
    implementation(project(":maps-compose-multiplatform-demo"))
}

secrets {
    // To add your Maps API key to this project:
    // 1. If the secrets.properties file does not exist, create it in the same folder as the local.properties file.
    // 2. Add this line, where YOUR_API_KEY is your API key:
    //        MAPS_API_KEY=YOUR_API_KEY
    propertiesFileName = "secrets.properties"

    // A properties file containing default secret values. This file can be
    // checked in version control.
    defaultPropertiesFileName = "local.defaults.properties"
}


// The emulator tests live mostly in maps-app, but the code they exercise is mostly in the
// library modules. Each module's createDebugCoverageReport only reports its own classes, so the
// library code exercised from maps-app was never counted. These reports read the coverage data
// of every emulator test run and report one library module each.
val libraryModules = listOf("maps-compose", "maps-compose-utils", "maps-compose-widgets")
val emulatorTestModules = listOf("maps-app", "maps-compose-widgets")

val createLibraryCoverageReports = tasks.register("createLibraryCoverageReports") {
    group = "verification"
    description = "Instrumentation coverage of each library module, from all emulator test runs."
}

libraryModules.forEach { module ->
    val taskName = module.split("-").joinToString("") { it.replaceFirstChar(Char::uppercase) }
    val report = tasks.register<JacocoReport>("create${taskName}CoverageReport") {
        group = "verification"
        description = "Instrumentation coverage of $module, from all emulator test runs."
        emulatorTestModules.forEach { testModule ->
            mustRunAfter(":$testModule:createDebugCoverageReport")
        }
        executionData.setFrom(
            emulatorTestModules.map { testModule ->
                val coverageDir =
                    "$testModule/build/outputs/code_coverage/debugAndroidTest/connected"
                fileTree(rootProject.layout.projectDirectory.dir(coverageDir)) {
                    include("**/*.ec")
                }
            }
        )
        val classesDir = "$module/build/intermediates/built_in_kotlinc/debug"
        classDirectories.setFrom(
            fileTree(rootProject.layout.projectDirectory.dir(classesDir)) {
                exclude("**/R.class", "**/R$*.class", "**/BuildConfig.*", "**/Manifest*.*")
            }
        )
        sourceDirectories.setFrom(rootProject.file("$module/src/main/java"))
        reports {
            xml.required.set(true)
            xml.outputLocation.set(
                layout.buildDirectory.file("reports/library-coverage/$module.xml")
            )
            html.required.set(false)
        }
    }
    createLibraryCoverageReports.configure { dependsOn(report) }
}
