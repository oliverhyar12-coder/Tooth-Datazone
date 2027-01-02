package com.datazone.tooth.update

import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.provider.Settings
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.*
import androidx.compose.ui.text.input.KeyboardType
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.datazone.tooth.BuildConfig
import com.datazone.tooth.core.security.strongPassphrase
import com.datazone.tooth.data.repository.BackupSchedule
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.auth.SessionViewModel
import com.datazone.tooth.presentation.components.GlassDialog
import com.datazone.tooth.presentation.components.GlassTextField
import com.datazone.tooth.presentation.components.type
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

internal fun scheduleUpdates(activity: FragmentActivity) {
    // Enqueue only. WorkManager handles network constraints and retries outside the clinic session.
    runCatching { UpdateCheck.schedule(activity.applicationContext) }
}

@Composable
internal fun UpdateEntry(activity: FragmentActivity, session: SessionViewModel) {
    val context = activity.applicationContext
    val store = remember(context) { UpdateStore(context) }
    val releases = remember(store) { store.releases() }
    val release by releases.collectAsStateWithLifecycle(null)
    val gate by session.gate.collectAsStateWithLifecycle()
    val open = gate as? Gate.Open
    LaunchedEffect(activity) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            InstallFeedback.confirmation.collect { request ->
                if (request != null && InstallFeedback.confirmation.compareAndSet(request, null)) {
                    session.lock()
                    try {
                        activity.startActivity(request)
                    } catch (_: Exception) {
                        store.preferences.edit().putInt("installer-status", PackageInstaller.STATUS_FAILURE).apply()
                        InstallFeedback.changed()
                    }
                }
            }
        }
    }
    val candidate = release
    if (candidate != null && open != null) key(candidate.versionCode, candidate.sha256) {
        UpdateDialog(activity, store, candidate, open)
    }
}

@Composable
private fun UpdateDialog(activity: FragmentActivity, store: UpdateStore, release: ReleaseMetadata, open: Gate.Open) {
    val context = activity.applicationContext
    val scope = rememberCoroutineScope()
    val revision by InstallFeedback.revision.collectAsStateWithLifecycle()
    val status = remember(revision, release) {
        store.preferences.takeIf { it.getLong("attempted-version", 0L) == release.versionCode }
            ?.getInt("installer-status", PackageInstaller.STATUS_FAILURE)
    }
    var allowed by remember { mutableStateOf(activity.packageManager.canRequestPackageInstalls()) }
    LaunchedEffect(activity) {
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            allowed = activity.packageManager.canRequestPackageInstalls()
        }
    }
    var phase by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableFloatStateOf(0f) }
    var passphrase by remember { mutableStateOf("") }
    var repeated by remember { mutableStateOf("") }
    var submitted by remember { mutableStateOf(false) }
    var operation by remember { mutableStateOf<Job?>(null) }
    LaunchedEffect(status, revision) {
        if (status != null && status != PackageInstaller.STATUS_PENDING_USER_ACTION &&
            status != PackageInstaller.STATUS_SUCCESS) submitted = false
    }
    GlassDialog("Tooth Data Zone ${release.versionName}", { store.snooze(release) },
        action = if (allowed) "Back up and install" else "Allow installation",
        busy = phase != null || submitted, error = error, dismissLabel = "Remind me later", confirm = {
            if (!allowed) {
                try {
                    activity.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                        Uri.fromParts("package", activity.packageName, null)))
                } catch (_: Exception) {
                    error = "Allow installs from Tooth Data Zone in Android Settings."
                }
            } else if (!strongPassphrase(passphrase) || passphrase != repeated) {
                error = "Enter matching recovery passphrases with 16–256 characters and at least 8 different characters."
            } else if (phase == null && !submitted) {
                phase = "Downloading"
                error = null
                val phrase = passphrase
                passphrase = ""
                repeated = ""
                operation = scope.launch {
                    var file: File? = null
                    try {
                        val download = withContext(Dispatchers.IO) {
                            context.cacheDir.listFiles()?.filter { it.name.startsWith("tdz-update-") &&
                                System.currentTimeMillis() - it.lastModified() > 3_600_000 }?.forEach { it.delete() }
                            File.createTempFile("tdz-update-", ".apk", context.cacheDir).also { file = it }
                        }
                        val installer = ApkInstaller(context)
                        UpdateTransport(ReleaseUrls(BuildConfig.UPDATE_FEED)).download(release, download) { progress = it }
                        phase = "Verifying download"
                        withContext(Dispatchers.IO) { installer.verify(download, release) }
                        phase = "Creating encrypted recovery copy"
                        BackupSchedule(context).beforeUpdate(open.finance.backup, phrase)
                        phase = "Opening Android installer"
                        installer.install(download, release)
                        submitted = true
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (_: Exception) {
                        error = when (phase) {
                            "Creating encrypted recovery copy" -> "The backup couldn’t be verified. Check storage and try again."
                            "Opening Android installer" -> "Android couldn’t start the update. Check installation permission and try again."
                            else -> "The download couldn’t be verified. Check your connection and try again."
                        }
                    } finally {
                        file?.delete()
                        phase = null
                    }
                }
            }
        }) {
        Text("Installed ${BuildConfig.VERSION_NAME} · Stable build ${release.versionCode}", style = type.titleMedium)
        if (release.changelog.isNotBlank()) Text(release.changelog)
        if (phase == "Downloading") LinearProgressIndicator(progress = { progress })
        phase?.let { Text(it) }
        if (phase == "Downloading" || phase == "Verifying download") {
            TextButton({ operation?.cancel() }) { Text("Cancel download") }
        }
        if (submitted && phase == null) Text("Confirm the update in Android’s installer.")
        if (!submitted && status != null && status != PackageInstaller.STATUS_SUCCESS) {
            Text(if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) "A previous attempt needs confirmation. You can start again."
                else "Android did not complete the previous installation. You can try again.")
        }
        if (phase == null && !submitted) {
            if (allowed) {
                Text("Choose a recovery passphrase and keep it separately. The encrypted copy is available in Settings.")
                GlassTextField("Recovery passphrase", passphrase, { passphrase = it.take(256) }, keyboard = KeyboardType.Password)
                GlassTextField("Repeat passphrase", repeated, { repeated = it.take(256) }, keyboard = KeyboardType.Password)
            } else Text("Android requires permission to install updates from Tooth Data Zone. The clinic will lock while Settings opens.")
        }
    }
}
