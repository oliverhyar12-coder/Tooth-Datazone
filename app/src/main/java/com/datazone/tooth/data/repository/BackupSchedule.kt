package com.datazone.tooth.data.repository

import android.content.Context
import android.util.AtomicFile
import com.datazone.tooth.core.security.*
import java.io.File
import java.io.OutputStream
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
    private fun files() = (0..1).map(::snapshot).filter { it.baseFile.isFile }.sortedByDescending { it.baseFile.lastModified() }
    private fun status(days: Int) = BackupStatus(days, files().map { it.baseFile.lastModified() })

    suspend fun disable() = withContext(Dispatchers.IO) {
        mutex.withLock { rule.clear(); status(0) }
    }

    suspend fun enable(backup: ClinicBackup, days: Int, phrase: String): BackupStatus = withContext(Dispatchers.IO) {
        require(days == 1 || days == 7)
        require(phrase.length in 12..256) { "Use 12–256 characters." }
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
            val stamp = files().firstOrNull()?.baseFile?.lastModified() ?: 0L
            if (now - stamp >= TimeUnit.DAYS.toMillis(days.toLong())) create(backup, config.substringAfter('\n'))
            status(days)
        }
    }

    private suspend fun create(backup: ClinicBackup, phrase: String) {
        check(folder.isDirectory || folder.mkdirs())
        val previous = files().firstOrNull()?.baseFile
        val target = if (previous == snapshot(0).baseFile) snapshot(1) else snapshot(0)
        val output = target.startWrite()
        try {
            backup.export(phrase, output)
            output.fd.sync()
            target.finishWrite(output)
        } catch (error: Throwable) {
            target.failWrite(output)
            throw error
        }
    }

    suspend fun copy(stamp: Long, output: OutputStream) = withContext(Dispatchers.IO) {
        mutex.withLock {
            files().single { it.baseFile.lastModified() == stamp }.openRead().use { it.copyTo(output) }
        }
    }

    companion object { private val mutex = Mutex() }
}
