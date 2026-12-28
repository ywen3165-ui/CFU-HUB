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
    }
}

rootProject.name = "CampusHub"

include(":app")
include(":core:common")
include(":core:designsystem")
include(":core:network")
include(":core:data")
include(":service:contract")
include(":service:chaoxing")
include(":service:tmall")
include(":service:wanxiao")
include(":service:daomeng")
include(":service:pangguai")
include(":service:quzhi")
include(":service:shandong")
include(":feature:home")
include(":feature:today")
include(":feature:services")
include(":feature:me")
include(":feature:chaoxing")
include(":feature:quzhi")
include(":feature:tmall")
include(":feature:daomeng")
include(":feature:wanxiao")
include(":feature:shandong")
