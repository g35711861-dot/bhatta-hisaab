plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

// Fixed signing key (v2.1 onward): when KEYSTORE_PATH env is set (GitHub Actions
// secret or local build), every build is signed with the same key so updates
// install over the old app and data stays. Without it, Gradle's default debug
// key is used (compile check only — do not ship that APK).
val keystorePath: String? = System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() }

android {
    namespace = "com.manish.bhattahisaab"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.manish.bhattahisaab"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "2.1"
        ndk { abiFilters += "arm64-v8a" }
    }
    signingConfigs {
        if (keystorePath != null) {
            create("fixed") {
                storeFile = file(keystorePath)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = System.getenv("KEY_ALIAS") ?: "bhatta"
                keyPassword = System.getenv("KEY_PASSWORD") ?: System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }
    buildTypes {
        debug {
            if (keystorePath != null) signingConfig = signingConfigs.getByName("fixed")
        }
        release {
            isMinifyEnabled = false
            if (keystorePath != null) signingConfig = signingConfigs.getByName("fixed")
        }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("com.google.mlkit:text-recognition:16.0.1")
    implementation("com.google.mlkit:text-recognition-devanagari:16.0.1")
}
