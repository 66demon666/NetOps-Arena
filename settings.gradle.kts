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

rootProject.name = "NetOps Arena"

include(":app", ":core:model", ":engine:quiz", ":engine:subnet", ":engine:topology", ":engine:career", ":engine:provider", ":engine:anatomy", ":engine:ai", ":engine:visualization")
