plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    // Uncomment setelah menambahkan agconnect-services.json resmi dari Huawei AppGallery Connect:
    // id("com.huawei.agconnect")
}

android {
    namespace = "com.fitnav.pro"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.fitnav.pro"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"

        val watchFingerprint = System.getenv("FITNAV_WATCH_FINGERPRINT")
            ?.takeIf { it.isNotBlank() }
            ?: "REPLACE_WITH_LITE_WEARABLE_FINGERPRINT"
        val agcAppId = System.getenv("FITNAV_AGC_APP_ID")
            ?.takeIf { it.isNotBlank() }
            ?: "REPLACE_WITH_AGC_APP_ID"

        manifestPlaceholders["agcAppId"] = agcAppId

        // Konfigurasi target Watch App (Huawei Watch Fit 5 Pro Lite Wearable)
        buildConfigField("String", "WATCH_PKG_NAME", "\"com.fitnav.pro.watch\"")
        buildConfigField("String", "WATCH_FINGERPRINT", "\"$watchFingerprint\"")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
        buildConfig = true
    }
}

dependencies {
    // Huawei Wear Engine SDK untuk komunikasi Bluetooth P2P ke Huawei Watch Fit 5 Pro
    implementation("com.huawei.hms:wearengine:5.0.3.304")

    // OpenStreetMap map widget untuk preview peta di layar HP
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    // Networking & Async (Nominatim, OSRM, Overpass API)
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Jetpack Compose & Material 3
    val composeBom = platform("androidx.compose:compose-bom:2024.11.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
}
