plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.lindajw.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.lindajw.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 107
        versionName = "2.4.1"
    }

    signingConfigs {
        create("release") {
            storeFile = file(providers.gradleProperty("NEFUJW_RELEASE_STORE_FILE").get())
            storePassword = providers.gradleProperty("NEFUJW_RELEASE_STORE_PASSWORD").get()
            keyAlias = providers.gradleProperty("NEFUJW_RELEASE_KEY_ALIAS").get()
            keyPassword = providers.gradleProperty("NEFUJW_RELEASE_KEY_PASSWORD").get()
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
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
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")

    debugImplementation("androidx.compose.ui:ui-tooling")
}
