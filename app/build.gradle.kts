import java.util.Properties
import java.io.FileInputStream

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "hello.notify"
    compileSdk {
        version = release(35)
    }
    
    // 1. THIS BLOCK MUST COME FIRST
    signingConfigs {
        create("release") {
            // อ่านจาก keystore.properties (ไม่พึ่ง console เพราะ build ในพื้นหลังไม่มี console)
            // relative path from keystore.properties → resolve against project root, not module dir
            val ksProps = Properties()
            val ksFile = rootProject.file("keystore.properties")
            if (ksFile.exists()) ksProps.load(FileInputStream(ksFile))
            val storeRel = ksProps.getProperty("storeFile", "app/release.jks")
            storeFile = rootProject.file(storeRel)
            storePassword = ksProps.getProperty("storePassword", "kuy1111")
            keyAlias = ksProps.getProperty("keyAlias", "kuymaeyed")
            keyPassword = ksProps.getProperty("keyPassword", "kuy1111")
        }
    }

    // 2. THIS BLOCK MUST COME SECOND
    buildTypes {
        getByName("release") {
            // Now Gradle can find it because it was created above!
            signingConfig = signingConfigs.getByName("release")
            
            isMinifyEnabled = false
            setProguardFiles(listOf(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.txt"))
            
            // NOTE: Make sure 'isZipAlignEnabled = true' is completely deleted from here 
            // to clear the line 35 warning.
        }
    }

    defaultConfig {
        applicationId = "hello.notify"
        minSdk = 26
        targetSdk = 35
        versionCode = 29072026
        versionName = "3.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

//    buildTypes {
//        release {
//            isMinifyEnabled = false
//            isShrinkResources = false
//        }
//    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {

    implementation("io.coil-kt:coil-compose:2.6.0")
    implementation("com.airbnb.android:lottie-compose:6.4.0")

    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("androidx.security:security-crypto:1.1.0-alpha06")
    implementation("androidx.core:core-ktx:1.13.1")

    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(libs.androidx.compose.foundation.layout)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.windowSize)
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.compose.material:material-icons-extended:1.6.8")
    implementation("androidx.localbroadcastmanager:localbroadcastmanager:1.1.0")

    // OSM map + KML
    implementation("org.osmdroid:osmdroid-android:6.1.18")

    // Networking - for GitHub API calls
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")

// Image loading - for app icons/avatars
    implementation("io.coil-kt:coil-compose:2.6.0")

// ViewModel - for managing app state
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.3")

// Coroutines - for background API calls
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui.text.google.fonts)
    implementation(libs.androidx.compose.material3.adaptive.navigation.suite)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    testImplementation(libs.junit)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}
