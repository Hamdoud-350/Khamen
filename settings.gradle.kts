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
    }
}

rootProject.name = "GuessThePlayer"

include(":app")
include(":engine")
include(":data")
include(":ui")
// ملاحظة: وحدتا :ai و :network ستضافان في الخطوتين 3 و4 عند وجود كود حقيقي لهما.
