import java.util.Properties
import org.gradle.authentication.http.BasicAuthentication

val secretProperties = Properties().apply {
    listOf("gradle.properties", "local.properties", "secrets.properties").forEach { fileName ->
        val propFile = file(fileName)
        if (propFile.exists()) {
            propFile.inputStream().use(::load)
        }
    }
}
val mapboxToken = secretProperties.getProperty("MAPBOX_DOWNLOADS_TOKEN")
    ?: System.getenv("MAPBOX_DOWNLOADS_TOKEN")
    ?: ""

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
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
        maven {
            url = uri("https://api.mapbox.com/downloads/v2/releases/maven")
            authentication {
                create<BasicAuthentication>("basic")
            }
            credentials {
                username = "mapbox"
                password = mapboxToken
            }
        }
    }
}
rootProject.name = "RideConnect"
include(":app")
