plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.krabz.rallyrun"
    compileSdk = 35
    sourceSets {
        getByName("main") {
            assets.srcDir("src/main/assets")
        }
    }
    androidResources {
        noCompress += "gz"
    }
    defaultConfig {
        // One-time signing transition: keep existing Preview installs and their data intact.
        applicationId = "com.krabz.rallyrun.next"
        minSdk = 23
        targetSdk = 35
        versionCode = 40
        versionName = "0.40.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    signingConfigs.getByName("debug") {
        providers.environmentVariable("RALLYRUN_KEYSTORE").orNull?.let { path ->
            storeFile = file(path)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
}
dependencies {
    implementation("androidx.core:core:1.13.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    implementation("androidx.media3:media3-exoplayer:1.5.1")
    implementation("androidx.media3:media3-session:1.5.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
}
