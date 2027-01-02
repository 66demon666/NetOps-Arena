plugins {
  alias(libs.plugins.kotlin.jvm)
  alias(libs.plugins.kotlin.serialization)
}

apply(from = rootProject.file("game/engine.gradle"))

dependencies {
  api(project(":game:core"))
  implementation(libs.kotlinx.serialization.json)
  testImplementation(libs.junit)
}
