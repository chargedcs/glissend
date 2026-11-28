plugins {
    id("com.android.application") version "9.5.0"
    id("org.jetbrains.kotlin.plugin.compose") version "2.4.21"
}

android {
    namespace = "dev.glissend"
    compileSdk {
        version = release(37) { minorApiLevel = 1 }
    }

    defaultConfig {
        applicationId = "dev.glissend"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1.0"

        buildConfigField("boolean", "DEMO_ALLOWED", "false")
    }

    buildTypes {
        debug {
            buildConfigField("boolean", "DEMO_ALLOWED", "true")
        }
        release {
            optimization {
                enable = true
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }
}

dependencies {
    implementation("androidx.activity:activity-compose:1.13.0")
    implementation("androidx.compose.foundation:foundation:1.13.0")
    implementation("androidx.compose.material3:material3:1.5.0")
    implementation("dev.chrisbanes.haze:haze-glass:2.1.0")
}
