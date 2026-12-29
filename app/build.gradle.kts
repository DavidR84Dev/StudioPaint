plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "app.studiopaint"
    compileSdk = 34
    defaultConfig {
        applicationId = "app.studiopaint"
        minSdk = 29
        targetSdk = 34
        versionCode = 38
        versionName = "0.26.0"
    }
    // A fixed debug key (keystore/studiopaint-debug.p12, public on purpose) keeps the signature, and so the
    // Google OAuth SHA-1, the same across CI builds. Falls back to the machine default if the file is absent.
    val fixedKey = rootProject.file("keystore/studiopaint-debug.p12")
    if (fixedKey.exists()) {
        signingConfigs.getByName("debug") {
            storeFile = fixedKey; storeType = "pkcs12"
            storePassword = "android"; keyAlias = "androiddebugkey"; keyPassword = "android"
        }
    }
    // Release signing: the private key never lives in the repo. CI passes it through environment variables
    // (SP_KEYSTORE = path to the .p12, SP_STORE_PASS = its password; alias studiopaint).
    val releaseStore = System.getenv("SP_KEYSTORE")
    if (!releaseStore.isNullOrBlank()) {
        signingConfigs.create("release") {
            storeFile = file(releaseStore); storeType = "pkcs12"
            storePassword = System.getenv("SP_STORE_PASS"); keyAlias = "studiopaint"; keyPassword = System.getenv("SP_STORE_PASS")
        }
    }
    // Two flavours of the same app: "play" signs in with Google (play-services-auth, not free software, needs INTERNET);
    // "foss" has no Google code and no network permission, which is what F-Droid and a kids listing need.
    flavorDimensions += "dist"
    productFlavors {
        create("play") { dimension = "dist" }
        create("foss") { dimension = "dist" }
    }
    buildFeatures { compose = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.14" }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a", "x86_64")
            isUniversalApk = true
        }
    }
    buildTypes {
        release {
            isMinifyEnabled = false
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.1")
    implementation("androidx.core:core-ktx:1.13.1")
    "playImplementation"("com.google.android.gms:play-services-auth:21.2.0")
    testImplementation("junit:junit:4.13.2")
}
