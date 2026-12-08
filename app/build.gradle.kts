plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.aalezz.glauncher"
    compileSdk = 34
    ndkVersion = "26.1.10909125"

    defaultConfig {
        applicationId = "com.aalezz.glauncher"
        minSdk = 26
        targetSdk = 34
        versionCode = 1
        versionName = "0.1.0"

        ndk { abiFilters += listOf("arm64-v8a") }
        externalNativeBuild {
            cmake { cppFlags += "-std=c++17" }
        }
    }

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.22.1"
        }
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
    kotlinOptions { jvmTarget = "17" }

    // Motor de San Andreas: tools/sa-android/build.sh deja aquí las clases Java de SDL2 y SaActivity, y las
    // librerías en src/main/jniLibs/arm64-v8a, solo cuando el port compiló. Sin ellas el APK sale igual, sin motor.
    sourceSets {
        getByName("main") {
            java.srcDir("src/sa/java")
        }
    }

    packaging {
        // SDLActivity carga libmain.so desde nativeLibraryDir: las librerías tienen que quedar extraídas
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation("androidx.documentfile:documentfile:1.0.1")
    implementation("androidx.core:core-ktx:1.13.1")
}
