plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// İmza anahtarı depoda tutulmaz; ortam değişkeniyle verilir (bkz. README).
val keystorePath: String? = System.getenv("KEYSTORE_FILE")

android {
    namespace = "com.gokhanrgn.yedekleme"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.gokhanrgn.yedekleme"
        minSdk = 29
        targetSdk = 36
        val build = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 1
        versionCode = build
        versionName = "1.0.$build"
    }
    signingConfigs {
        if (!keystorePath.isNullOrBlank()) create("sabit") {
            storeFile = file(keystorePath)
            storePassword = System.getenv("KEYSTORE_PASSWORD")
            keyAlias = "yedekleme"
            keyPassword = System.getenv("KEYSTORE_PASSWORD")
        }
    }
    buildTypes {
        debug { signingConfigs.findByName("sabit")?.let { signingConfig = it } }
    }
    // "hafif" SMS izni istemez: Play Protect telefondan kurulumu engellemez.
    flavorDimensions += "surum"
    productFlavors {
        create("tam") {
            dimension = "surum"
            buildConfigField("boolean", "SMS", "true")
        }
        create("hafif") {
            dimension = "surum"
            buildConfigField("boolean", "SMS", "false")
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.06.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.work:work-runtime-ktx:2.10.1")
    implementation("com.google.android.gms:play-services-auth:21.3.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.2")
}
