plugins { id("com.android.application"); id("org.jetbrains.kotlin.android") }

android {
    namespace = "com.luogen.gypsophila"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.luogen.gypsophila"
        minSdk = 26
        targetSdk = 35
        versionCode = 4
        versionName = "0.1.3"
        ndk { abiFilters += "arm64-v8a" }
        vectorDrawables { useSupportLibrary = true }
    }

    signingConfigs {
        create("release") {
            val sf = System.getenv("MTX_STORE_FILE") ?: project.findProperty("MTX_STORE_FILE")?.toString() ?: ""
            if (sf.isNotEmpty()) {
                storeFile = file(sf)
                storePassword = System.getenv("MTX_STORE_PASSWORD") ?: project.findProperty("MTX_STORE_PASSWORD")?.toString()
                keyAlias = System.getenv("MTX_KEY_ALIAS") ?: project.findProperty("MTX_KEY_ALIAS")?.toString()
                keyPassword = System.getenv("MTX_KEY_PASSWORD") ?: project.findProperty("MTX_KEY_PASSWORD")?.toString()
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            isShrinkResources = false
            signingConfig = signingConfigs.getByName("release")
        }
        debug { applicationIdSuffix = ".debug" }
    }
    compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
    kotlinOptions { jvmTarget = "17" }
    buildFeatures { compose = true; buildConfig = true }
    composeOptions { kotlinCompilerExtensionVersion = "1.5.15" }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
        jniLibs { useLegacyPackaging = true }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.3")
    implementation(platform("androidx.compose:compose-bom:2024.06.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.yaml:snakeyaml:2.2")
    implementation(files("libs/geckoview-release.aar"))
    debugImplementation("androidx.compose.ui:ui-tooling")
}
