plugins {
  alias(libs.plugins.android.library)
}

android {
  namespace = "com.warfarellen.netops.arena.engine.ai"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    minSdk = 24
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }

  testOptions { unitTests { isIncludeAndroidResources = true } }
}

dependencies {
  implementation(project(":core:model"))
  implementation(project(":engine:topology"))
  implementation(project(":engine:subnet"))
  implementation(project(":engine:anatomy"))
  implementation(project(":engine:career"))
  implementation(project(":engine:provider"))
  implementation(platform(libs.androidx.compose.bom))
  implementation(libs.androidx.compose.runtime)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.okhttp)
  testImplementation(libs.junit)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
  // Real org.json for JVM unit tests (the Android stub throws "not mocked").
  testImplementation("org.json:json:20240303")
}
