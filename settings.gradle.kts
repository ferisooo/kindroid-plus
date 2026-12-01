pluginManagement {
    repositories {
        google()
        // Google's copy of Maven Central first: Maven Central itself sometimes turns the
        // build away ("Too Many Requests", Dec 2026), and Gradle doesn't move on after that.
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven("https://maven-central.storage-download.googleapis.com/maven2/")
        mavenCentral()
    }
}

rootProject.name = "KindroidPlus"
include(":app")
