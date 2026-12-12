plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.mmp"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.example.mmp"
        minSdk = 26
        targetSdk = 34
        versionCode = 7
        versionName = "1.1.5"
    }

    buildTypes {
        debug {
            isMinifyEnabled = false
        }

        release {
            // Keep shrinking disabled until the reflection-heavy media and metadata paths
            // have dedicated release-build coverage.
            isMinifyEnabled = false
            isShrinkResources = false

            // Produces an installable release APK in CI. Replace with a private release
            // keystore before publishing updates to a wider audience or to an app store.
            signingConfig = signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }
}

dependencies {
    implementation("com.github.TeamNewPipe:NewPipeExtractor:v0.27.1")
    implementation("androidx.media3:media3-exoplayer:1.3.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.3.1")
    implementation("androidx.media3:media3-common:1.3.1")

    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation("androidx.compose.ui:ui:1.6.0")
    implementation("androidx.compose.ui:ui-graphics:1.6.0")
    implementation("androidx.compose.material3:material3:1.2.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.0")
    implementation("androidx.compose.animation:animation:1.6.0")
    implementation("androidx.media:media:1.7.0")
}
