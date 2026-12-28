plugins {
    id("com.android.application")
}

android {
    namespace = "de.stegmann.kameravorleser"
    compileSdk = 36
    ndkVersion = "28.2.13676358"

    buildFeatures {
        prefab = true
    }

    defaultConfig {
        applicationId = "de.stegmann.kameravorleser"
        minSdk = 23
        targetSdk = 35
        versionCode = 18
        versionName = "1.10"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        externalNativeBuild {
            cmake {
                abiFilters("arm64-v8a")
            }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    compileOptions {
        isCoreLibraryDesugaringEnabled = true
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    coreLibraryDesugaring("com.android.tools:desugar_jdk_libs:2.1.5")
    testImplementation("junit:junit:4.13.2")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    val cameraX = "1.6.1"

    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.camera:camera-core:$cameraX")
    implementation("androidx.camera:camera-camera2:$cameraX")
    implementation("androidx.camera:camera-lifecycle:$cameraX")
    implementation("androidx.camera:camera-view:$cameraX")

    // Das OCR-Modell ist in der App enthalten: sofort einsatzbereit, auch offline.
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Kartoffel-TinyVoca-v0.4 Offline-TTS (73 deutsche Stimmen) läuft lokal via ONNX Runtime.
    // 1.21.1 ist 16-KB-Page-aligned für arm64-v8a (z. B. Pixel 10 Pro); minSdk 23 bleibt via tools:overrideLibrary erhalten.
    implementation("com.microsoft.onnxruntime:onnxruntime-android:1.21.1")
    testImplementation("com.microsoft.onnxruntime:onnxruntime:1.21.1")

    // NeuTTS Mini 1 Offline-Streaming-TTS (GGML, 16-KB-aligned arm64-v8a, ohne Telemetrie).
    implementation(files("libs/neutts.aar"))
}

