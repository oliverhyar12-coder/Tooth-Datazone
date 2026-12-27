package com.datazone.tooth.core.security

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import android.util.AtomicFile
import com.datazone.tooth.domain.Attempts
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.DeviceTime
import com.datazone.tooth.domain.errors
import com.datazone.tooth.domain.pinError
import dagger.hilt.android.qualifiers.ApplicationContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.security.MessageDigest
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject
import javax.inject.Singleton

class PinRejected(val remainingMillis: Long) : Exception()

private data class Record(
    val salt: ByteArray,
    val wrapped: ByteArray,
    val biometric: ByteArray = byteArrayOf(),
    val pendingClinic: ByteArray = byteArrayOf(),
    val attempts: Attempts = Attempts(),
)

data class VaultStatus(val biometric: Boolean, val delayMillis: Long, val hasPin: Boolean)

/** Versioned, authenticated, device-bound file. All calls run on the IO dispatcher. */
@Singleton
class CredentialVault @Inject constructor(
    @ApplicationContext context: Context,
    private val keys: DeviceKeys,
) {
    private val file = AtomicFile(File(context.noBackupFilesDir, "access.v1"))
    private val resolver = context.contentResolver
    private fun now() = DeviceTime(
        System.currentTimeMillis(), SystemClock.elapsedRealtime(),
        Settings.Global.getInt(resolver, Settings.Global.BOOT_COUNT, -1),
    )

    @Synchronized
    fun status(): VaultStatus? {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists()) return null
        val record = read()
        return VaultStatus(record.biometric.isNotEmpty(), record.attempts.remainingMillis(now()), record.wrapped.isNotEmpty())
    }

    // First launch can be interrupted between writing the key and committing Room.
    // Keep the profile sealed under the random DB secret until initialization commits.
    @Synchronized
    fun create(clinic: Clinic, pin: String): ByteArray {
        require(pinError(pin, pin) == null)
        return initialize(clinic, pin, null)
    }

    @Synchronized
    fun prepareSetup(): Cipher {
        check(status() == null)
        return encryptor(keys.biometric(create = true))
    }

    @Synchronized
    fun createBiometric(clinic: Clinic, authenticated: Cipher) = initialize(clinic, null, authenticated)

    private fun initialize(clinic: Clinic, pin: String?, biometric: Cipher?): ByteArray {
        check(status() == null)
        require(clinic.errors().isEmpty())
        val secret = randomBytes(32)
        val salt = randomBytes(16)
        val profile = pack {
            writeUTF(clinic.name)
            writeUTF(clinic.dentist)
            writeUTF(clinic.phone)
            writeUTF(clinic.address)
        }
        return try {
            val record = Record(
                salt, if (pin == null) byteArrayOf() else encryptor(pinKey(pin, salt)).seal(secret),
                biometric = if (pin == null) checkNotNull(biometric).seal(secret) else byteArrayOf(),
                pendingClinic = encryptor(SecretKeySpec(secret, "AES")).seal(profile),
            )
            write(record, create = true)
            secret
        } catch (failure: Throwable) {
            secret.fill(0)
            throw failure
        } finally {
            profile.fill(0)
        }
    }

    @Synchronized
    fun pendingClinic(secret: ByteArray): Clinic? {
        val encrypted = read().pendingClinic
        if (encrypted.isEmpty()) return null
        val profile = decryptor(SecretKeySpec(secret, "AES"), encrypted).open(encrypted)
        return try {
            DataInputStream(ByteArrayInputStream(profile)).use {
                Clinic(it.readUTF(), it.readUTF(), it.readUTF(), it.readUTF())
            }
        } finally { profile.fill(0) }
    }

    @Synchronized
    fun initialized() = write(read().copy(pendingClinic = byteArrayOf()))

    @Synchronized
    fun unlock(pin: String): ByteArray {
        val record = read()
        check(record.wrapped.isNotEmpty())
        val delay = record.attempts.remainingMillis(now())
        if (delay > 0) throw PinRejected(delay)
        // Reserve an attempt before doing expensive verification, even across process death.
        val failed = record.attempts.failed(now())
        write(record.copy(attempts = failed))
        val key = pinKey(pin, record.salt)
        val secret = try {
            decryptor(key, record.wrapped).open(record.wrapped)
        } catch (_: AEADBadTagException) {
            val completed = record.attempts.failed(now())
            write(record.copy(attempts = completed))
            throw PinRejected(completed.remainingMillis(now()))
        }
        return finishUnlock(record, secret)
    }

    @Synchronized
    fun changePin(old: String, new: String): Boolean {
        require(old != new && pinError(new, new) == null)
        val secret = unlock(old)
        try {
            val salt = randomBytes(16)
            write(Record(salt, encryptor(pinKey(new, salt)).seal(secret)))
            return retireBiometricKey()
        } finally {
            secret.fill(0)
        }
    }

    @Synchronized
    fun prepareBiometric(enroll: Boolean): Cipher = if (enroll) {
        check(read().biometric.isEmpty())
        encryptor(keys.biometric(create = true))
    } else {
        decryptor(keys.biometric(create = false), read().biometric)
    }

    @Synchronized
    fun enroll(cipher: Cipher, secret: ByteArray) {
        write(read().copy(biometric = cipher.seal(secret)))
    }

    @Synchronized
    fun unlock(cipher: Cipher): ByteArray {
        val record = read()
        val secret = cipher.open(record.biometric)
        return finishUnlock(record, secret)
    }

    @Synchronized
    fun setFirstPin(pin: String, secret: ByteArray) {
        val record = read()
        require(record.wrapped.isEmpty() && record.biometric.isNotEmpty() && pinError(pin, pin) == null)
        val salt = randomBytes(16)
        write(record.copy(salt = salt, wrapped = encryptor(pinKey(pin, salt)).seal(secret)))
    }

    @Synchronized
    fun preparePinRemoval(current: String): Cipher {
        check(read().biometric.isNotEmpty())
        unlock(current).fill(0)
        return prepareBiometric(enroll = false)
    }

    // Enrollment may have invalidated the biometric key since the PIN was last used.
    // Verify a fresh per-use unlock of this exact clinic before dropping its PIN envelope.
    @Synchronized
    internal fun removePin(authenticated: Cipher, liveSecret: ByteArray) {
        val record = read()
        check(record.biometric.isNotEmpty() && record.wrapped.isNotEmpty())
        val recovered = authenticated.open(record.biometric)
        try {
            check(MessageDigest.isEqual(recovered, liveSecret))
            write(record.copy(wrapped = byteArrayOf()))
        } finally {
            recovered.fill(0)
        }
    }

    @Synchronized
    fun disableBiometric(): Boolean {
        val record = read()
        check(record.wrapped.isNotEmpty())
        write(record.copy(biometric = byteArrayOf()))
        return retireBiometricKey()
    }

    // The authenticated vault has already committed the change and discarded the
    // old biometric envelope. A Keystore cleanup failure cannot roll that back.
    private fun retireBiometricKey(): Boolean = try {
        keys.forgetBiometric()
        true
    } catch (_: Exception) {
        false
    }

    private fun finishUnlock(record: Record, secret: ByteArray): ByteArray = try {
        write(record.copy(attempts = Attempts()))
        secret
    } catch (failure: Throwable) {
        secret.fill(0)
        throw failure
    }

    private fun pack(block: DataOutputStream.() -> Unit): ByteArray = ByteArrayOutputStream().use {
        DataOutputStream(it).use(block)
        it.toByteArray()
    }

    private fun write(record: Record, create: Boolean = false) {
        val bytes = pack {
            writeInt(1)
            for (part in listOf(record.salt, record.wrapped, record.biometric, record.pendingClinic)) {
                writeInt(part.size)
                write(part)
            }
            with(record.attempts) {
                writeInt(failures)
                writeLong(untilWall)
                writeLong(untilElapsed)
                writeInt(boot)
            }
        }
        val encrypted = try { encryptor(keys.vault(create)).seal(bytes) } finally { bytes.fill(0) }
        val stream = file.startWrite()
        try {
            stream.write(encrypted)
            file.finishWrite(stream)
        } catch (e: Exception) {
            file.failWrite(stream)
            throw e
        }
        check(file.readFully().contentEquals(encrypted))
    }

    private fun read(): Record {
        val box = file.openRead().use { input ->
            val length = input.channel.size()
            check(length in 28..16384)
            ByteArray(length.toInt()).also { DataInputStream(input).readFully(it) }
        }
        val bytes = decryptor(keys.vault(false), box).open(box)
        try {
            return DataInputStream(ByteArrayInputStream(bytes)).use { input ->
                check(input.readInt() == 1)
                fun part(): ByteArray {
                    val length = input.readInt()
                    check(length in 0..input.available())
                    return ByteArray(length).also { input.readFully(it) }
                }
                val record = Record(part(), part(), part(), part(),
                    Attempts(input.readInt(), input.readLong(), input.readLong(), input.readInt()))
                check(input.available() == 0 && record.salt.size == 16)
                check(record.attempts.failures in 0..10)
                check(record.wrapped.size == 60 || record.wrapped.isEmpty() && record.biometric.size == 60)
                check(record.biometric.isEmpty() || record.biometric.size == 60)
                record
            }
        } finally {
            bytes.fill(0)
        }
    }
}
