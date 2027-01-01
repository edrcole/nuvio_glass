import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

/* The same names as the phone app's local.properties: both have to be signed with the same key. */
val local = Properties().apply { rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) } }
fun key(name: String) = local.getProperty("NUVIO_RELEASE_$name")?.takeIf { it.isNotBlank() }
val store = key("STORE_FILE")?.let(rootProject::file)

android {
    namespace = "com.nuvio.one.wear"
    compileSdk { version = release(37) { minorApiLevel = 1 } }

    signingConfigs {
        create("release") {
            if (store != null) { storeFile = store; storePassword = key("STORE_PASSWORD"); keyAlias = key("KEY_ALIAS"); keyPassword = key("KEY_PASSWORD") }
        }
    }
    defaultConfig {
        // Has to stay the phone app's id, or the watch and the phone can't talk to each other.
        applicationId = "app.onetube.mobile"
        minSdk = 30
        targetSdk = 36
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
    buildTypes {
        debug { applicationIdSuffix = ".debug"; versionNameSuffix = "-debug" }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (store != null) signingConfig = signingConfigs.getByName("release")
        }
    }
    buildFeatures { compose = true; buildConfig = true }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_11; targetCompatibility = JavaVersion.VERSION_11 }
    packaging { resources.excludes += "/META-INF/{AL2.0,LGPL2.1}" }
}

dependencies {
    implementation(project(":protocol"))
    implementation("androidx.activity:activity-compose:1.13.1")
    implementation("androidx.wear.compose:compose-foundation:1.7.2")
    implementation("androidx.wear.compose:compose-material3:1.7.2")
    implementation("androidx.wear:wear-input:1.2.0")
    implementation("androidx.wear:wear-ongoing:1.1.1")
    implementation("androidx.wear:wear-remote-interactions:1.2.0")
    implementation("androidx.wear.tiles:tiles:1.6.2")
    implementation("androidx.wear.watchface:watchface-complications-data-source-ktx:1.3.0")
    implementation("androidx.concurrent:concurrent-futures-ktx:1.3.0")
    implementation("com.google.android.gms:play-services-wearable:20.0.1")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
    implementation("com.squareup.okhttp3:okhttp:5.5.0")
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
    // Run by hand on an emulator with the pretend TV: see README.md.
    androidTestImplementation("androidx.compose.ui:ui-test-junit4:1.13.0-beta01")
    androidTestImplementation("androidx.test:runner:1.7.0")
    debugImplementation("androidx.wear.tiles:tiles-renderer:1.6.2")
}
