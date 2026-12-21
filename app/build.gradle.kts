plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.rawy.tasbeeh"
    compileSdk = 34
    defaultConfig {
        applicationId = "com.rawy.tasbeeh"
        minSdk = 24
        targetSdk = 34
        versionCode = 7
        versionName = "1.6"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    lint { checkReleaseBuilds = false }
}

tasks.register("downloadAdhkarAudio") {
    doLast {
        val audio = mapOf(
            "morning.mp3" to "https://archive.org/download/azkar_alsabah_w_almsaa/mashary_elafasy_sabah.mp3",
            "evening.mp3" to "https://archive.org/download/azkar_alsabah_w_almsaa/mashary_elafasy_masaa.mp3"
        )
        val dir = file("src/main/res/raw")
        dir.mkdirs()
        audio.forEach { (name, url) ->
            val out = java.io.File(dir, name)
            if (!out.exists() || out.length() < 100000) {
                var done = false
                var lastError: Exception? = null
                var attempt = 0
                while (!done && attempt < 3) {
                    attempt++
                    try {
                        java.net.URL(url).openStream().use { input ->
                            out.outputStream().use { input.copyTo(it) }
                        }
                        done = out.length() >= 100000
                        if (!done) lastError = Exception("Downloaded file too small: $name")
                    } catch (e: Exception) {
                        lastError = e
                        if (attempt < 3) Thread.sleep(5000)
                    }
                }
                if (!done) throw lastError ?: Exception("Audio download failed: $name")
            }
        }
    }
}
tasks.named("preBuild") { dependsOn("downloadAdhkarAudio") }
