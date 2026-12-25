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
// اللعب عبر الشبكة المحلية داخل :engine (البروتوكول والغرفة) و:ui (المقابس والشاشات).
