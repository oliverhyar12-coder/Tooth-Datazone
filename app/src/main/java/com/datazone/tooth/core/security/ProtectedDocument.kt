package com.datazone.tooth.core.security

import com.datazone.tooth.domain.safeText
import java.io.OutputStream
import net.lingala.zip4j.io.outputstream.ZipOutputStream
import net.lingala.zip4j.model.ZipParameters
import net.lingala.zip4j.model.enums.AesKeyStrength
import net.lingala.zip4j.model.enums.EncryptionMethod

/** Applies to new secrets. Keep existing schedules and recovery files readable. */
internal fun strongPassphrase(value: String) = value.length in 16..256 && value.trim() == value &&
    value.safeText() && value.toSet().size >= 8

/** AES-encrypted, single file ZIP. Only neutral, app-defined names are used in the public directory. */
internal object ProtectedDocument {
    fun accepts(passphrase: String) = passphrase.length <= 128 && strongPassphrase(passphrase)

    suspend fun write(
        target: OutputStream, name: String, passphrase: String,
        content: suspend (OutputStream) -> Unit,
    ) {
        require(accepts(passphrase))
        require(name in setOf("clinic.csv", "statement.pdf", "invoice.pdf", "prescription.pdf", "receipt.pdf",
            "document.pdf", "image.jpg", "image.png"))
        val password = passphrase.toCharArray()
        try {
            ZipOutputStream(target.buffered(), password).use { zip ->
                zip.putNextEntry(ZipParameters().apply {
                    fileNameInZip = name
                    isEncryptFiles = true
                    encryptionMethod = EncryptionMethod.AES
                    aesKeyStrength = AesKeyStrength.KEY_STRENGTH_256
                })
                content(zip)
                zip.closeEntry()
            }
        } finally {
            password.fill('\u0000')
        }
    }
}
