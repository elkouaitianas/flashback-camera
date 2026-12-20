plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "dev.rullino.app"
    compileSdk = 36
    defaultConfig {
        // Provisional id (P-001): to be fixed together with the final app name.
        applicationId = "dev.rullino.prototype"
        minSdk = 26
        targetSdk = 36
        versionCode = 9
        versionName = "0.6.0-p4.4a"
    }
    buildFeatures { compose = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    implementation(project(":camera"))
    implementation(project(":filmengine"))
    implementation(project(":roll"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.activity.compose)
    implementation(libs.camerax.lifecycle)
    implementation(libs.coroutines.android)
    implementation(libs.exifinterface)
}
