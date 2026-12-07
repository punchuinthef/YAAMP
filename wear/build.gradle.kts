plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}
android {
    namespace = "com.punchuinthef.yaamp.wear"
    compileSdk { version = release(37) }
    defaultConfig {
        applicationId = "com.punchuinthef.yaamp.wear"
        minSdk = 30
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0-alpha.1"
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures { compose = true }
}
dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.ui)
    implementation("androidx.media3:media3-exoplayer:1.8.0")
    implementation("androidx.media3:media3-session:1.8.0")
    implementation("androidx.wear.compose:compose-material:1.4.1")
}
