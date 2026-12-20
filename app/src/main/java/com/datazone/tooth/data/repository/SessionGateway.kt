package com.datazone.tooth.data.repository

import com.datazone.tooth.core.security.CredentialVault
import com.datazone.tooth.core.security.VaultStatus
import com.datazone.tooth.data.database.DatabaseFactory
import com.datazone.tooth.data.database.ToothDatabase
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.ClinicRepository
import com.datazone.tooth.domain.PatientRepository
import com.datazone.tooth.domain.chart.DentalRepository
import java.io.Closeable
import javax.crypto.Cipher
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.first

class ClinicSession internal constructor(
    private val database: ToothDatabase,
    private val secret: ByteArray,
) : Closeable {
    val clinic: ClinicRepository = LocalClinicRepository(database)
    val patients: PatientRepository = LocalPatientRepository(database)
    val finance = FinanceRepository(database)
    val dental: DentalRepository = LocalDentalRepository(database)

    fun addPin(vault: CredentialVault, pin: String) = vault.setFirstPin(pin, secret)

    fun enableBiometric(vault: CredentialVault, authenticated: Cipher) {
        vault.enroll(authenticated, secret)
    }

    override fun close() {
        try {
            database.close()
        } finally {
            secret.fill(0)
        }
    }
}

/** Owns the only path from credentials to open repositories. No unencrypted fallback. */
@Singleton
class SessionGateway @Inject constructor(
    private val databases: DatabaseFactory,
    val vault: CredentialVault,
) {
    fun status(): VaultStatus? = vault.status().also { status ->
        check(status != null || !databases.exists())
    }

    suspend fun setup(profile: Clinic, pin: String): ClinicSession {
        check(status() == null)
        return open(vault.create(profile, pin))
    }

    suspend fun setupBiometric(clinic: Clinic, authenticated: Cipher): ClinicSession {
        check(status() == null)
        return open(vault.createBiometric(clinic, authenticated))
    }

    suspend fun login(pin: String) = open(vault.unlock(pin))
    suspend fun login(authenticated: Cipher) = open(vault.unlock(authenticated))

    private suspend fun open(secret: ByteArray): ClinicSession {
        var database: ToothDatabase? = null
        try {
            val pending = vault.pendingClinic(secret)
            check(pending != null || databases.exists())
            database = databases.build(secret)
            val clinic = LocalClinicRepository(database)
            if (pending != null && database.clinic().clinic().first() == null) {
                clinic.initialize(pending)
            }
            clinic.observeClinic().first()
            clinic.observePreferences().first()
            if (pending != null) vault.initialized()
            return ClinicSession(database, secret)
        } catch (error: Throwable) {
            secret.fill(0)
            database?.close()
            throw error
        }
    }
}
