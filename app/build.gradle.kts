plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "br.com.minidrums"
    compileSdk = 35
    defaultConfig {
        applicationId = "br.com.minidrums"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }
    buildTypes { release { isMinifyEnabled = false } }
    androidResources { noCompress += "wav" }
    kotlinOptions { jvmTarget = "17" }
}
