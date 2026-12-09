plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}
// These are public client settings (never put a service-role key in the Android app).
// CI/local overrides are optional; the defaults point only to the separate BREM project.
val bremSupabaseUrl = providers.gradleProperty("BREM_SUPABASE_URL").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("BREM_SUPABASE_URL").orNull?.takeIf { it.isNotBlank() }
    ?: "https://lyzchebmehgcbfbmjmhb.supabase.co"
val bremSupabaseKey = providers.gradleProperty("BREM_SUPABASE_PUBLISHABLE_KEY").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("BREM_SUPABASE_PUBLISHABLE_KEY").orNull?.takeIf { it.isNotBlank() }
    ?: "sb_publishable_SRXmaLg2VJEVrh2miCLh_A_PnNqhWqi"
// Release signing is opt-in and reads secrets only from local Gradle properties or environment variables.
val releaseStoreFile = providers.gradleProperty("BREM_RELEASE_STORE_FILE").orNull
    ?: providers.environmentVariable("BREM_RELEASE_STORE_FILE").orNull
val releaseStorePassword = providers.gradleProperty("BREM_RELEASE_STORE_PASSWORD").orNull
    ?: providers.environmentVariable("BREM_RELEASE_STORE_PASSWORD").orNull
val releaseKeyAlias = providers.gradleProperty("BREM_RELEASE_KEY_ALIAS").orNull
    ?: providers.environmentVariable("BREM_RELEASE_KEY_ALIAS").orNull
val releaseKeyPassword = providers.gradleProperty("BREM_RELEASE_KEY_PASSWORD").orNull
    ?: providers.environmentVariable("BREM_RELEASE_KEY_PASSWORD").orNull
val hasReleaseSigning = listOf(
    releaseStoreFile, releaseStorePassword, releaseKeyAlias, releaseKeyPassword
).all { !it.isNullOrBlank() }

fun buildConfigString(value: String) = "\"" + value.replace("\\", "\\\\").replace("\"", "\\\"") + "\""

android {
    namespace = "com.brem.lite"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.brem.lite"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0.0"
        buildConfigField("String", "BREM_SUPABASE_URL", buildConfigString(bremSupabaseUrl))
        buildConfigField("String", "BREM_SUPABASE_PUBLISHABLE_KEY", buildConfigString(bremSupabaseKey))
    }
    signingConfigs {
        create("release") {
            if (hasReleaseSigning) {
                storeFile = file(requireNotNull(releaseStoreFile))
                storePassword = requireNotNull(releaseStorePassword)
                keyAlias = requireNotNull(releaseKeyAlias)
                keyPassword = requireNotNull(releaseKeyPassword)
            }
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    buildTypes {
        getByName("release") {
            // Without credentials the release variant remains unsigned; never fall back to debug signing.
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("release")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
ksp {
    arg("room.schemaLocation", "$projectDir/schemas")
}
dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2025.02.00")
    implementation(composeBom)
    androidTestImplementation(composeBom)
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.work:work-runtime-ktx:2.10.0")
    implementation("androidx.activity:activity-compose:1.10.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    debugImplementation("androidx.compose.ui:ui-tooling")
    implementation("androidx.room:room-runtime:2.6.1")
    implementation("androidx.room:room-ktx:2.6.1")
    ksp("androidx.room:room-compiler:2.6.1")
    implementation("androidx.datastore:datastore-preferences:1.1.3")
    implementation("com.squareup.okhttp3:okhttp:4.12.1")
    testImplementation("junit:junit:4.13.2")
}
