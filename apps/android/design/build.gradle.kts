plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.compose)
    `maven-publish`
}

val designVersion: String = providers.gradleProperty("designVersion")
    .orElse(providers.gradleProperty("pluginApiVersion"))
    .getOrElse("1.1.0")

android {
    namespace = "io.github.sadami3066.sora.design"
    compileSdk = 36

    defaultConfig {
        minSdk = 29
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
    }

    publishing {
        singleVariant("release") {
            withSourcesJar()
        }
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
    }
}

dependencies {
    api(platform(libs.compose.bom))
    api(libs.compose.ui)
    api(libs.compose.foundation)
    api(libs.compose.animation)
    api(libs.compose.material3)
    implementation(libs.compose.preview)
    debugImplementation(libs.compose.tooling)
    testImplementation(libs.junit)
}

val publishGroup = providers.gradleProperty("soraPublishGroup")
    .getOrElse("io.github.sadami3066.sora")
group = publishGroup
version = designVersion

afterEvaluate {
    publishing {
        repositories {
            maven {
                name = "pages"
                url = uri(rootProject.layout.projectDirectory.dir("build/maven-repo"))
            }
        }
        publications {
            create<MavenPublication>("design") {
                from(components["release"])
                groupId = publishGroup
                artifactId = "design"
                version = designVersion
                pom {
                    name.set("Sora Design")
                    description.set("Sora design system components shared with plugin UIs")
                    url.set("https://github.com/Sadami3066/Sora")
                }
            }
        }
    }
}
