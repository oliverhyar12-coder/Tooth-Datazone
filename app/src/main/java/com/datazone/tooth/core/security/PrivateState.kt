package com.datazone.tooth.core.security

import android.content.Context
import android.util.AtomicFile
import java.io.DataInputStream
import java.io.File

/** Small device-local state. Bind each file to a different authenticated purpose. */
internal class PrivateState(directory: File, private val purpose: String, private val keys: DeviceKeys) {
    constructor(context: Context, purpose: String) :
        this(context.noBackupFilesDir, purpose, AndroidDeviceKeys())

    private val file = AtomicFile(File(directory, purpose))
    fun exists() = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
    fun clear() {
        file.delete()
        check(!exists())
    }

    fun save(value: String) {
        val bytes = value.toByteArray()
        val sealed = try {
            require(bytes.size <= MAX_STATE_BYTES)
            val cipher = encryptor(keys.vault(false))
            cipher.updateAAD(purpose.toByteArray())
            cipher.seal(bytes)
        } finally { bytes.fill(0) }
        val out = file.startWrite()
        try {
            out.write(sealed)
            file.finishWrite(out)
        } catch (error: Throwable) {
            file.failWrite(out)
            throw error
        }
        // Some Android versions report an AtomicFile rename failure only through logcat.
        check(readBox().contentEquals(sealed))
    }

    private fun readBox() = file.openRead().use { stream ->
        val length = stream.channel.size()
        check(length in 28L..(MAX_STATE_BYTES + 28L))
        ByteArray(length.toInt()).also { DataInputStream(stream).readFully(it) }
    }

    fun read(): String? {
        if (!exists()) return null
        val box = readBox()
        val cipher = decryptor(keys.vault(false), box)
        cipher.updateAAD(purpose.toByteArray())
        val bytes = cipher.open(box)
        return try { bytes.decodeToString(throwOnInvalidSequence = true) } finally { bytes.fill(0) }
    }

    private companion object { const val MAX_STATE_BYTES = 8 * 1024 * 1024 }
}
