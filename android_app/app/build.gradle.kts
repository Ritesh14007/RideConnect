import java.util.Properties

val secretsProperties = Properties().apply {
    val secretsFile = rootProject.file("secrets.properties")
    if (secretsFile.exists()) {
        secretsFile.inputStream().use(::load)
    }
}

val keystoreProperties = Properties().apply {
    val keystoreFile = rootProject.file("keystore.properties")
    if (keystoreFile.exists()) {
        keystoreFile.inputStream().use(::load)
    }
}

val googleMapsApiKey = secretsProperties.getProperty("GOOGLE_MAPS_API_KEY")
    ?: (project.findProperty("GOOGLE_MAPS_API_KEY") as String?)
    ?: "YOUR_GOOGLE_MAPS_API_KEY"

val mapboxAccessToken = secretsProperties.getProperty("MAPBOX_ACCESS_TOKEN")
    ?: (project.findProperty("MAPBOX_ACCESS_TOKEN") as String?)
    ?: System.getenv("MAPBOX_ACCESS_TOKEN")
    ?: ""

val releaseStoreFile = keystoreProperties["storeFile"] as String? ?: ""
val releaseStorePassword = keystoreProperties["storePassword"] as String? ?: ""
val releaseKeyAlias = keystoreProperties["keyAlias"] as String? ?: ""
val releaseKeyPassword = keystoreProperties["keyPassword"] as String? ?: releaseStorePassword

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("kotlin-parcelize")
    id("com.google.gms.google-services")
    id("com.google.firebase.crashlytics")
    id("kotlin-kapt")
}

android {
    namespace = "com.rideconnect.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.rideconnect.app"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        resValue("string", "google_maps_key", googleMapsApiKey)
        buildConfigField("String", "MAPBOX_ACCESS_TOKEN", "\"${mapboxAccessToken.replace("\"", "\\\"")}\"")
        vectorDrawables {
            useSupportLibrary = true
        }
    }

    signingConfigs {
        create("release") {
            storeFile = releaseStoreFile.takeIf { it.isNotBlank() }?.let { rootProject.file(it) }
            storePassword = releaseStorePassword
            keyAlias = releaseKeyAlias
            keyPassword = releaseKeyPassword
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.getByName("release")
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_1_8
        targetCompatibility = JavaVersion.VERSION_1_8
    }
    kotlinOptions {
        jvmTarget = "1.8"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.3"
    }
    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.6.2")
    implementation("androidx.activity:activity-compose:1.8.1")
    implementation(platform("androidx.compose:compose-bom:2023.10.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.7.5")

    // Mapbox Maps SDK v11
    implementation("com.mapbox.maps:android:11.5.0")

    // Google Maps compose API (optional / legacy)
    implementation("com.google.maps.android:maps-compose:4.3.0")
    implementation("com.google.android.gms:play-services-maps:18.2.0")

    // Location
    implementation("com.google.android.gms:play-services-location:21.0.1")
    implementation("com.google.android.libraries.places:places:3.3.0")

    // Firebase
    implementation(platform("com.google.firebase:firebase-bom:32.7.0"))
    implementation("com.google.firebase:firebase-database-ktx")
    implementation("com.google.firebase:firebase-auth-ktx")
    implementation("com.google.firebase:firebase-storage-ktx")
    implementation("com.google.firebase:firebase-messaging-ktx")
    implementation("com.google.firebase:firebase-analytics")
    implementation("com.google.firebase:firebase-crashlytics")

    // Lifecycle compose
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.6.2")

    // Image Loading
    implementation("io.coil-kt:coil-compose:2.5.0")

    // Room Database
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    kapt("androidx.room:room-compiler:$roomVersion")

    // Gson serialization
    implementation("com.google.code.gson:gson:2.10.1")
}
