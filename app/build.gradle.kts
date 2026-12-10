import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
}

val emulatorServerUrl = "http://10.0.2.2:8080"
val localProperties = Properties()
val localPropertiesFile = rootProject.file("local.properties")
if (localPropertiesFile.exists()) {
    localPropertiesFile.inputStream().use { inputStream -> localProperties.load(inputStream) }
}
val debugServerUrl = localProperties.getProperty("fridgeboard.serverUrl") ?: emulatorServerUrl

val cloudServerUrl = "https://fridgeboard-server-302480944836.europe-west1.run.app"
val releaseServerUrl = providers.environmentVariable("FRIDGEBOARD_RELEASE_SERVER_URL").orNull ?: cloudServerUrl
if (!releaseServerUrl.startsWith("https://")) {
    error("FRIDGEBOARD_RELEASE_SERVER_URL must start with https://")
}

// The signing key and its password stay outside the repository (D73).
val keystorePath = providers.environmentVariable("FRIDGEBOARD_KEYSTORE_FILE").orNull
val keystorePassword = providers.environmentVariable("FRIDGEBOARD_KEYSTORE_PASSWORD").orNull
val canSignRelease = keystorePath != null && keystorePassword != null

android {
    namespace = "com.fridgeboard"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.fridgeboard"
        minSdk = 26
        targetSdk = 37
        versionCode = 2
        versionName = "0.8.5"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (keystorePath != null && keystorePassword != null) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = "fridgeboard"
                keyPassword = keystorePassword
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            buildConfigField("String", "SERVER_URL", "\"$debugServerUrl\"")
        }
        release {
            buildConfigField("String", "SERVER_URL", "\"$releaseServerUrl\"")
            optimization {
                enable = true
            }
            if (canSignRelease) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    // Lists the languages of the app for Android 13 and newer, so the system settings can switch it (D89).
    androidResources {
        generateLocaleConfig = true
    }

    testOptions {
        unitTests.all { test -> test.useJUnitPlatform() }
        unitTests.isReturnDefaultValues = true
    }
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(project(":shared"))
    implementation(project(":sync"))

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.ktor.client.content.negotiation)
    implementation(libs.ktor.serialization.kotlinx.json)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.datastore.tink)
    implementation(libs.tink.android)
    implementation(libs.androidx.room3.runtime)
    implementation(libs.reorderable)
    ksp(libs.androidx.room3.compiler)

    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.androidx.lifecycle.runtime.testing)
    testImplementation(libs.ktor.server.test.host)
    testImplementation(libs.ktor.server.websockets)
    testImplementation(libs.kotlin.test.junit5)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(platform(libs.junit.bom))
    testRuntimeOnly(libs.junit.platform.launcher)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
