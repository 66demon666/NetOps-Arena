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

// The game "My company": engines that know only :game:core, and the conductor that knows them all.
include(":game:core", ":game:city", ":game:plant", ":game:scheme", ":game:traffic", ":game:peering", ":game:economy", ":game:people", ":game:events", ":game:learning", ":game:conductor")
