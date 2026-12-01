import com.google.gms.googleservices.GoogleServicesPlugin.MissingGoogleServicesStrategy
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest
import java.util.zip.ZipFile

plugins {
  alias(libs.plugins.android.application)
  alias(libs.plugins.kotlin.compose)
  alias(libs.plugins.google.devtools.ksp)
  alias(libs.plugins.secrets)
  alias(libs.plugins.google.services)
}

android {
  namespace = "com.example"
  compileSdk { version = release(36) { minorApiLevel = 1 } }

  defaultConfig {
    applicationId = "com.aistudio.reshoestech.krmvqz"
    minSdk = 24
    targetSdk = 36
    versionCode = 1
    versionName = "1.0"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
  }

  // Do not remove or modify these signingConfigs. They are necessary for building, installing,
  // and updating Android apps in AI Studio.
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
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("release")
    }
    debug {
      // Do not remove or modify this signingConfig assignment. It is necessary for Android apps in
      // AI Studio.
      signingConfig = signingConfigs.getByName("debugConfig")
    }
  }
  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_11
    targetCompatibility = JavaVersion.VERSION_11
    isCoreLibraryDesugaringEnabled = true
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
  coreLibraryDesugaring(libs.desugar.jdk.libs)
  implementation(platform(libs.androidx.compose.bom))
  implementation(platform(libs.firebase.bom))
  implementation(platform(libs.supabase.bom))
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
  // implementation(libs.androidx.datastore.preferences)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.viewmodel.compose)
  implementation(libs.androidx.navigation.compose)
  implementation(libs.androidx.room.ktx)
  implementation(libs.androidx.room.runtime)
  implementation(libs.androidx.work.runtime.ktx)
  implementation(libs.coil.compose)
  // implementation(libs.converter.moshi)
  implementation(libs.firebase.ai)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  implementation(libs.firebase.storage)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.firebase.appcheck.recaptcha)
  implementation(libs.firebase.appcheck.debug)
  implementation(libs.kotlinx.coroutines.android)
  implementation(libs.kotlinx.coroutines.core)
  // implementation(libs.logging.interceptor)
  // implementation(libs.moshi.kotlin)
  implementation(libs.okhttp)
  implementation(libs.supabase.postgrest)
  implementation(libs.supabase.auth)
  implementation(libs.supabase.realtime)
  implementation(libs.ktor.client.okhttp)
  // implementation(libs.play.services.location)
  // implementation(libs.retrofit)
  testImplementation(libs.androidx.compose.ui.test.junit4)
  testImplementation(libs.androidx.core)
  testImplementation(libs.androidx.junit)
  testImplementation(libs.junit)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.robolectric)
  testImplementation(libs.androidx.work.testing)
  androidTestImplementation(platform(libs.androidx.compose.bom))
  androidTestImplementation(libs.androidx.compose.ui.test.junit4)
  androidTestImplementation(libs.androidx.espresso.core)
  androidTestImplementation(libs.androidx.junit)
  androidTestImplementation(libs.androidx.runner)
  debugImplementation(libs.androidx.compose.ui.test.manifest)
  debugImplementation(libs.androidx.compose.ui.tooling)
  "ksp"(libs.androidx.room.compiler)
  // "ksp"(libs.moshi.kotlin.codegen)
}

tasks.register("syncPrebuiltDebugApk") {
  group = "distribution"
  description = "Atomically copies debug APK to apk-distribution/app-debug.apk, regenerates UTF-8 LF SHA-256 checksum, and verifies ZIP + SHA-256 integrity."
  dependsOn("assembleDebug")

  val sourceApkFile = layout.buildDirectory.file("outputs/apk/debug/app-debug.apk")
  val distDir = rootProject.layout.projectDirectory.dir("apk-distribution")

  doLast {
    val src = sourceApkFile.get().asFile
    require(src.isFile && src.length() > 0L) {
      "Debug APK not found or empty at ${src.absolutePath}"
    }

    fun verifyZipArchive(apk: File) {
      ZipFile(apk).use { zip ->
        val entries = zip.entries()
        var entryCount = 0
        var hasManifest = false
        val buffer = ByteArray(8192)
        while (entries.hasMoreElements()) {
          val entry = entries.nextElement()
          entryCount++
          if (entry.name == "AndroidManifest.xml") hasManifest = true
          zip.getInputStream(entry).use { input ->
            while (input.read(buffer) != -1) {
              // Read through each entry to verify CRC/decompression integrity
            }
          }
        }
        require(entryCount > 0 && hasManifest) {
          "APK archive validation failed (entries=$entryCount, hasManifest=$hasManifest): ${apk.absolutePath}"
        }
      }
    }

    fun sha256Hex(file: File): String {
      val digest = MessageDigest.getInstance("SHA-256")
      file.inputStream().use { input ->
        val buffer = ByteArray(8192)
        var read = input.read(buffer)
        while (read != -1) {
          digest.update(buffer, 0, read)
          read = input.read(buffer)
        }
      }
      return digest.digest().joinToString("") { "%02x".format(it) }
    }

    verifyZipArchive(src)

    val targetDir = distDir.asFile.apply { mkdirs() }
    val apkName = "app-debug.apk"
    val shaName = "app-debug.apk.sha256"
    val destApk = File(targetDir, apkName)
    val destSha = File(targetDir, shaName)
    val tmpApk = File(targetDir, ".$apkName.tmp")
    val tmpSha = File(targetDir, ".$shaName.tmp")

    try {
      src.copyTo(tmpApk, overwrite = true)
      val hash = sha256Hex(tmpApk)
      val expectedLine = "$hash  $apkName\n"
      tmpSha.writeBytes(expectedLine.toByteArray(Charsets.UTF_8))

      Files.move(
        tmpApk.toPath(),
        destApk.toPath(),
        StandardCopyOption.REPLACE_EXISTING
      )
      Files.move(
        tmpSha.toPath(),
        destSha.toPath(),
        StandardCopyOption.REPLACE_EXISTING
      )

      verifyZipArchive(destApk)
      val verifiedHash = sha256Hex(destApk)
      val recordedContent = destSha.readText(Charsets.UTF_8)
      require(recordedContent == "$verifiedHash  $apkName\n") {
        "Post-sync SHA-256 verification failed for ${destApk.absolutePath}"
      }
      logger.lifecycle("Synced ${destApk.name} (${destApk.length()} bytes) -> SHA-256: $verifiedHash")
    } finally {
      tmpApk.delete()
      tmpSha.delete()
    }
  }
}

