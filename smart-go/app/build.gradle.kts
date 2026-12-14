plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "cn.izis.izisbridge"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "cn.izis.local.smartgo.dev"
        minSdk = 25
        targetSdk = 37
        versionCode = 21
        versionName = "1.0.0-rc.4"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildFeatures { aidl = true }

    signingConfigs {
        create("production") {
            storeFile = System.getenv("IZIS_RELEASE_STORE")?.let { file(it) }
            storePassword = System.getenv("IZIS_RELEASE_STORE_PASSWORD")
            keyAlias = System.getenv("IZIS_RELEASE_ALIAS")
            keyPassword = System.getenv("IZIS_RELEASE_KEY_PASSWORD") ?: storePassword
        }
    }

    buildTypes {
        release {
            isDebuggable = false
            signingConfig = signingConfigs.getByName("production")
            optimization {
                enable = false
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("com.google.zxing:core:3.5.3")
    testImplementation("org.json:json:20240303")
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.material)
    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
}
