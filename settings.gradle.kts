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
        google()
        mavenCentral()
        // The PICO Spatial SDK is published here.
        maven("https://artifact.bytedance.com/repository/Volcengine") {
            content { includeGroupByRegex("com\\.pico.*") }
        }
    }
}

rootProject.name = "six-hours-of-sun"

include(":core", ":app")
