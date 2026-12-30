plugins {
    id("com.android.application")
}

android {
    namespace = "com.sandai.contact"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.sandai.contact"
        minSdk = 24
        targetSdk = 36
        versionCode = 3
        versionName = "1.2"
    }

    buildTypes {
        debug {
            buildConfigField(
                "String",
                "START_URL",
                "\"https://contact-web-8ny2.onrender.com/\"",
            )
            buildConfigField(
                "String",
                "TRUSTED_ORIGINS",
                "\"https://contact-web-8ny2.onrender.com,http://10.0.2.2:3001,http://localhost:3001,http://127.0.0.1:3001\"",
            )
        }
        release {
            isMinifyEnabled = false
            buildConfigField(
                "String",
                "START_URL",
                "\"https://contact-web-8ny2.onrender.com/\"",
            )
            buildConfigField(
                "String",
                "TRUSTED_ORIGINS",
                "\"https://contact-web-8ny2.onrender.com\"",
            )
        }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("androidx.activity:activity-ktx:1.10.1")
}
