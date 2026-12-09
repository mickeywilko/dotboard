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
fun rdm(key: String): String =
    "\"" + localProps.getProperty("rdm.$key", "").replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "uk.livetrains.auto"
    compileSdk {
        // AndroidX Compose 1.13 needs API 37.1+ (minor SDK releases).
        version = release(37) { minorApiLevel = 2 }
    }

    defaultConfig {
        applicationId = "uk.livetrains.auto"
        minSdk = 29
        targetSdk = 37
        versionCode = 1
        versionName = "0.1"

        buildConfigField("String", "RDM_DEPARTURES_URL", rdm("departures.url"))
        buildConfigField("String", "RDM_DEPARTURES_KEY", rdm("departures.key"))
        buildConfigField("String", "RDM_SERVICE_URL", rdm("service.url"))
        buildConfigField("String", "RDM_SERVICE_KEY", rdm("service.key"))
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
