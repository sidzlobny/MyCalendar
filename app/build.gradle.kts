plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "ru.mycalendar.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "ru.mycalendar.app"
        minSdk = 26
        targetSdk = 34
        // номер сборки GitHub растёт с каждой сборкой, поэтому новый APK ставится поверх старого
        versionCode = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionName = "1." + (System.getenv("GITHUB_RUN_NUMBER") ?: "0")
    }

    // Постоянный ключ подписи: обновления устанавливаются поверх, без удаления приложения.
    // Ключ личный, для своего телефона. Для публикации в магазине нужен отдельный секретный ключ.
    signingConfigs {
        create("personal") {
            storeFile = file("signing/mycalendar.jks")
            storePassword = "mycalendar2026"
            keyAlias = "mycalendar"
            keyPassword = "mycalendar2026"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("personal")
        }
        debug {
            signingConfig = signingConfigs.getByName("personal")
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
        kotlinCompilerExtensionVersion = "1.5.14"
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.06.00")
    implementation(composeBom)

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    // виджет на рабочий стол
    implementation("androidx.glance:glance-appwidget:1.1.0")
}
