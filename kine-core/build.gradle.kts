// KINE Motion Language Core — pure Kotlin/JVM (no Android dependencies).
// Compiles and evaluates deterministic, cinema-grade motion programs at 120fps+.
plugins { alias(libs.plugins.kotlin.jvm) }

kotlin { jvmToolchain(21) }

java {
  sourceCompatibility = JavaVersion.VERSION_11
  targetCompatibility = JavaVersion.VERSION_11
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
  compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11) }
}

dependencies {
  testImplementation(libs.junit)
}
