package com.datazone.tooth.core.security

import android.content.*
import android.database.MatrixCursor
import android.net.Uri
import androidx.core.net.toUri
import android.os.*
import android.os.storage.StorageManager
import android.provider.OpenableColumns
import android.system.ErrnoException
import android.system.OsConstants
import java.io.FileNotFoundException
import java.util.UUID

/** Random, expiring URI grants. Camera output and protected ZIPs never enter shared storage. */
class TransferProvider : ContentProvider() {
    private class Buffer(val camera: Boolean, var data: ByteArray) {
        var used = data.size
        var closed = false
        var frozen = false
        @Synchronized fun wipe() {
            closed = true
            data.fill(0)
            data = byteArrayOf()
            used = 0
        }
    }

    companion object {
        private const val LIMIT = 12 * 1024 * 1024
        private val transfers = java.util.concurrent.ConcurrentHashMap<Uri, Buffer>()

        fun grant(context: Context, zip: ByteArray? = null): Uri {
            val name = if (zip == null) "capture.jpg" else "prescription.zip"
            val uri = "content://${context.packageName}.transfer/${UUID.randomUUID()}/$name".toUri()
            transfers[uri] = Buffer(zip == null, zip ?: byteArrayOf())
            Handler(Looper.getMainLooper()).postDelayed({ discard(uri) }, 300_000)
            return uri
        }

        fun discard(uri: Uri) { transfers.remove(uri)?.wipe() }

        fun freeze(uri: Uri) {
            transfers[uri]?.let { slot -> synchronized(slot) { slot.frozen = true } }
        }

        fun capture(uri: Uri): ByteArray {
            val slot = checkNotNull(transfers[uri])
            return synchronized(slot) {
                check(slot.camera && slot.used > 0 && !slot.closed)
                slot.frozen = true
                slot.data.copyOf(slot.used)
            }
        }
    }

    override fun onCreate() = true
    override fun getType(uri: Uri) = if (uri.lastPathSegment == "capture.jpg") "image/jpeg" else "application/zip"
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, args: Array<out String>?, order: String?): MatrixCursor? {
        val slot = transfers[uri] ?: return null
        val columns = projection ?: arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        return MatrixCursor(columns).apply {
            addRow(columns.map { when (it) {
                OpenableColumns.DISPLAY_NAME -> uri.lastPathSegment
                OpenableColumns.SIZE -> slot.used
                else -> null
            } })
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val slot = transfers[uri] ?: throw FileNotFoundException()
        if (!slot.camera && mode != "r") throw FileNotFoundException()
        val flags = if (slot.camera) ParcelFileDescriptor.MODE_READ_WRITE else ParcelFileDescriptor.MODE_READ_ONLY
        val worker = HandlerThread("Document transfer").apply { start() }
        val proxy = object : ProxyFileDescriptorCallback() {
            override fun onGetSize() = synchronized(slot) { slot.used.toLong() }
            override fun onRead(offset: Long, size: Int, data: ByteArray): Int = synchronized(slot) {
                if (offset !in 0L until slot.used.toLong()) return 0
                val count = minOf(size, slot.used - offset.toInt())
                slot.data.copyInto(data, 0, offset.toInt(), offset.toInt() + count)
                count
            }
            override fun onWrite(offset: Long, size: Int, data: ByteArray): Int = synchronized(slot) {
                if (slot.closed || slot.frozen || !slot.camera || offset !in 0L..(LIMIT-size).toLong()) {
                    throw ErrnoException("capture", OsConstants.ENOSPC)
                }
                if (slot.data.isEmpty()) slot.data = ByteArray(LIMIT)
                data.copyInto(slot.data, offset.toInt(), 0, size)
                slot.used = maxOf(slot.used, offset.toInt() + size)
                size
            }
            override fun onFsync() = Unit
            override fun onRelease() { worker.quitSafely() }
        }
        return try {
            requireNotNull(context).getSystemService(StorageManager::class.java)
                .openProxyFileDescriptor(flags, proxy, Handler(worker.looper))
        } catch (failure: Exception) {
            worker.quitSafely()
            throw FileNotFoundException()
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun update(uri: Uri, values: ContentValues?, selection: String?, args: Array<out String>?) = 0
    override fun delete(uri: Uri, selection: String?, args: Array<out String>?) = 0
}
