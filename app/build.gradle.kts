import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Параметры подписи release-сборки. Берутся из keystore.properties в корне
// проекта (файл в .gitignore) или из переменных окружения — так CI подписывает
// APK, не храня пароли в репозитории.
// storeFile, storePassword, keyAlias, keyPassword.
val keystorePropertiesText = providers.fileContents(
    rootProject.layout.projectDirectory.file("keystore.properties"),
).asText.orNull
val keystoreProperties = Properties().apply {
    keystorePropertiesText?.let { load(it.reader()) }
}

fun signingValue(property: String, environment: String): String? =
    providers.environmentVariable(environment).orNull
        ?: keystoreProperties.getProperty(property)

val releaseStorePath = signingValue("storeFile", "CARDLOYAL_KEYSTORE_FILE")
val releaseStorePassword = signingValue("storePassword", "CARDLOYAL_KEYSTORE_PASSWORD")
val releaseKeyAlias = signingValue("keyAlias", "CARDLOYAL_KEY_ALIAS")
val releaseKeyPassword = signingValue("keyPassword", "CARDLOYAL_KEY_PASSWORD")

android {
    namespace = "ru.kopchan.cardloyal"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "ru.kopchan.cardloyal"
        minSdk = 24
        targetSdk = 37
        versionCode = 5
        versionName = "1.3.1"
    }

    // Универсальный APK + отдельные APK под каждую ABI (ML Kit содержит
    // нативные библиотеки, поэтому «тонкие» сборки заметно меньше).
    splits {
        abi {
            isEnable = true
            reset()
            include("armeabi-v7a", "arm64-v8a", "x86", "x86_64")
            isUniversalApk = true
        }
    }

    signingConfigs {
        val storePath = releaseStorePath
        if (!storePath.isNullOrBlank()) {
            create("release") {
                storeFile = rootProject.file(storePath)
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword ?: releaseStorePassword
            }
        }
    }

    buildTypes {
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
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
    // Настоящий org.json для JVM-тестов: в android.jar методы-заглушки.
    testImplementation("org.json:json:20240303")
}
