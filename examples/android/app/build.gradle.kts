plugins {
    id("com.android.application")
}

android {
    namespace = "org.wavex.example"
    compileSdk = 36

    defaultConfig {
        applicationId = "org.wavex.example"
        minSdk = 24
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug") // an example: sign real apps with your own key
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

dependencies {
    implementation("io.github.wavexvpn:wavex-android:1.0.0") // the WAVEX SDK, from Maven Central
}
