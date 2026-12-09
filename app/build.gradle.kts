import java.util.Properties

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.kotlin.serialization)
  // alias(libs.plugins.google.devtools.ksp)
  // alias(libs.plugins.secrets)
  // alias(libs.plugins.google.services)
}

// ---------------------------------------------------------------------------------------------
// Discord Rich Presence (Discord Social SDK)
//  - Application ID: variable de entorno / propiedad Gradle / local.properties DISCORD_APPLICATION_ID.
//    Es un identificador público. NUNCA pongas aquí el Client Secret ni tokens.
//  - SDK nativo: el AAR se descarga del Discord Developer Portal y se coloca en app/libs/.
//    Si no existe, la app compila igual y simplemente no publica presencia.
// ---------------------------------------------------------------------------------------------
val localProps = Properties().apply {
  val f = rootProject.file("local.properties")
  if (f.exists()) f.inputStream().use { load(it) }
}
val discordAppId: String =
  (System.getenv("DISCORD_APPLICATION_ID")
    ?: providers.gradleProperty("DISCORD_APPLICATION_ID").orNull
    ?: localProps.getProperty("DISCORD_APPLICATION_ID")
    ?: "")
    .trim()
    .takeIf { it.matches(Regex("^[0-9]{15,25}$")) } // un snowflake de Discord; descarta cualquier otra cosa
    ?: ""
val discordSdkAar = file("libs/discord_partner_sdk.aar")
val hasDiscordSdk = discordSdkAar.exists()
val discordAbis: List<String> =
  (providers.gradleProperty("discordAbis").orNull ?: "arm64-v8a").split(",").map { it.trim() }.filter { it.isNotEmpty() }

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.codexide.k9m4vx"
    minSdk = 24
    targetSdk = 36
    versionCode = (System.getenv("VERSION_CODE") ?: "1").toInt()
    versionName = System.getenv("VERSION_NAME") ?: "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

    buildConfigField("String", "DISCORD_APPLICATION_ID", "\"$discordAppId\"")
    // Esquema del redirect OAuth de Discord: discord-<APPLICATION_ID>
    manifestPlaceholders["discordRedirectScheme"] = "discord-" + discordAppId.ifEmpty { "0" }

    if (hasDiscordSdk) {
      // Solo las ABIs indicadas (por defecto arm64-v8a); cámbialo con -PdiscordAbis=arm64-v8a,x86_64
      ndk { abiFilters += discordAbis }
      externalNativeBuild {
        cmake {
          cppFlags += "-std=c++20"
          arguments += "-DANDROID_STL=c++_shared"
        }
      }
    }
  }

  if (hasDiscordSdk) {
    externalNativeBuild {
      cmake {
        path = file("src/main/cpp/CMakeLists.txt")
        version = "3.22.1"
      }
    }
  }

  // Firma configurable por variables de entorno (GitHub Actions / local).
  // - release: solo se firma si existen KEYSTORE_PATH (o my-upload-key.jks), STORE_PASSWORD y KEY_PASSWORD.
  // - debug: usa debug.keystore si existe; si no, el keystore debug por defecto de Android.
  val releaseKeystore = file(System.getenv("KEYSTORE_PATH")?.takeIf { it.isNotBlank() } ?: "${rootDir}/my-upload-key.jks")
  val canSignRelease =
    releaseKeystore.exists() &&
      !System.getenv("STORE_PASSWORD").isNullOrEmpty() &&
      !System.getenv("KEY_PASSWORD").isNullOrEmpty()

  signingConfigs {
    if (canSignRelease) {
      create("release") {
        storeFile = releaseKeystore
        storePassword = System.getenv("STORE_PASSWORD")
        keyAlias = System.getenv("KEY_ALIAS") ?: "upload"
        keyPassword = System.getenv("KEY_PASSWORD")
      }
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
      isCrunchPngs = false
      // R8 + recorte de recursos: el release es MUCHO más rápido que el debug (sobre todo Compose en gama baja).
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      // Sin keystore propio, se firma con la clave debug para que el APK se pueda instalar igualmente.
      signingConfig =
        if (canSignRelease) signingConfigs.getByName("release")
        else if (file("${rootDir}/debug.keystore").exists()) signingConfigs.getByName("debugConfig")
        else signingConfigs.getByName("debug")
    }
    debug {
      signingConfig =
        if (file("${rootDir}/debug.keystore").exists()) signingConfigs.getByName("debugConfig")
        else signingConfigs.getByName("debug")
    }
  }
  compileOptions {
    isCoreLibraryDesugaringEnabled = true
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }
  buildFeatures {
    compose = true
    buildConfig = true
    if (hasDiscordSdk) prefab = true // el AAR de Discord expone la librería nativa vía Prefab
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Secrets plugin disabled because no third-party API secrets are required.
// secrets { ... }
// googleServices { ... }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
  coreLibraryDesugaring(libs.desugar.jdk.libs)
  if (hasDiscordSdk) {
    implementation(files("libs/discord_partner_sdk.aar"))
    implementation("androidx.browser:browser:1.8.0") // dependencia que exige el SDK de Discord
  }
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.sora.editor.bom))
  implementation(libs.sora.editor)
  implementation(libs.androidx.activity.compose)
  implementation(libs.androidx.compose.material.icons.core)
  implementation(libs.androidx.compose.material.icons.extended)
  implementation(libs.androidx.compose.material3)
  implementation(libs.androidx.compose.material3.window.size)
  implementation(libs.androidx.compose.ui)
  implementation(libs.androidx.compose.ui.graphics)
  implementation(libs.androidx.compose.ui.tooling.preview)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.documentfile)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.kotlinx.serialization.json)

  // Unused template dependencies commented out for faster builds and smaller APK:
  // implementation(platform(libs.firebase.bom))
  // implementation(libs.androidx.room.ktx)
  // implementation(libs.androidx.room.runtime)
  // implementation(libs.converter.moshi)
  // implementation(libs.firebase.ai)
  // implementation(libs.firebase.appcheck.recaptcha)
  // implementation(libs.firebase.appcheck.debug)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  // implementation(libs.okhttp)
  // implementation(libs.retrofit)
  // "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)

  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
}
