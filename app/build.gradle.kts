plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.crazyalpaca.solver"
    compileSdk = 35
    defaultConfig {
        applicationId = "com.crazyalpaca.solver"
        minSdk = 24
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}
dependencies {
    testImplementation("junit:junit:4.13.2")
}
