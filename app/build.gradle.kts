plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.ksp)
    id("com.google.gms.google-services")
}

android {
    namespace = "com.example.tippscores"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.example.tippscores"
        minSdk = 24
        targetSdk = 34
        // A GitHub Actions futásszáma adja a verziót: minden új build nagyobb, így
        // az Android "frissítésnek" veszi, és nem kell előtte törölni a régi appot.
        val runNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toIntOrNull() ?: 1
        versionCode = runNumber
        versionName = "1.0.$runNumber"
    }

    // Fix aláíró kulcs: minden build (a GitHub Actions is) ugyanazzal írja alá az APK-t,
    // ezért az új verzió simán a régi fölé települ (adatok megmaradnak).
    signingConfigs {
        create("shared") {
            storeFile = file("tippscores-debug.keystore")
            storePassword = "tippscores"
            keyAlias = "tippscores"
            keyPassword = "tippscores"
        }
    }

    buildTypes {
        getByName("debug") {
            signingConfig = signingConfigs.getByName("shared")
        }
        // Gyors, nem debug build: ugyanaz az aláírás (a régi fölé települ),
        // nem debuggable, így az ART optimalizál.
        getByName("release") {
            signingConfig = signingConfigs.getByName("shared")
            // R8 szándékosan kikapcsolva: a Gson TypeToken-es tárolók (pl. SlipStore) futásidőben összeomlottak tőle
            isMinifyEnabled = false
            isShrinkResources = false
            isDebuggable = false
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    // Egységtesztek: az Android-osztályok hívásai alapértékkel térnek vissza (nem dobnak hibát).
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    // Firebase Cloud Messaging: a családi szerver push-értesítéseinek fogadása
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")

    // WorkManager (háttérben futó gólellenőrzés push értesítéshez)
    implementation("androidx.work:work-runtime-ktx:2.10.2")

    // Belépési zár: ujjlenyomat, arc vagy a telefon PIN-kódja (BiometricPrompt)
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.6.2")

    // Alap profil telepítése (gyorsabb indulás és görgetés release buildben)
    implementation("androidx.profileinstaller:profileinstaller:1.3.1")

    // Compose & Core
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)

    // Retrofit & OkHttp Logging (AZ ÚJONNAN HOZZÁADOTT RÉSZ)
    implementation("com.squareup.retrofit2:retrofit:2.9.0")
    implementation("com.squareup.retrofit2:converter-gson:2.9.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")

    // Coil (Logók)
    implementation("io.coil-kt:coil-compose:2.6.0")

    // ML Kit: eszközön futó angol -> magyar fordítás (a sztorik, indoklások, időjárás magyarul)
    implementation("com.google.mlkit:translate:17.0.3")

    // Szelvény beolvasása képről: szövegfelismerés a telefonon
    implementation("com.google.mlkit:text-recognition:16.0.1")

    // Szelvény beolvasása élő kamerával
    implementation("androidx.camera:camera-camera2:1.3.4")
    implementation("androidx.camera:camera-lifecycle:1.3.4")
    implementation("androidx.camera:camera-view:1.3.4")

    // Room Database (KSP-vel)
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")

    // Egységtesztek
    testImplementation("junit:junit:4.13.2")
}
 
