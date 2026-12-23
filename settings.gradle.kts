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

rootProject.name = "DoodleFlow"

include(":app")
include(":core:common")
include(":core:model")
include(":core:domain")
include(":core:database")
include(":core:data")
include(":core:designsystem")
include(":feature:home")
include(":feature:library")
include(":feature:editor")
include(":feature:creations")
include(":feature:overlay")
include(":feature:settings")
include(":engine:image")
include(":engine:drawing")
include(":engine:billing")
