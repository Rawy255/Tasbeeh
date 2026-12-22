import java.net.HttpURLConnection
import java.nio.file.Files
import java.nio.file.StandardCopyOption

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
        versionCode = 9
        versionName = "1.8"
    }
    buildTypes { release { isMinifyEnabled = false } }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

val adhkarAudioUrls = mapOf(
    "morning.mp3" to "https://archive.org/download/azkar_alsabah_w_almsaa/mashary_elafasy_sabah.mp3",
    "evening.mp3" to "https://archive.org/download/azkar_alsabah_w_almsaa/mashary_elafasy_masaa.mp3"
)

tasks.register("downloadAdhkarAudio") {
    val rawDir = file("src/main/res/raw")
    val minBytes = 100_000L
    outputs.files(adhkarAudioUrls.keys.map { rawDir.resolve(it) })

    doLast {
        rawDir.mkdirs()
        adhkarAudioUrls.forEach { (name, initialUrl) ->
            val out = rawDir.resolve(name)
            if (out.exists() && out.length() >= minBytes) return@forEach

            var done = false
            var lastError: Exception? = null
            var attempt = 0
            while (!done && attempt < 3) {
                attempt++
                val tmp = rawDir.resolve("$name.tmp")
                try {
                    var currentUrl = initialUrl
                    var redirects = 0
                    var conn: HttpURLConnection
                    while (true) {
                        conn = uri(currentUrl).toURL().openConnection() as HttpURLConnection
                        conn.connectTimeout = 15_000
                        conn.readTimeout = 30_000
                        conn.instanceFollowRedirects = false
                        val code = conn.responseCode
                        if (code in listOf(301, 302, 303, 307, 308)) {
                            val location = conn.getHeaderField("Location")
                                ?: throw IllegalStateException("Redirect without Location header for $name")
                            conn.disconnect()
                            if (++redirects > 5) {
                                throw IllegalStateException("Too many redirects for $name")
                            }
                            currentUrl = uri(currentUrl).resolve(location).toString()
                            continue
                        }
                        if (code !in 200..299) {
                            conn.disconnect()
                            throw IllegalStateException("HTTP $code while downloading $name")
                        }
                        break
                    }
                    try {
                        val contentType = (conn.contentType ?: "").lowercase()
                        if (contentType.startsWith("text/") || contentType.contains("html")) {
                            throw IllegalStateException("Unexpected Content-Type '$contentType' for $name")
                        }
                        conn.inputStream.use { input ->
                            tmp.outputStream().use { output -> input.copyTo(output) }
                        }
                    } finally {
                        conn.disconnect()
                    }
                    if (tmp.length() < minBytes) {
                        throw IllegalStateException("Downloaded file too small (${tmp.length()} bytes): $name")
                    }
                    Files.move(tmp.toPath(), out.toPath(), StandardCopyOption.REPLACE_EXISTING)
                    done = true
                } catch (e: Exception) {
                    tmp.delete()
                    lastError = e
                    if (attempt < 3) Thread.sleep(5_000)
                }
            }
            if (!done) throw lastError ?: IllegalStateException("Audio download failed: $name")
        }
    }
}
tasks.named("preBuild") { dependsOn("downloadAdhkarAudio") }
