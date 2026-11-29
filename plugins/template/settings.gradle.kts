pluginManagement {
    repositories {
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenLocal {
            content {
                includeGroup("io.github.sadami3066.sora")
            }
        }
        maven {
            url = uri("https://sadami3066.github.io/Sora-Maven")
            content {
                includeGroup("io.github.sadami3066.sora")
            }
        }
        google()
        mavenCentral()
    }
}

rootProject.name = "plugin-template"
