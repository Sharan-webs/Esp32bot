import java.io.File
import java.net.URI

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.teamrizz.campuswhellie"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.teamrizz.campuswhellie"
        minSdk = 26
        targetSdk = 34
        versionCode = 6
        versionName = "6.0"
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }

    // one fixed debug key, so each new build installs over the last one
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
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
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.14"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

// downloads the offline listening model (about 36 MB) once, while building
val fetchEarsModel by tasks.registering {
    val name = "vosk-model-small-en-in-0.4"
    val assets = file("src/main/assets/model")
    val zip = layout.buildDirectory.file("$name.zip").get().asFile
    onlyIf { !File(assets, "ready").exists() }
    doLast {
        zip.parentFile.mkdirs()
        URI("https://alphacephei.com/vosk/models/$name.zip").toURL().openStream().use { input ->
            zip.outputStream().use { input.copyTo(it) }
        }
        delete(assets)
        copy {
            from(zipTree(zip))
            into(assets)
            eachFile { path = path.substringAfter('/') }
            includeEmptyDirs = false
        }
        File(assets, "ready").writeText(name)
    }
}
tasks.named("preBuild") { dependsOn(fetchEarsModel) }

dependencies {
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.75@aar")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")

    implementation("androidx.camera:camera-core:1.3.4")
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
}
