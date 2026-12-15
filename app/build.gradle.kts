import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.teknorasoft.studylite"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.teknorasoft.studylite" // working name, can change until the first Play upload
        minSdk = 21 // Android 5: old phones are the point; unproven until tested on an API 21-23 image
        targetSdk = 35
        // bump both for every release; -PversionCode/-PversionName override them for update tests only
        // v0.1 is code 2: code 1 stays free for a release-signed test build that updates to the first release
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 5
        versionName = (project.findProperty("versionName") as String?) ?: "0.4"
        // where new versions are announced; a debug build can point elsewhere: -PupdateUrl=http://...
        val feed = (project.findProperty("updateUrl") as String?)
            ?: "https://github.com/Abdullah-Handal/studylite/releases/latest/download/update.json"
        buildConfigField("String", "UPDATE_URL", "\"$feed\"")
    }

    // The release key lives outside the repo (../studylite-keys); without it a release build stays unsigned.
    val keyProps = rootProject.file("../studylite-keys/keystore.properties")
    if (keyProps.exists()) {
        val k = Properties().apply { keyProps.inputStream().use { load(it) } }
        signingConfigs.create("release") {
            storeFile = file(k.getProperty("storeFile"))
            storePassword = k.getProperty("storePassword")
            keyAlias = k.getProperty("keyAlias")
            keyPassword = k.getProperty("keyPassword")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures {
        viewBinding = true
        buildConfig = true // BuildConfig.DEBUG shows the demo sites
    }
}

dependencies {
    // Only what the first screens (login, course list) use; add more when a screen needs it.
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.1.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // JSON: Android's built-in org.json, no extra library.
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303") // the real org.json for JVM tests (Android's is a stub there)
}
