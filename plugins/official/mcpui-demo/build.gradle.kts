plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "io.github.sadami3066.sora.plugin.mcpuidemo"
    compileSdk = 36

    defaultConfig {
        applicationId = "io.github.sadami3066.sora.plugin.mcpuidemo"
        minSdk = 29
        targetSdk = 36
        versionCode = 2
        versionName = "0.1.0"
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    compileOnly("io.github.sadami3066.sora:plugin-api:2.0.2")
    compileOnly("io.github.sadami3066.sora:design:1.1.0")
}

apply(from = rootProject.file("gradle/plugin-bundle.gradle.kts"))
