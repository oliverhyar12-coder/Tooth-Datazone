package com.datazone.tooth.core.security

import android.content.Context
import android.util.AtomicFile
import java.io.File

/** Small device-local state. Bind each file to a different authenticated purpose. */
internal class PrivateState(directory: File, private val purpose: String, private val keys: DeviceKeys) {
    constructor(context: Context, purpose: String) :
        this(context.noBackupFilesDir, purpose, AndroidDeviceKeys())

    private val file = AtomicFile(File(directory, purpose))
    fun exists() = file.baseFile.exists() || File(file.baseFile.path + ".bak").exists()
    fun clear() = file.delete()

    fun save(value: String) {
        val bytes = value.toByteArray()
        val cipher = encryptor(keys.vault(false))
        cipher.updateAAD(purpose.toByteArray())
        val sealed = try { cipher.seal(bytes) } finally { bytes.fill(0) }
        val out = file.startWrite()
        try {
            out.write(sealed)
            file.finishWrite(out)
        } catch (error: Throwable) {
            file.failWrite(out)
            throw error
        }
    }

    fun read(): String? {
        if (!exists()) return null
        val box = file.readFully()
        val cipher = decryptor(keys.vault(false), box)
        cipher.updateAAD(purpose.toByteArray())
        val bytes = cipher.open(box)
        return try { bytes.decodeToString() } finally { bytes.fill(0) }
    }
}
