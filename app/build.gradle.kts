plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

// Firebase settings live in app/google-services.json, downloaded from the Firebase console.
// Without that file the app still builds and works, and the account (sign-in) feature is hidden.
val googleServicesFile = file("google-services.json")
val firebaseEnabled = googleServicesFile.exists()
if (firebaseEnabled) apply(plugin = "com.google.gms.google-services")

/** The "web" OAuth client id from google-services.json, needed for Sign in with Google. */
@Suppress("UNCHECKED_CAST")
fun googleWebClientId(): String {
    if (!firebaseEnabled) return ""
    val root = groovy.json.JsonSlurper().parse(googleServicesFile) as Map<String, Any?>
    val clients = root["client"] as? List<Map<String, Any?>> ?: return ""
    return clients
        .flatMap { (it["oauth_client"] as? List<Map<String, Any?>>).orEmpty() }
        .firstOrNull { (it["client_type"] as? Number)?.toInt() == 3 }
        ?.get("client_id") as? String ?: ""
}

android {
    namespace = "com.jebkhata.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.jebkhata.app"
        minSdk = 26
        targetSdk = 35
        versionCode = 6
        versionName = "1.1.0-beta.5"
        manifestPlaceholders["appLabel"] = "JebKhata"
        buildConfigField("boolean", "FIREBASE_ENABLED", firebaseEnabled.toString())
        buildConfigField("String", "GOOGLE_WEB_CLIENT_ID", "\"${googleWebClientId()}\"")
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
    testOptions {
        // Lets the tests run the app's real screens and database on a simulated phone (Robolectric).
        unitTests.isIncludeAndroidResources = true
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.icons.extended)
    implementation(libs.kotlinx.coroutines.android)
    // Checks for new shared udhaar while the app is closed.
    implementation(libs.androidx.work)

    // Accounts and the online copy of the data.
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.auth)
    implementation(libs.firebase.firestore)
    implementation(libs.kotlinx.coroutines.play.services)
    // Sign in with Google through Android's Credential Manager.
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services)
    implementation(libs.googleid)

    testImplementation(libs.junit)
    // Real org.json for unit tests (Android's copy only works on a phone).
    testImplementation(libs.org.json)
    // Screen and account tests on a simulated phone.
    testImplementation(libs.robolectric)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// The simulated Android that screen tests run on. Gradle downloads it like any other library
// (with retries and caching), and the tests use that copy instead of downloading it themselves.
val robolectricSdk: Configuration by configurations.creating { isTransitive = false }
dependencies {
    // Robolectric 4.14.1 + sdk 35. Change together with the robolectric version.
    robolectricSdk("org.robolectric:android-all-instrumented:15-robolectric-12650502-i7")
}
val robolectricJars = layout.buildDirectory.dir("robolectric-jars")
val copyRobolectricJars by tasks.registering(Copy::class) {
    from(robolectricSdk)
    into(robolectricJars)
    // The build machine may already have it (kept from an earlier run): then nothing is downloaded.
    val jar = robolectricJars.map { it.file("android-all-instrumented-15-robolectric-12650502-i7.jar").asFile }
    onlyIf { !jar.get().exists() }
}
tasks.withType<Test>().configureEach {
    dependsOn(copyRobolectricJars)
    systemProperty("robolectric.offline", "true")
    systemProperty("robolectric.dependency.dir", robolectricJars.get().asFile.absolutePath)
    // Full reasons in the build log when a test fails.
    testLogging {
        exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
        events("failed")
        showStandardStreams = true
    }
}
