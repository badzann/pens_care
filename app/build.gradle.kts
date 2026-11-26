import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

val localSettings = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.isFile) file.inputStream().use { load(it) }
}
val supabaseUrl = localSettings.getProperty("PENS_SUPABASE_URL", "").trim().trimEnd('/')
val supabaseKey = localSettings.getProperty("PENS_SUPABASE_PUBLISHABLE_KEY", "").trim()
require(
    (supabaseUrl.isEmpty() && supabaseKey.isEmpty()) ||
        (supabaseUrl.matches(Regex("https://[a-z0-9-]+[.]supabase[.]co")) &&
            supabaseKey.matches(Regex("sb_publishable_[A-Za-z0-9_-]+")))
) { "Isi PENS_SUPABASE_URL dan PENS_SUPABASE_PUBLISHABLE_KEY di local.properties, atau kosongkan keduanya untuk demo." }

android {
    namespace = "id.ac.pens.care"
    compileSdk = 35

    defaultConfig {
        applicationId = "id.ac.pens.care"
        minSdk = 26
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 35
        versionCode = 4
        versionName = if (supabaseUrl.isEmpty()) "1.2.0-demo" else "1.2.0-cloud"
        if (supabaseUrl.isNotEmpty()) applicationIdSuffix = ".cloud"
        manifestPlaceholders["pensCareLabel"] = if (supabaseUrl.isEmpty()) "PENS CARE" else "PENS CARE Cloud"
        buildConfigField("String", "SUPABASE_URL", "\"$supabaseUrl\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"$supabaseKey\"")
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
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    implementation(platform("androidx.compose:compose-bom:2025.01.01"))
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
}
