plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.warfarellen.netops.arena.engine.topology"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
}

dependencies {
  implementation(project(":core:model"))
  testImplementation(libs.junit)
  testImplementation("org.json:json:20240303")
}
