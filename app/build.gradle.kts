import java.net.URI
import java.security.MessageDigest
import java.util.Properties
import java.util.zip.ZipInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Each commit is a new version: versionCode is the number of commits, so every
// build installs as an update over the previous one.
val commitCount: Int = runCatching {
    providers.exec { commandLine("git", "rev-list", "--count", "HEAD") }
        .standardOutput.asText.get().trim().toInt()
}.getOrDefault(1)

// The release key lives in keystore/ (git-ignored). Without it, release builds fall back to unsigned.
val signing = Properties().apply {
    val f = rootProject.file("keystore/keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}

android {
    namespace = "com.ottohsk.tones"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ottohsk.tones"
        minSdk = 26
        targetSdk = 35
        versionCode = commitCount
        versionName = "1.0.$commitCount"
    }

    signingConfigs {
        if (signing.containsKey("storeFile")) {
            create("release") {
                storeFile = rootProject.file("keystore/" + File(signing.getProperty("storeFile")).name)
                storePassword = signing.getProperty("storePassword")
                keyAlias = signing.getProperty("keyAlias")
                keyPassword = signing.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        // Debug uses the same key, so a debug build can update a release install and back.
        debug {
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
        release {
            // Phones only: leaves out the emulator and old-CPU copies of the speech engine's native code.
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfigs.findByName("release")?.let { signingConfig = it }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

/**
 * The offline Chinese speech model for the sound drill (Vosk, Apache 2.0). It is too big for git,
 * so the build downloads it once into models/ (git-ignored), checks it, and adds it to the app's
 * assets as vosk-cn/. The copy on this repo's pre-release is the official file from
 * https://alphacephei.com/vosk/models/, mirrored because that site isn't reachable everywhere.
 */
abstract class FetchSpeechModel : DefaultTask() {
    @get:Input abstract val url: Property<String>
    @get:Input abstract val sha256: Property<String>
    @get:Internal abstract val cacheFile: RegularFileProperty
    @get:OutputDirectory abstract val outputDir: DirectoryProperty

    @TaskAction
    fun fetch() {
        val zip = cacheFile.get().asFile
        fun digest(): String = MessageDigest.getInstance("SHA-256").let { md ->
            zip.inputStream().use { s -> val b = ByteArray(1 shl 16); while (true) { val n = s.read(b); if (n < 0) break; md.update(b, 0, n) } }
            md.digest().joinToString("") { "%02x".format(it) }
        }
        if (!zip.exists() || digest() != sha256.get()) {
            zip.parentFile.mkdirs()
            logger.lifecycle("Downloading the speech model from ${url.get()}")
            URI(url.get()).toURL().openStream().use { input -> zip.outputStream().use { input.copyTo(it) } }
            check(digest() == sha256.get()) { "The downloaded speech model doesn't match its checksum" }
        }
        val out = outputDir.get().asFile.resolve("vosk-cn")
        out.deleteRecursively()
        ZipInputStream(zip.inputStream().buffered()).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val rel = e.name.substringAfter('/') // drop the top folder
                if (rel.isEmpty() || e.isDirectory) continue
                val f = out.resolve(rel)
                f.parentFile.mkdirs()
                f.outputStream().use { z.copyTo(it) }
            }
        }
    }
}

val fetchSpeechModel = tasks.register<FetchSpeechModel>("fetchSpeechModel") {
    url.set("https://github.com/Andrewfpai/OttoTones/releases/download/model-vosk-small-cn-0.22/vosk-model-small-cn-0.22.zip")
    sha256.set("3af8b0e7e0f835ae9d414ce5df580237a3cfb08d586c9fbbb0f7ff29ad5b14ba")
    cacheFile.set(rootProject.layout.projectDirectory.file("models/vosk-model-small-cn-0.22.zip"))
    outputDir.set(layout.buildDirectory.dir("generated/speechModel"))
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(fetchSpeechModel, FetchSpeechModel::outputDir)
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.12.01")
    implementation(composeBom)
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Offline speech recognition for the sound drill.
    implementation("net.java.dev.jna:jna:5.13.0@aar")
    implementation("com.alphacephei:vosk-android:0.3.47@aar")
    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
