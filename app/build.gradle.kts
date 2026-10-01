import java.util.Properties
import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy

val releaseVersionProperties = Properties().apply {
  val versionFile = rootProject.file("release-version.properties")
  if (versionFile.exists()) {
    versionFile.inputStream().use(::load)
  }
}
val rideBossVersionCode = releaseVersionProperties.getProperty("VERSION_CODE", "1").toInt()
val rideBossVersionName = releaseVersionProperties.getProperty("VERSION_NAME", "1.0")

// Local-only backend override for isolated test services. local.properties is gitignored,
// so production/release source keeps the production API by default.
val localProperties = Properties().apply {
  val localFile = rootProject.file("local.properties")
  if (localFile.exists()) {
    localFile.inputStream().use(::load)
  }
}
val rideBossApiBaseUrl =
  localProperties.getProperty("RIDE_BOSS_API_BASE_URL")
    ?.trim()
    ?.takeIf { it.isNotBlank() }
    ?: "https://ride-boss-backend.onrender.com/api/v1/"
val rideBossCustomerSyncBaseUrl =
  localProperties.getProperty("RIDE_BOSS_CUSTOMER_SYNC_BASE_URL")
    ?.trim()
    ?.takeIf { it.isNotBlank() }
    ?: rideBossApiBaseUrl
val rideBossCustomerSyncTestKey =
  localProperties.getProperty("RIDE_BOSS_CUSTOMER_SYNC_TEST_KEY")
    ?.trim()
    .orEmpty()
// Developer/test-only PC screenshot mirror. Disabled for every normal build unless
// this one-process environment variable is explicitly set before Gradle starts.
val rideBossPcScreenshotSyncEnabled =
  System.getenv("RIDE_BOSS_PC_SCREENSHOT_SYNC")?.equals("true", ignoreCase = true) == true

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.roborazzi)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.rideboss.rkpvw"
    minSdk = 24
    targetSdk = 36
    versionCode = rideBossVersionCode
    versionName = rideBossVersionName
    buildConfigField(
      "boolean",
      "ENABLE_PC_SCREENSHOT_SYNC",
      rideBossPcScreenshotSyncEnabled.toString()
    )
    buildConfigField(
      "String",
      "RIDE_BOSS_API_BASE_URL",
      "\"${rideBossApiBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""
    )
    buildConfigField(
      "String",
      "RIDE_BOSS_CUSTOMER_SYNC_BASE_URL",
      "\"${rideBossCustomerSyncBaseUrl.replace("\\", "\\\\").replace("\"", "\\\"")}\""
    )
    buildConfigField(
      "String",
      "RIDE_BOSS_CUSTOMER_SYNC_TEST_KEY",
      "\"${rideBossCustomerSyncTestKey.replace("\\", "\\\\").replace("\"", "\\\"")}\""
    )

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  signingConfigs {
    create("release") {
      val keystorePath = System.getenv("KEYSTORE_PATH") ?: "${rootDir}/my-upload-key.jks"
      storeFile = file(keystorePath)
      storePassword = System.getenv("STORE_PASSWORD")
      keyAlias = "upload"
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
      isCrunchPngs = false
      isMinifyEnabled = false
      proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
      signingConfig = signingConfigs.getByName("release")
    }
    debug { signingConfig = signingConfigs.getByName("debugConfig") }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
  }
  buildFeatures {
    compose = true
    buildConfig = true
  }
  testOptions { unitTests { isIncludeAndroidResources = true } }
  dependenciesInfo {
    includeInApk = false
    includeInBundle = true
  }
}

// Configure the Secrets Gradle Plugin to use .env and .env.example files
// to match the convention used in Web projects.
secrets {
  propertiesFileName = ".env"
  defaultPropertiesFileName = ".env.example"
  ignoreList.add("FIREBASE_APPCHECK_DEBUG_TOKEN")
}

googleServices { missingGoogleServicesStrategy = MissingGoogleServicesStrategy.WARN }

// Some unused dependencies are commented out below instead of being removed.
// This makes it easy to add them back in the future if needed.
dependencies {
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
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.coil.compose)
  implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  // Uncomment to use Firestore:
  // implementation(libs.firebase.firestore)

  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.zxing.core)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  implementation(libs.logging.interceptor)
  implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  // implementation(libs.play.services.location)
  implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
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
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  "ksp"(libs.moshi.kotlin.codegen)
}
