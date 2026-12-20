plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.roborazzi)
}

android {
    namespace = "dev.rullino.app"
    compileSdk = 36
    defaultConfig {
        // Provisional id (P-001): to be fixed together with the final app name.
        applicationId = "dev.rullino.prototype"
        minSdk = 26
        targetSdk = 36
        versionCode = 10
        versionName = "0.6.1-p4.4a"
    }
    buildFeatures { compose = true }
    testOptions { unitTests.isIncludeAndroidResources = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// Unit and screenshot tests run on the debug variant only (the Compose test manifest is debug-only).
androidComponents {
    beforeVariants(selector().withBuildType("release")) { it.hostTests.forEach { (_, t) -> t.enable = false } }
}

// Screenshot tests (Roborazzi): reference images kept in the repository.
roborazzi { outputDir.set(file("src/test/screenshots")) }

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

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.junit)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(platform(libs.compose.bom))
    testImplementation(libs.compose.ui.test.junit4)
    debugImplementation(libs.compose.ui.test.manifest)
}
