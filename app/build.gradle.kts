import java.net.URI
import java.security.MessageDigest
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// sherpa-onnx runs Kubo's Kokoro voice. It isn't published to Maven Central, so the build fetches the
// release from GitHub into app/libs (not committed) and refuses any file whose SHA-256 differs from the pin.
// This variant has ONNX Runtime linked in: one 25 MB library for arm64 instead of four totalling 36 MB.
val sherpaVersion = "2.0.4"
val sherpaSha256 = "0a8a733aeec4da28f0a22375606ee1c7d8b9c7125babd707a9a0d4e3a3975087"
val sherpaAar = file("libs/sherpa-onnx-static-link-onnxruntime-$sherpaVersion.aar")

fun sha256(f: File): String = MessageDigest.getInstance("SHA-256").let { md ->
    f.inputStream().use { input ->
        val buf = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            md.update(buf, 0, n)
        }
    }
    md.digest().joinToString("") { "%02x".format(it) }
}

if (!sherpaAar.isFile || sha256(sherpaAar) != sherpaSha256) {
    val url = "https://github.com/k2-fsa/sherpa-onnx/releases/download/v$sherpaVersion/${sherpaAar.name}"
    logger.lifecycle("Downloading $url")
    sherpaAar.parentFile.mkdirs()
    val tmp = File(sherpaAar.path + ".part")
    URI(url).toURL().openStream().use { input -> tmp.outputStream().use { input.copyTo(it) } }
    val got = sha256(tmp)
    if (got != sherpaSha256) {
        tmp.delete()
        throw GradleException("${sherpaAar.name}: SHA-256 is $got, expected $sherpaSha256")
    }
    sherpaAar.delete()
    tmp.renameTo(sherpaAar)
}

android {
    namespace = "app.deskbuddy"
    compileSdk = 36

    defaultConfig {
        applicationId = "app.deskbuddy"
        minSdk = 33
        targetSdk = 36
        versionCode = 1
        versionName = "0.1"

        // The voice library is native code; ship only the 64-bit ARM build that current phones use.
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures {
        buildConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget = JvmTarget.JVM_17 }
}

dependencies {
    implementation(files(sherpaAar))
    // Runs Gemma, Kubo's brain. Newer versions (0.20+) need newer Android build tools.
    implementation("com.google.ai.edge.litertlm:litertlm-android:0.19.1")
    testImplementation("junit:junit:4.13.2")
}
