plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val releaseKeyAlias = providers.environmentVariable("MORATV_KEY_ALIAS").orNull
val releaseKeystorePassword = providers.environmentVariable("MORATV_KEYSTORE_PASSWORD").orNull
val releaseKeyPassword = providers.environmentVariable("MORATV_KEY_PASSWORD").orNull

android {
    namespace = "com.moratv.home"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.moratv.home"
        minSdk = 26
        targetSdk = 35
        versionCode = 14
        versionName = "1.1.0-beta"
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("launcher/kit.keystore")
            storePassword = releaseKeystorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = signingConfigs.getByName("release")
        }
    }

    buildFeatures { compose = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(project(":glass"))
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.runtime:runtime")
}