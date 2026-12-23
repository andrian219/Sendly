plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.riellabs.sendly"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.riellabs.sendly"
        minSdk = 26
        targetSdk = 34
        versionCode = 11
        versionName = "1.10"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs { create("tetap") {
        val k = System.getenv("KEYSTORE_TETAP")
        if (k != null) { storeFile = file(k); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
    } }
    buildFeatures { buildConfig = true }
    buildTypes {
        debug { if (System.getenv("KEYSTORE_TETAP") != null) signingConfig = signingConfigs.getByName("tetap") }
        release { isMinifyEnabled = false; if (System.getenv("KEYSTORE_TETAP") != null) signingConfig = signingConfigs.getByName("tetap") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("com.google.zxing:core:3.5.3")
    implementation("com.journeyapps:zxing-android-embedded:4.3.0") { isTransitive = false }
    implementation("androidx.core:core:1.9.0")
}
