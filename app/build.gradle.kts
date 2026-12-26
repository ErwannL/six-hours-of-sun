plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.erwannl.sixhours"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.erwannl.sixhours"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "2.0.0-beta1"
        ndk { abiFilters += "arm64-v8a" }
    }

    buildTypes {
        // What players get. It cannot be debugged, and Android runs it several times as fast. The key is the one of
        // the debug build, so that either can replace the other on a headset and keep the player's gardens.
        release { signingConfig = signingConfigs.getByName("debug") }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    kotlinOptions { jvmTarget = "11" }
    buildFeatures { compose = true }
    // The tests of Game run without a headset: what little it touches of Android may answer nothing.
    testOptions { unitTests.isReturnDefaultValues = true }
}

dependencies {
    implementation(project(":core"))
    implementation(platform(libs.spatial.bom))
    implementation(libs.spatial.core)
    implementation(libs.spatial.foundation)
    implementation(libs.spatial.tracking)
    implementation(libs.spatial.ui.platform)
    implementation(libs.spatial.ui.foundation)
    implementation(libs.spatial.ui.design)
    implementation(libs.androidx.core)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.compose)
    testImplementation(kotlin("test"))
}

// The PICO UI toolkit ships its own build of these Compose modules.
configurations.all {
    exclude("androidx.compose.ui", "ui")
    exclude("androidx.compose.ui", "ui-graphics")
    exclude("androidx.compose.ui", "ui-text")
    exclude("androidx.compose.foundation", "foundation")
}
