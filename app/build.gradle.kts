plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
}

android {
  namespace = "com.echoflow"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.echoflow"
    minSdk = 24
    targetSdk = 36
    // versionCode is the OS upgrade/downgrade authority (not versionName).
    // Release CI sets VERSION_CODE=1000+GITHUB_RUN_NUMBER (monotonic). Local
    // builds default to 1. Plain installs of an older code over a newer one are
    // rejected by PackageManager; see docs/sideload-updates.md and
    // scripts/install-apk.sh for the supported downgrade path.
    versionCode = System.getenv("VERSION_CODE")?.toIntOrNull() ?: 1
    versionName = System.getenv("VERSION_NAME") ?: "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    // Local AI runtimes ship large native libs per ABI. Release APKs target modern
    // Android phones, so package arm64 only; emulator/x86 builds should use a debug
    // override if needed.
    ndk {
      abiFilters += listOf("arm64-v8a")
    }

    ksp {
      arg("room.schemaLocation", "$projectDir/schemas")
      arg("room.incremental", "true")
    }
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
      keyPassword = System.getenv("KEY_PASSWORD")
    }
    create("debugConfig") {
      storeFile = file("${rootDir}/debug.keystore")
      storePassword = "android"
      keyAlias = "androiddebugkey"
      keyPassword = "android"
    }
  }

  buildTypes {
    release {
      signingConfig = signingConfigs.getByName("release")
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
    }
    debug {
      ndk {
        abiFilters.clear()
        abiFilters += listOf("arm64-v8a", "x86_64")
      }
      // debug builds try the later phases on device; release ships only what has passed eval
      buildConfigField("int", "ECHO_UI_PHASE", "3")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    aidl = true
    compose = true
    buildConfig = true
  }
  defaultConfig {
    // Echo UI phase (05 §15): 1 → tier 2, 2 → tier 3, 3 → tier 4. Each phase ships once its tier
    // passes the eval bars (07 §10.3): tiers 1–4 have (weave-eval/runs/2026-11-28-*, spec 1.8).
    buildConfigField("int", "ECHO_UI_PHASE", "3")
  }
  packaging {
    jniLibs {
      // The markdown parser, math engine, and code highlighter each ship these.
      pickFirsts += listOf("**/libc++_shared.so", "**/libfbjni.so")
    }
  }
  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      // Echo UI release-run switches (docs/echo-ui/07 preamble): -Dweave.fuzzSets=200, -Dweave.themeMatrix=true
      all { test ->
        listOf("weave.fuzzSets", "weave.themeMatrix").forEach { k -> System.getProperty(k)?.let { test.systemProperty(k, it) } }
      }
    }
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
}

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  implementation(project(":weave-core"))
  implementation(project(":kine-core"))
  implementation(project(":weave-js"))
  implementation(libs.osmdroid.android)
  implementation(libs.filament.android)
  implementation(libs.filament.gltfio.android)
  implementation(libs.filament.utils.android)
  implementation(libs.zxing.core)
  implementation(libs.lottie.compose)
  implementation(libs.glance.appwidget)
  implementation(libs.glance.material3)
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  // implementation(libs.accompanist.permissions)
  implementation(libs.androidx.activity.compose)
  // implementation(libs.androidx.camera.camera2)
  // implementation(libs.androidx.camera.core)
  // implementation(libs.androidx.camera.lifecycle)
  // implementation(libs.androidx.camera.view)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.graphics.shapes)
  implementation(libs.enriched.markdown.compose)
  implementation(libs.enriched.markdown.math)
  implementation(libs.enriched.markdown.code.highlight)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.androidx.security.crypto)
  implementation(libs.coil.compose)
  implementation(libs.androidx.media3.exoplayer)
  implementation(libs.androidx.media3.ui.compose)
  implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.litertlm.android)
  implementation(libs.llamacpp.kotlin)
  implementation(libs.mediapipe.tasks.genai)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // Unbundled on-device OCR — model is downloaded via Play Services on first use.
  implementation(libs.mlkit.text.recognition)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.androidx.work.testing)
  testImplementation(libs.glance.appwidget.testing)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.roborazzi)
  testImplementation(libs.roborazzi.compose)
  testImplementation(libs.roborazzi.junit.rule)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  androidTestImplementation(libs.androidx.room.testing)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
