plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.example.heatercontrol"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.example.heatercontrol"
        minSdk = 23
        targetSdk = 35
        versionCode = 1
        versionName = "0.1"
    }
}
