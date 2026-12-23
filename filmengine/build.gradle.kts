plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
}

android {
    namespace = "dev.rullino.filmengine"
    compileSdk = 36
    defaultConfig { minSdk = 26 }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }

dependencies {
    testImplementation(libs.junit)
}

// Offline contact sheets (F-011 step 2): forward -Plookdev.* to the test JVM; always rerun when asked.
tasks.withType<Test>().configureEach {
    val lookdev = listOf("lookdev.out").mapNotNull { k -> project.findProperty(k)?.let { k to it } }
    lookdev.forEach { (k, v) -> systemProperty(k, v) }
    if (lookdev.isNotEmpty()) outputs.upToDateWhen { false }
}
