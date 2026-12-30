plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}
android {
    namespace = "com.kuweera.freeconnectvpn"
    compileSdk { version = release(37) { minorApiLevel = 1 } }
    defaultConfig {
        applicationId = "com.kuweera.freeconnectvpn"
        minSdk = 26
        targetSdk = 36
        // Real phones only; leaves out emulator builds of the engine to save space.
        ndk { abiFilters += listOf("armeabi-v7a", "arm64-v8a") }
        versionCode = 6
        versionName = "0.6.0"
    }
    // A fixed key (from GitHub secrets) lets a new build install over the old one.
    val keystore = System.getenv("FC_KEYSTORE")
    if (!keystore.isNullOrBlank()) {
        signingConfigs {
            getByName("debug") {
                storeFile = file(keystore)
                storePassword = System.getenv("FC_KEYSTORE_PASSWORD")
                keyAlias = "freeconnect"
                keyPassword = System.getenv("FC_KEYSTORE_PASSWORD")
            }
        }
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
dependencies {
    // Built in CI from XTLS/libXray; see .github/workflows/build.yml.
    implementation(files("libs/libXray.aar"))
    implementation(project(":core:common"))
    implementation(project(":core:config"))
    implementation(project(":core:database"))
    implementation(project(":core:network"))
    implementation(project(":feature:importer"))
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:2.11.0")
    implementation(project(":feature:home"))
    implementation(project(":feature:servers"))
    implementation(project(":feature:settings"))
    implementation(platform("androidx.compose:compose-bom:2026.11.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.13.0")
}
