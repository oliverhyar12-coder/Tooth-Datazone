package com.datazone.tooth.update

import java.net.URI
import java.io.InputStream
import java.io.OutputStream
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal const val MAX_METADATA_BYTES = 32_768
internal const val MAX_APK_BYTES = 200L * 1024 * 1024
private val stableVersion = Regex("(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})\\.(0|[1-9][0-9]{0,5})")

internal data class ReleaseMetadata(
    val versionCode: Long,
    val versionName: String,
    val packageName: String,
    val sha256: String,
    val size: Long,
    val changelog: String,
) {
    val asset get() = "tooth-data-zone-$versionName.apk"

    companion object {
        fun parse(raw: String): ReleaseMetadata {
            require(raw.toByteArray().size <= MAX_METADATA_BYTES)
            val json = JSONObject(raw)
            fun number(key: String): Long = when (val value = json.get(key)) {
                is Int -> value.toLong()
                is Long -> value
                else -> error("Invalid update metadata number")
            }
            require(number("schema") == 1L && json.get("channel") == "stable")
            val version = json.get("versionName") as String
            val code = number("versionCode")
            val bytes = number("size")
            val digest = json.get("sha256") as String
            val notes = json.get("changelog") as String
            require(stableVersion.matches(version) && code in 1..2_100_000_000)
            require(digest.matches(Regex("[0-9a-f]{64}")) && bytes in 1..MAX_APK_BYTES)
            require(notes.length <= 4000 && notes.none { it.isISOControl() && it !in "\n\r\t" })
            return ReleaseMetadata(code, version, json.get("packageName") as String, digest, bytes, notes)
        }
    }

    fun available(installed: Long, applicationId: String) =
        packageName == applicationId && versionCode > installed
}

internal class ReleaseUrls(feed: String) {
    val metadata = URI(feed)
    private val github = metadata.host == "github.com"
    private val repositoryPath = if (github) {
        val match = Regex("/[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+/releases/latest/download/tdz-update\\.json")
        require(match.matches(metadata.path))
        metadata.path.substringBefore("/releases/latest/")
    } else ""

    init {
        require(secure(metadata) && metadata.rawQuery == null && metadata.rawPath.endsWith("/tdz-update.json"))
    }

    fun apk(release: ReleaseMetadata): URI =
        if (github) metadata.resolve("$repositoryPath/releases/download/v${release.versionName}/${release.asset}")
        else metadata.resolve(release.asset)

    fun permits(uri: URI): Boolean {
        if (!secure(uri)) return false
        if (!github) return uri.host.equals(metadata.host, ignoreCase = true) && uri.port == metadata.port
        return (uri.host == "github.com" && uri.rawPath.startsWith("$repositoryPath/releases/")) ||
            uri.host == "release-assets.githubusercontent.com" || uri.host == "objects.githubusercontent.com"
    }

    private fun secure(uri: URI) = uri.scheme == "https" && uri.host != null && uri.rawUserInfo == null &&
        uri.rawFragment == null && uri.port == -1
}

internal suspend fun copyVerifiedApk(
    source: InputStream,
    destination: OutputStream,
    release: ReleaseMetadata,
    progress: (Float) -> Unit = {},
) {
    val job = currentCoroutineContext()
    val digest = MessageDigest.getInstance("SHA-256")
    val bytes = ByteArray(64 * 1024)
    var transferred = 0L
    var lastPercent = -1
    val started = System.nanoTime()
    while (true) {
        job.ensureActive()
        check(System.nanoTime() - started < java.util.concurrent.TimeUnit.MINUTES.toNanos(15))
        val count = source.read(bytes)
        if (count < 0) break
        transferred += count
        require(transferred <= release.size)
        destination.write(bytes, 0, count)
        digest.update(bytes, 0, count)
        val percent = (100 * transferred / release.size).toInt()
        if (percent != lastPercent) {
            lastPercent = percent
            progress(percent / 100f)
        }
    }
    require(transferred == release.size && digest.digest().joinToString("") { "%02x".format(it) } == release.sha256)
}
