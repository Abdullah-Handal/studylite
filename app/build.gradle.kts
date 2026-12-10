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
        versionCode = (project.findProperty("versionCode") as String?)?.toInt() ?: 1
        versionName = (project.findProperty("versionName") as String?) ?: "0.1"
        // where new versions are announced; a debug build can point elsewhere: -PupdateUrl=http://...
        val feed = (project.findProperty("updateUrl") as String?)
            ?: "https://github.com/Abdullah-Handal/studylite/releases/latest/download/update.json"
        buildConfigField("String", "UPDATE_URL", "\"$feed\"")
    }

    buildTypes {
        release {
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
}
