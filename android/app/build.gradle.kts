plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Public settings of the project catalog. Empty means the app says it is not connected.
fun catalogSetting(property: String, variable: String): String =
    (project.findProperty(property) as String? ?: System.getenv(variable)).orEmpty().trim()
        .replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "dev.astrava.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "dev.astrava.launcher"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField("String", "CATALOG_URL", "\"${catalogSetting("astra.catalogUrl", "ASTRA_CATALOG_URL")}\"")
        buildConfigField("String", "CATALOG_KEY", "\"${catalogSetting("astra.catalogKey", "ASTRA_CATALOG_KEY")}\"")

        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    sourceSets {
        getByName("main") {
            java.srcDirs(
                "src/main/kotlin",
                "../system-bridge/src/main/kotlin"
            )
            jniLibs.srcDir("src/main/jniLibs")
        }
    }

    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
    // Android's unit-test stubs do not implement org.json.
    testImplementation("org.json:json:20240303")
}
