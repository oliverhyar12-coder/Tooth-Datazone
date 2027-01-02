package com.datazone.tooth.update

import java.io.File
import java.io.IOException
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

internal class UpdateTransport(private val urls: ReleaseUrls) {
    suspend fun metadata(): String = withContext(Dispatchers.IO) {
        request(urls.metadata) { connection ->
            connection.inputStream.use { input ->
                val bytes = input.readNBytesCompat(MAX_METADATA_BYTES + 1)
                require(bytes.size <= MAX_METADATA_BYTES)
                bytes.decodeToString(throwOnInvalidSequence = true)
            }
        }
    }

    suspend fun download(release: ReleaseMetadata, file: File, progress: (Float) -> Unit) =
        withContext(Dispatchers.IO) {
            request(urls.apk(release)) { connection ->
                val length = connection.contentLengthLong
                require(length < 0 || length == release.size)
                connection.inputStream.buffered().use { input ->
                    file.outputStream().buffered().use { output -> copyVerifiedApk(input, output, release, progress) }
                }
            }
        }

    private inline fun <T> request(start: URI, read: (HttpsURLConnection) -> T): T {
        var next = start
        repeat(5) {
            require(urls.permits(next))
            val connection = next.toURL().openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 10_000
                connection.readTimeout = 15_000
                connection.useCaches = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                connection.setRequestProperty("User-Agent", "ToothDataZone-Update")
                when (connection.responseCode) {
                    200 -> return read(connection)
                    301, 302, 303, 307, 308 -> next =
                        next.resolve(requireNotNull(connection.getHeaderField("Location")))
                    else -> throw IOException("Update service unavailable")
                }
            } finally {
                connection.disconnect()
            }
        }
        throw IOException("Too many redirects")
    }
}

private fun java.io.InputStream.readNBytesCompat(limit: Int): ByteArray {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(4096)
    while (output.size() < limit) {
        val read = read(buffer, 0, minOf(buffer.size, limit - output.size()))
        if (read < 0) break
        output.write(buffer, 0, read)
    }
    return output.toByteArray()
}
