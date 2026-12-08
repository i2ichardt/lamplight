plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "app.lamplight.reader"
    compileSdk = 35

    defaultConfig {
        applicationId = "app.lamplight.reader"
        minSdk = 26
        targetSdk = 35
        versionCode = 5
        versionName = "0.5.0"
        ndk {
            abiFilters += listOf("arm64-v8a", "armeabi-v7a")
        }
    }

    signingConfigs {
        create("lamplight") {
            storeFile = file("lamplight-debug.keystore")
            storePassword = "lamplight"
            keyAlias = "lamplight"
            keyPassword = "lamplight"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("lamplight")
        }
        release {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("lamplight")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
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

    sourceSets.getByName("main").assets.srcDir(layout.buildDirectory.dir("generated/voiceAssets"))
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("com.tom-roush:pdfbox-android:2.0.27.0")
    implementation("org.apache.commons:commons-compress:1.27.1")
    implementation(files("libs/sherpa-onnx-1.12.40.aar"))
}

val sherpaAar = layout.projectDirectory.file("libs/sherpa-onnx-1.12.40.aar").asFile

tasks.register("fetchSherpa") {
    outputs.file(sherpaAar)
    doLast {
        if (sherpaAar.exists() && sherpaAar.length() > 1_000_000L) return@doLast
        sherpaAar.parentFile.mkdirs()
        val remote = uri("https://github.com/k2-fsa/sherpa-onnx/releases/download/v1.12.40/sherpa-onnx-1.12.40.aar").toURL()
        remote.openStream().use { input -> sherpaAar.outputStream().use { output -> input.copyTo(output) } }
    }
}

tasks.named("preBuild").configure {
    dependsOn("fetchSherpa")
    dependsOn("fetchVoices")
}

val voiceAssets = layout.buildDirectory.dir("generated/voiceAssets")

tasks.register<Exec>("fetchVoices") {
    val script = rootProject.file("fetch-voices.sh")
    inputs.file(script)
    outputs.dir(voiceAssets)
    commandLine("bash", script.absolutePath, voiceAssets.get().asFile.absolutePath)
}
