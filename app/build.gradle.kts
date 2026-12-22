
plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.gms.google-services")
}

val uploadKeystorePath = System.getenv("ANDROID_UPLOAD_KEYSTORE_PATH")
val uploadKeystoreFile = uploadKeystorePath
    ?.takeIf { it.isNotBlank() }
    ?.let { file(it) }

android {
    namespace = "com.goalradar.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.goalradar.app"
        minSdk = 24
        targetSdk = 36
        versionCode = 4
        versionName = "1.1.2"
    }

    signingConfigs {
        create("release") {
            if (uploadKeystoreFile != null) {
                storeFile = uploadKeystoreFile
                storePassword = requireNotNull(System.getenv("ANDROID_UPLOAD_KEYSTORE_PASSWORD")) {
                    "ANDROID_UPLOAD_KEYSTORE_PASSWORD is required when upload signing is enabled."
                }
                keyAlias = requireNotNull(System.getenv("ANDROID_UPLOAD_KEY_ALIAS")) {
                    "ANDROID_UPLOAD_KEY_ALIAS is required when upload signing is enabled."
                }
                keyPassword = requireNotNull(System.getenv("ANDROID_UPLOAD_KEY_PASSWORD")) {
                    "ANDROID_UPLOAD_KEY_PASSWORD is required when upload signing is enabled."
                }
            }
        }
    }

    buildTypes {
        getByName("release") {
            if (uploadKeystoreFile != null) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    signingConfigs {
        create("release") {
            storeFile = rootProject.file("app/upload-key.jks")
            storePassword = System.getenv("ANDROID_UPLOAD_KEYSTORE_PASSWORD")
            keyAlias = System.getenv("ANDROID_UPLOAD_KEY_ALIAS")
            keyPassword = System.getenv("ANDROID_UPLOAD_KEY_PASSWORD")
        }
    }

    buildTypes {
        getByName("release") {
            // A signed bundle is produced only when the owner supplies the existing Play upload key.
            if (file("upload-key.jks").exists()) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    buildFeatures {
        buildConfig = true
        compose = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    // Android
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")

    // Jetpack Compose
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")

    implementation("io.coil-kt:coil-compose:2.7.0")

    // Retrofit ve JSON
    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")

    // Coroutines
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")

    // Firebase
    implementation(platform("com.google.firebase:firebase-bom:33.7.0"))
    implementation("com.google.firebase:firebase-messaging")
    implementation("com.google.firebase:firebase-auth")
    implementation("com.google.firebase:firebase-firestore")
}
