import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("org.jetbrains.kotlin.plugin.serialization")
}

val versionProps = Properties().apply { rootProject.file("version.properties").inputStream().use { load(it) } }

android {
    namespace = "edu.itu.softsensors.highthree"
    compileSdk = 34

    defaultConfig {
        applicationId = "edu.itu.softsensors.highthree"
        minSdk = 26
        targetSdk = 34
        ndk {
            // 64-bit ARM phones only: keeps the APK small; all arm64 libs are 16 KB aligned
            abiFilters += listOf("arm64-v8a")
        }
        // version.properties is bumped by tools/release_app.ps1
        versionCode = versionProps.getProperty("code").trim().toInt()
        versionName = versionProps.getProperty("name").trim()
    }

    buildTypes {
        release {
            isMinifyEnabled = false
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
    androidResources {
        // keep .task model files uncompressed so MediaPipe can memory-map them; the squat clip is played via openFd
        noCompress += listOf("task", "mp4")
    }
    packaging {
        // native libs stay uncompressed + 16 KB zip-aligned in the APK (Android 15+ 16 KB page-size devices)
        jniLibs.useLegacyPackaging = false
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.navigation:navigation-compose:2.8.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")

    val camerax = "1.4.2" // 1.3.x ships libimage_processing_util_jni.so with 4 KB LOAD alignment
    implementation("androidx.camera:camera-core:$camerax")
    implementation("androidx.camera:camera-camera2:$camerax")
    implementation("androidx.camera:camera-lifecycle:$camerax")
    implementation("androidx.camera:camera-view:$camerax")

    // newest stable with minSdk <= 26 (1.3.0 needs 28); its libmediapipe_tasks_jni.so (tasks-core) is already 16 KB aligned
    implementation("com.google.mediapipe:tasks-vision:1.2.3")
    implementation("org.jetbrains.kotlinx:kotlinx-serialization-json:1.7.3")

    debugImplementation("androidx.compose.ui:ui-tooling")

    testImplementation("junit:junit:4.13.2")
}
