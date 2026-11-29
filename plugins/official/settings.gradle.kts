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

rootProject.name = "sora-official-plugins"
include(
    ":feishu", ":mail", ":mcpui-demo", ":micloud", ":themes", ":wecom",
    ":rail", ":hotel", ":ride", ":amap",
)
include(":cli-common")
