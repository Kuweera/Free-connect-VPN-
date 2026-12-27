pluginManagement {
    repositories { google(); mavenCentral(); gradlePluginPortal() }
}
dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories { google(); mavenCentral() }
}
rootProject.name = "FreeConnectVPN"
include(":app", ":core:common", ":core:config", ":core:database", ":feature:home", ":feature:servers", ":feature:settings")
