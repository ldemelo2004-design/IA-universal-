plugins {
 id("com.android.application")
 id("org.jetbrains.kotlin.android")
 id("org.jetbrains.kotlin.plugin.compose")
}
android {
 namespace = "studio.iauniversal"
 compileSdk = 35
 defaultConfig {
  applicationId = "studio.iauniversal"
  minSdk = 26
  targetSdk = 35
  versionCode = 2
  versionName = "0.2.0"
  ndk { abiFilters += "arm64-v8a" }
 }
 buildFeatures { compose = true }
 compileOptions { sourceCompatibility = JavaVersion.VERSION_17; targetCompatibility = JavaVersion.VERSION_17 }
 androidResources { noCompress += "litertlm" }
 packaging { resources.excludes += setOf("META-INF/DEPENDENCIES", "META-INF/LICENSE*", "META-INF/NOTICE*") }
}
kotlin { compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) } }
dependencies {
 implementation("com.google.mlkit:text-recognition:16.0.1")
 implementation("com.google.mlkit:image-labeling:17.0.9")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-play-services:1.10.1")
 implementation(platform("androidx.compose:compose-bom:2025.04.01"))
 implementation("androidx.activity:activity-compose:1.10.1")
 implementation("androidx.compose.material3:material3")
 implementation("androidx.compose.material:material-icons-extended")
 implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
 implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.10.1")
 implementation("com.google.ai.edge.litertlm:litertlm-android:0.18.1")
 implementation("com.squareup.okhttp3:okhttp:4.12.0")
 implementation("io.coil-kt:coil-compose:2.7.0")
}
