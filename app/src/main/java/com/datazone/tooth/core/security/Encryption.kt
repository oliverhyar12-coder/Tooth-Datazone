package com.datazone.tooth.core.security

import android.os.Build
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import javax.inject.Inject

private const val TRANSFORMATION = "AES/GCM/NoPadding"
private const val IV_SIZE = 12
private const val KEYSTORE = "AndroidKeyStore"
private const val DEVICE_ALIAS = "com.datazone.tooth.vault.v1"
private const val BIO_ALIAS = "com.datazone.tooth.biometric.v1"

internal fun randomBytes(size: Int) = ByteArray(size).also(SecureRandom()::nextBytes)

internal fun encryptor(key: SecretKey): Cipher =
    Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, key) }

internal fun decryptor(key: SecretKey, box: ByteArray): Cipher =
    Cipher.getInstance(TRANSFORMATION).apply {
        init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, box, 0, IV_SIZE))
    }

internal fun Cipher.seal(data: ByteArray): ByteArray = iv + doFinal(data)
internal fun Cipher.open(box: ByteArray): ByteArray = doFinal(box, IV_SIZE, box.size - IV_SIZE)

internal fun pinKey(pin: String, salt: ByteArray): SecretKey {
    val chars = pin.toCharArray()
    val spec = PBEKeySpec(chars, salt, 600_000, 256)
    chars.fill('\u0000')
    try {
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        return SecretKeySpec(bytes, "AES").also { bytes.fill(0) }
    } finally {
        spec.clearPassword()
    }
}

interface DeviceKeys {
    fun vault(create: Boolean): SecretKey
    fun biometric(create: Boolean): SecretKey
    fun forgetBiometric()
}

class AndroidDeviceKeys @Inject constructor() : DeviceKeys {
    private fun store() = KeyStore.getInstance(KEYSTORE).apply { load(null) }

    override fun vault(create: Boolean): SecretKey = if (create) {
        generate(DEVICE_ALIAS, false)
    } else {
        checkNotNull(store().getKey(DEVICE_ALIAS, null) as? SecretKey)
    }

    override fun biometric(create: Boolean): SecretKey = if (create) {
        generate(BIO_ALIAS, true)
    } else {
        checkNotNull(store().getKey(BIO_ALIAS, null) as? SecretKey)
    }

    override fun forgetBiometric() = store().deleteEntry(BIO_ALIAS)

    @Suppress("DEPRECATION")
    private fun generate(alias: String, biometric: Boolean): SecretKey {
        val spec = KeyGenParameterSpec.Builder(
            alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        ).setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
        if (biometric) {
            spec.setUserAuthenticationRequired(true)
            spec.setInvalidatedByBiometricEnrollment(true)
            if (Build.VERSION.SDK_INT >= 30) {
                spec.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)
            } else {
                spec.setUserAuthenticationValidityDurationSeconds(-1)
            }
        }
        return KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE).run {
            init(spec.build())
            generateKey()
        }
    }
}
