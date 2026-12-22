plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}
val appVersion = rootProject.file("version.txt").readText().trim()
val shrink = findProperty("shrink") != "false"
val abis = (findProperty("abis") as String? ?: "arm64-v8a").split(",")

android {
    namespace = "app.ftl.speedtest"
    compileSdk = 35
    defaultConfig {
        applicationId = "app.ftl.speedtest"
        minSdk = 26
        targetSdk = 35
        versionCode = appVersion.split(".").fold(0) { code, part -> code * 10 + part.toInt() }
        versionName = appVersion
    }
    splits {
        abi {
            isEnable = true
            reset()
            include(*abis.toTypedArray())
            isUniversalApk = abis.size > 1
        }
    }
    signingConfigs {
        create("shared") {
            storeFile = file("signing.p12")
            storeType = "pkcs12"
            storePassword = "android"
            keyAlias = "key"
            keyPassword = "android"
        }
    }
    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("shared")
            isMinifyEnabled = shrink
            isShrinkResources = shrink
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
    buildFeatures { compose = true }
    packaging {
        jniLibs { useLegacyPackaging = true; keepDebugSymbols += "**/*.so" }
        resources { excludes += listOf("/META-INF/{AL2.0,LGPL2.1}", "/META-INF/*.version", "**/*.kotlin_builtins", "DebugProbesKt.bin", "kotlin-tooling-metadata.json") }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.animation:animation")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    implementation("org.yaml:snakeyaml:2.3")
}
