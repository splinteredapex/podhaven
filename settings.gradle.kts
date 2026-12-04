pluginManagement {
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") // Maven Central mirror (avoids 429s)
        google()
        mavenCentral()
        gradlePluginPortal()
    }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        maven("https://maven-central.storage-download.googleapis.com/maven2/") // Maven Central mirror (avoids 429s)
        google()
        mavenCentral()
    }
}
rootProject.name = "Podhaven"
include(":app")
