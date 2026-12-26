plugins {
    id("com.android.application")
}

android {
    namespace = "cz.dpmb.nativeapp"
    compileSdk = 36

    defaultConfig {
        applicationId = "cz.dpmb.dpmbinfo"
        minSdk = 26
        targetSdk = 36
        versionCode = 704
        versionName = "5.0.27"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName("debug")
        }
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.1")
    implementation("com.google.android.material:material:1.13.0")
    implementation("androidx.recyclerview:recyclerview:1.4.0")
    implementation("androidx.constraintlayout:constraintlayout:2.2.1")
    implementation("androidx.swiperefreshlayout:swiperefreshlayout:1.2.0")
    implementation("com.google.android.gms:play-services-maps:19.2.0")
    implementation("com.google.zxing:core:3.5.3")
}
