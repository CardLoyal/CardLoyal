plugins {
    id("com.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Локальный форк библиотеки ChipTextField v0.7.0-alpha05 (Apache 2.0).
// См. LICENSE.txt и NOTICE рядом с модулем.
android {
    namespace = "com.dokar.chiptextfield"

    compileSdk {
        version = release(37)
    }

    defaultConfig {
        minSdk = 24
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }
}

dependencies {
    api(platform("androidx.compose:compose-bom:2026.06.01"))
    api("androidx.compose.ui:ui")
    api("androidx.compose.foundation:foundation")
    api("androidx.compose.material3:material3")
}
