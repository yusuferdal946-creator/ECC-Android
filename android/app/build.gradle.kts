plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Catalog is generated from the real ECC sources (agents/, commands/, skills/) before every build.
val buildCatalog by tasks.registering(Exec::class) {
    workingDir = rootProject.projectDir
    commandLine("node", "tools/build-catalog.js")
}
tasks.matching { it.name.startsWith("merge") && it.name.endsWith("Assets") }.configureEach { dependsOn(buildCatalog) }

android {
    namespace = "dev.ecc.android"
    compileSdk = 36
    defaultConfig {
        applicationId = "dev.ecc.android"
        minSdk = 26
        targetSdk = 36
        versionCode = 1
        versionName = "2.2.3-android.1"
        ndk { abiFilters += listOf("arm64-v8a") }
    }
    buildTypes {
        release { isMinifyEnabled = false }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    androidResources { noCompress += listOf("md", "json") }
}
