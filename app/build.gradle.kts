plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }
android {
    namespace = "com.riellabs.sendly"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.riellabs.sendly"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "1.00"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs { create("tetap") {
        val k = System.getenv("KEYSTORE_TETAP")
        if (k != null) { storeFile = file(k); storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android" }
    } }
    buildTypes {
        debug { if (System.getenv("KEYSTORE_TETAP") != null) signingConfig = signingConfigs.getByName("tetap") }
        release { isMinifyEnabled = false; if (System.getenv("KEYSTORE_TETAP") != null) signingConfig = signingConfigs.getByName("tetap") }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
}
dependencies { implementation(files("../libs/zxing-core.jar")) }
