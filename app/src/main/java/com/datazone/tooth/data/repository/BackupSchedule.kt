package com.datazone.tooth.data.repository

import android.content.Context
import android.util.AtomicFile
import com.datazone.tooth.core.security.*
import java.io.File
import java.io.OutputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption.*
import java.security.DigestOutputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class BackupStatus(val days: Int = 0, val snapshots: List<Long> = emptyList())

/** Runs only within the current authenticated session. Never opens a database on its own. */
class BackupSchedule(private val directory: File, keys: DeviceKeys) {
    constructor(context: Context) : this(context.noBackupFilesDir, AndroidDeviceKeys())

    private val rule = PrivateState(directory, "tdz-schedule-v1", keys)
    private val folder = File(directory, "recovery")
    private fun snapshot(slot: Int) = AtomicFile(File(folder, "clinic-$slot.tdz"))
    private fun updateSnapshot() = AtomicFile(File(folder, "pre-update.tdz"))
    private fun scheduledFiles() = (0..1).map(::snapshot).filter { it.baseFile.isFile }
        .sortedByDescending { it.baseFile.lastModified() }
    private fun files() = (scheduledFiles() + updateSnapshot()).filter { it.baseFile.isFile }
        .sortedByDescending { it.baseFile.lastModified() }
    private fun status(days: Int) = BackupStatus(days, files().map { it.baseFile.lastModified() })

    suspend fun disable() = withContext(Dispatchers.IO) {
        mutex.withLock { rule.clear(); status(0) }
    }

    suspend fun enable(backup: ClinicBackup, days: Int, phrase: String): BackupStatus = withContext(Dispatchers.IO) {
        require(days == 1 || days == 7)
        require(strongPassphrase(phrase)) { "Use 16–256 characters, at least 8 different characters and no outer spaces." }
        mutex.withLock {
            create(backup, phrase)
            rule.save("$days\n$phrase")
            status(days)
        }
    }

    suspend fun checkDue(backup: ClinicBackup, now: Long = System.currentTimeMillis()) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val config = rule.read() ?: return@withLock status(0)
            val days = config.substringBefore('\n').toInt()
            val stamp = scheduledFiles().firstOrNull()?.baseFile?.lastModified() ?: 0L
            if (now - stamp >= TimeUnit.DAYS.toMillis(days.toLong())) create(backup, config.substringAfter('\n'))
            status(days)
        }
    }

    private suspend fun create(backup: ClinicBackup, phrase: String) {
        val previous = scheduledFiles().firstOrNull()?.baseFile
        val target = if (previous == snapshot(0).baseFile) snapshot(1) else snapshot(0)
        write(backup, phrase, target, BackupAction.ROTATED)
    }

    suspend fun beforeUpdate(backup: ClinicBackup, phrase: String) = withContext(Dispatchers.IO) {
        require(strongPassphrase(phrase))
        mutex.withLock { write(backup, phrase, updateSnapshot(), BackupAction.PRE_UPDATE) }
    }

    private suspend fun write(backup: ClinicBackup, phrase: String, target: AtomicFile, action: BackupAction) {
        check(folder.isDirectory || folder.mkdirs())
        // Keep the existing snapshots until the complete candidate authenticates on disk.
        val pending = File(folder, "pending.tdz")
        try {
            val digest = pending.outputStream().use { output ->
                backup.snapshot(phrase, output).also { output.fd.sync() }
            }
            val proof = pending.inputStream().use { backup.verify(phrase, it) }
            check(proof.digest == digest)
            Files.move(pending.toPath(), target.baseFile.toPath(), ATOMIC_MOVE, REPLACE_EXISTING)
            backup.record(action, digest)
        } finally {
            pending.delete()
        }
    }

    suspend fun copy(stamp: Long, output: OutputStream) = withContext(Dispatchers.IO) {
        mutex.withLock {
            val hash = sha256()
            files().single { it.baseFile.lastModified() == stamp }.openRead().use {
                it.copyTo(DigestOutputStream(output, hash))
            }
            hash.fingerprint()
        }
    }

    companion object { private val mutex = Mutex() }
}
