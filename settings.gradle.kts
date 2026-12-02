pluginManagement {
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
    // 版本目录仍在 src/gradle 下，根工程直接引用，避免复制一份
    versionCatalogs {
        create("libs") {
            from(files("src/gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "Notes"

// 代码与 app 模块仍在 src/ 下，这里只做工程入口映射
include(":app")
project(":app").projectDir = file("src/app")
