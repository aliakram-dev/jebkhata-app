plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "com.jebkhata.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jebkhata.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        manifestPlaceholders["appLabel"] = "JebKhata"
    }

    signingConfigs {
        // One fixed key kept in the repo, so every APK built on GitHub has the
        // same signature and a new version installs over the old one.
        // Fine for a personal app. Use a private key before a Play Store release.
        create("shared") {
            storeFile = file("jebkhata-dev.keystore")
            storePassword = "jebkhata"
            keyAlias = "jebkhata"
            keyPassword = "jebkhata"
        }
    }

    buildTypes {
        debug {
            signingConfig = signingConfigs.getByName("shared")
            applicationIdSuffix = ".debug"
            // A test build installs next to the real app, so give it a different name.
            manifestPlaceholders["appLabel"] = "JebKhata test"
        }
        release {
            signingConfig = signingConfigs.getByName("shared")
            isMinifyEnabled = true
            isShrinkResources = true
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
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.extended)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.junit)
    // Real org.json for unit tests (Android's copy only works on a phone).
    testImplementation(libs.org.json)
}
