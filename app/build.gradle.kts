plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "ru.kopchan.cardloyal"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ru.kopchan.cardloyal"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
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
    implementation(platform("androidx.compose:compose-bom:2026.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.core:core-ktx:1.19.1")

    // ChipTextField — нативное поле ввода с чипсами (Material 3).
    // Локальный форк из thirdparty/chiptextfield: позволяет перехватывать
    // пустой Enter (Done) и показывать подсказку при наличии чипсов.
    implementation(project(":chiptextfield"))

    // CameraX для предпросмотра камеры
    implementation("androidx.camera:camera-core:1.6.2")
    implementation("androidx.camera:camera-camera2:1.6.2")
    implementation("androidx.camera:camera-lifecycle:1.6.2")
    implementation("androidx.camera:camera-view:1.6.2")

    // ML Kit — распознавание штрих- и QR-кодов
    implementation("com.google.mlkit:barcode-scanning:17.3.0")

    // ZXing — генерация изображения кода для показа карты
    implementation("com.google.zxing:core:3.5.4")

    // JUnit — юнит-тесты анализатора QR (version/ECC/маска/режим/правки)
    testImplementation("junit:junit:4.13.2")
}
