import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kotlin.compose)
}

// RDM (Rail Data Marketplace) credentials live in git-ignored local.properties.
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun quoted(value: String): String = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
fun prop(key: String): String = localProps.getProperty(key, "").trim()

// With dotboard.proxy.url set, the app talks only to the Dotboard proxy (proxy/), sending the
// proxy's app token; the RDM keys stay on the server and are not built into the APK at all.
// Without it, the app calls RDM directly with your own keys (personal builds).
val proxyUrl = prop("dotboard.proxy.url").trimEnd('/')
val useProxy = proxyUrl.isNotEmpty()
val departuresUrl = if (useProxy) "$proxyUrl/departures" else prop("rdm.departures.url")
val departuresKey = if (useProxy) prop("dotboard.proxy.token") else prop("rdm.departures.key")
val serviceUrl = if (useProxy) "$proxyUrl/service" else prop("rdm.service.url")
val serviceKey = if (useProxy) prop("dotboard.proxy.token") else prop("rdm.service.key")

android {
    namespace = "uk.dotboard"
    compileSdk {
        // AndroidX Compose 1.13 needs API 37.1+ (minor SDK releases).
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "uk.dotboard"
        minSdk = 29
        targetSdk = 37
        versionCode = 3
        versionName = "0.3"

        buildConfigField("String", "RDM_DEPARTURES_URL", quoted(departuresUrl))
        buildConfigField("String", "RDM_DEPARTURES_KEY", quoted(departuresKey))
        buildConfigField("String", "RDM_SERVICE_URL", quoted(serviceUrl))
        buildConfigField("String", "RDM_SERVICE_KEY", quoted(serviceKey))
        buildConfigField("boolean", "USES_PROXY", useProxy.toString())
    }

    // Release signing: keystore and password come from git-ignored local.properties.
    val releaseStore = prop("dotboard.release.store")
    signingConfigs {
        if (releaseStore.isNotEmpty()) {
            create("release") {
                storeFile = file(releaseStore)
                storePassword = prop("dotboard.release.password")
                keyAlias = prop("dotboard.release.alias").ifEmpty { "dotboard" }
                keyPassword = prop("dotboard.release.password")
            }
        }
    }

    buildTypes {
        debug {
            // Same app ID and (when configured) the release key as release builds, so a test build
            // installs over the released app, keeping its data, and there's only ever one Dotboard.
            signingConfig = signingConfigs.findByName("release") ?: signingConfig
            // Optional "lat,lon" to pretend the phone is somewhere else (screenshots, demos).
            buildConfigField("String", "DEMO_LOCATION", quoted(prop("dotboard.demo.location")))
        }
        release {
            buildConfigField("String", "DEMO_LOCATION", "\"\"")
            isMinifyEnabled = false
            signingConfig = signingConfigs.findByName("release")
        }
    }

    lint {
        // lintVital crashes on this AGP/JDK combo ("lintTool.versionKey"); run lint separately.
        checkReleaseBuilds = false
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.car.app)
    implementation(libs.androidx.car.app.projected)
    implementation(libs.play.services.location)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.ktor.client.mock)
}
