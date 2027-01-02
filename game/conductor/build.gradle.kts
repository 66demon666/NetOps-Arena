plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
}

apply(from = rootProject.file("game/engine.gradle"))

dependencies {
  api(project(":game:core"))
  api(project(":game:city"))
  api(project(":game:plant"))
  api(project(":game:scheme"))
  api(project(":game:traffic"))
  api(project(":game:peering"))
  api(project(":game:economy"))
  api(project(":game:people"))
  api(project(":game:events"))
  api(project(":game:learning"))
  implementation(libs.kotlinx.serialization.json)
  testImplementation(libs.junit)
}
