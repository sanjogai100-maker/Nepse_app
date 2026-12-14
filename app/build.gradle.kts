plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Release signing from .env (gitignored):
// ANEPSE_RELEASE_STORE_FILE / _STORE_PASSWORD / _KEY_ALIAS / _KEY_PASSWORD.
// Without a complete .env the release build falls back to debug signing
// instead of staying unsigned.
val releaseSigning = mutableMapOf<String, String>()
val envFile = rootProject.file(".env")
if (envFile.exists()) {
    envFile.readLines().forEach { line ->
        val parts = line.split("=", limit = 2)
        if (parts.size == 2) releaseSigning[parts[0].trim()] = parts[1].trim()
    }
}
val releaseConfigured = listOf(
    "ANEPSE_RELEASE_STORE_FILE",
    "ANEPSE_RELEASE_STORE_PASSWORD",
    "ANEPSE_RELEASE_KEY_ALIAS",
    "ANEPSE_RELEASE_KEY_PASSWORD",
).all { !releaseSigning[it].isNullOrBlank() }
val releaseStoreFile = rootProject.file(releaseSigning["ANEPSE_RELEASE_STORE_FILE"] ?: "anepse-release.jks")
android {
    namespace = "com.anepse.app"
    compileSdk = 36
    defaultConfig {
        applicationId = "com.anepse.app"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "1.0"
    }
    buildFeatures { compose = true }
    signingConfigs {
        if (releaseConfigured) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseSigning["ANEPSE_RELEASE_STORE_PASSWORD"]
                keyAlias = releaseSigning["ANEPSE_RELEASE_KEY_ALIAS"]
                keyPassword = releaseSigning["ANEPSE_RELEASE_KEY_PASSWORD"]
            }
        }
    }
    buildTypes {
        release {
            // Minified release build; keep-rules live in proguard-rules.pro
            // (org.json data models, Coil, enums, log stripping).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
            signingConfig = if (releaseConfigured) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("io.coil-kt:coil-compose:2.7.0")
    debugImplementation("androidx.compose.ui:ui-tooling")
}
