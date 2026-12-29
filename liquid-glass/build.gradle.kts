plugins {
    id("com.android.library") version "9.5.3"
}

android {
    namespace = "com.moratv.liquidglass"
    compileSdk = 36

    defaultConfig {
        minSdk = 26
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}
