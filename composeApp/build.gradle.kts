import org.gradle.kotlin.dsl.coreLibraryDesugaring
import org.gradle.kotlin.dsl.invoke
import org.jetbrains.kotlin.gradle.ExperimentalKotlinGradlePluginApi
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.androidApplication)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.composeCompiler)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlinx.serialization)

    id("androidx.room") version "2.6.1" apply false
}

val ktor_version = "2.3.11"

kotlin {
    androidTarget {
        @OptIn(ExperimentalKotlinGradlePluginApi::class)
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
        }
    }

    sourceSets {
        androidMain.dependencies {

            implementation(compose.preview)
            implementation(libs.androidx.activity.compose)

            // Vosk library for speech recognition
            implementation(libs.vosk)

            // Room database
            implementation(libs.room.runtime)
            implementation(libs.room.ktx)

            // Decompose
            implementation(libs.decompose)
            implementation(libs.decompose.compose)

            // Koin
            implementation(libs.koin.core)
            implementation(libs.koin.android)
            implementation(libs.koin.androidx.compose)

            // Other
            implementation(libs.kotlinx.datetime)
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)

            implementation(project(":models"))
implementation("com.github.gkonovalov.android-vad:webrtc:2.0.10")
            implementation("io.github.givimad:whisper-jni:1.6.1")
            // Ktor for model downloading and WebSocket STT
            implementation(libs.ktor.client.okhttp)
            implementation(libs.ktor.client.contentNegotiation)
            implementation(libs.ktor.client.websockets)
            implementation(libs.ktor.serialization.kotlinx.json)
            implementation("io.ktor:ktor-client-logging:$ktor_version")  // HTTP logging
            implementation("io.ktor:ktor-client-core:$ktor_version")     // Timeout/retry plugins
            
            // QRCode
            implementation("androidx.camera:camera-camera2:1.4.0")
            implementation("androidx.camera:camera-lifecycle:1.4.0")
            implementation("androidx.camera:camera-view:1.4.0")
            implementation("androidx.camera:camera-mlkit-vision:1.4.0")
            implementation("com.google.mlkit:barcode-scanning:17.3.0")
            
            // DataStore
            implementation("androidx.datastore:datastore-preferences:1.1.1")
            
            // SLF4J for Ktor logging
            implementation("org.slf4j:slf4j-android:1.7.36")
            
            // Napier for custom logging
            implementation("io.github.aakira:napier:2.6.1")
        }
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.components.resources)
            implementation(compose.components.uiToolingPreview)
            implementation(compose.materialIconsExtended)
            implementation(libs.androidx.lifecycle.viewmodelCompose)
            implementation(libs.androidx.lifecycle.runtimeCompose)
        }
        commonTest.dependencies {
        }
    }
}

android {
    namespace = "dev.onelenyk.laas"
    compileSdk = libs.versions.android.compileSdk.get().toInt()

    defaultConfig {
        applicationId = "dev.onelenyk.laas"
        minSdk = libs.versions.android.minSdk.get().toInt()
        targetSdk = libs.versions.android.targetSdk.get().toInt()
        versionCode = 1
        versionName = "1.0"

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = true
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
    buildTypes {
        getByName("release") {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    lint {
        disable.add("NullSafeMutableLiveData")
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
    add("kspAndroid", libs.room.compiler)
}