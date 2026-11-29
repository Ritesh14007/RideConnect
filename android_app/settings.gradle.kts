import java.util.Properties
import org.gradle.authentication.http.BasicAuthentication

val gradleProperties = Properties().apply {
    val propFile = file("gradle.properties")
    if (propFile.exists()) {
        propFile.inputStream().use(::load)
    }
}
val mapboxToken = gradleProperties.getProperty("MAPBOX_DOWNLOADS_TOKEN")
    ?: "sk.eyJ1IjoiYmxhemVmdXJ5IiwiYSI6ImNtb3F4anB1ajBtMWkyenF0YXRseG9wN2YifQ.mMDzhdOwTD8JZJocpVZ4Bg"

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
