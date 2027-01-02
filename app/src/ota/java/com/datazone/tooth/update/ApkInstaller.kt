package com.datazone.tooth.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.IntentCompat
import androidx.core.content.pm.PackageInfoCompat
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.withContext

internal object InstallFeedback {
    val confirmation = MutableStateFlow<Intent?>(null)
    val revision = MutableStateFlow(0L)
    fun changed() { revision.value += 1 }
}

internal class ApkInstaller(private val context: Context) {
    private val manager = context.packageManager
    private val installer = manager.packageInstaller
    private val store = UpdateStore(context).preferences

    @Suppress("DEPRECATION")
    fun verify(file: File, release: ReleaseMetadata) {
        val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
            else PackageManager.GET_SIGNATURES
        val installed = manager.getPackageInfo(context.packageName, flags)
        val apk = requireNotNull(manager.getPackageArchiveInfo(file.absolutePath, flags))
        require(release.available(PackageInfoCompat.getLongVersionCode(installed), context.packageName))
        require(apk.packageName == installed.packageName && apk.versionName == release.versionName &&
            PackageInfoCompat.getLongVersionCode(apk) == release.versionCode &&
            apk.applicationInfo?.let { it.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE == 0 } == true)
        require(signer(apk).contentEquals(signer(installed)))
    }

    @Suppress("DEPRECATION")
    private fun signer(info: PackageInfo): ByteArray {
        val signatures = if (Build.VERSION.SDK_INT >= 28) info.signingInfo?.apkContentsSigners else info.signatures
        return requireNotNull(signatures?.singleOrNull()).toByteArray()
    }

    suspend fun install(file: File, release: ReleaseMetadata) = withContext(Dispatchers.IO) {
        verify(file, release)
        check(manager.canRequestPackageInstalls())
        val job = currentCoroutineContext()
        // A retry supersedes an abandoned confirmation from a previous attempt.
        val previous = store.getInt("session", -1)
        if (previous >= 0 && installer.getSessionInfo(previous) != null) installer.abandonSession(previous)
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(release.size)
        if (Build.VERSION.SDK_INT >= 31) params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_REQUIRED)
        val id = installer.createSession(params)
        var committed = false
        try {
            installer.openSession(id).use { session ->
                session.openWrite("base.apk", 0, release.size).use { output ->
                    file.inputStream().use { copyVerifiedApk(it, output, release) }
                    session.fsync(output)
                }
                job.ensureActive()
                check(store.edit().putInt("session", id).putInt("installer-status", PackageInstaller.STATUS_PENDING_USER_ACTION)
                    .putLong("attempted-version", release.versionCode).commit())
                val callback = Intent(context, InstallResultReceiver::class.java).setAction(INSTALL_RESULT)
                val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                val pending = PendingIntent.getBroadcast(context, id, callback, flags or PendingIntent.FLAG_UPDATE_CURRENT)
                session.commit(pending.intentSender)
                committed = true
            }
        } finally {
            if (!committed) runCatching { installer.abandonSession(id) }
        }
    }
}

private const val INSTALL_RESULT = "com.datazone.tooth.UPDATE_INSTALL_RESULT"

class InstallResultReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != INSTALL_RESULT) return
        val prefs = UpdateStore(context).preferences
        if (intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1) != prefs.getInt("session", -2)) return
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            val confirmation = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java)
            InstallFeedback.confirmation.value = confirmation
            prefs.edit().putInt("installer-status", if (confirmation != null) status else PackageInstaller.STATUS_FAILURE).apply()
        } else {
            InstallFeedback.confirmation.value = null
            prefs.edit().remove("session").putInt("installer-status", status).apply()
        }
        InstallFeedback.changed()
    }
}
