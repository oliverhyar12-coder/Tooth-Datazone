package com.datazone.tooth.presentation.settings

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.core.VisitReminders
import com.datazone.tooth.core.util.displayTimestamp
import com.datazone.tooth.data.repository.*
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*
import com.datazone.tooth.presentation.patients.CareDialog
import java.time.LocalDate
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

private class DeviceOptions(context: Context) {
    val visits = VisitReminders(context)
    val copies = BackupSchedule(context)
    var reminders by mutableStateOf(false)
    var status by mutableStateOf(BackupStatus())
    var backupFailed by mutableStateOf(false)
}

private val LocalDeviceOptions = staticCompositionLocalOf<DeviceOptions> { error("Missing clinic session") }

@Composable
internal fun SessionAutomation(content: @Composable () -> Unit) {
    val vm = LocalFinance.current
    val context = LocalContext.current.applicationContext
    val options = remember(vm) { DeviceOptions(context) }
    val today by vm.today.collectAsStateWithLifecycle()
    LaunchedEffect(vm) { options.reminders = options.visits.enabled() }
    LaunchedEffect(vm, today, options.reminders) {
        if (options.reminders) {
            try {
                vm.repo.care.reminders(today).distinctUntilChanged().collect { options.visits.sync(it) }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                vm.notice = "Couldn’t update reminders. Review Settings."
            }
        }
    }
    // A missed run is due immediately on unlock. Locking cancels this job and revokes database access.
    LaunchedEffect(vm) {
        while (isActive) {
            try {
                options.status = options.copies.checkDue(vm.repo.backup)
                options.backupFailed = false
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                options.backupFailed = true
                vm.notice = "Scheduled backup failed. Check storage and Settings."
            }
            delay(15 * 60_000L)
        }
    }
    CompositionLocalProvider(LocalDeviceOptions provides options, content = content)
}

@Composable
internal fun ClinicAutomation() {
    val options = LocalDeviceOptions.current
    val context = LocalContext.current
    val files = LocalDocuments.current
    val vm = LocalFinance.current
    val scope = rememberCoroutineScope()
    var show by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var changing by remember { mutableStateOf(false) }
    fun reminders(enabled: Boolean) {
        scope.launch {
            changing = true
            try {
                if (enabled) {
                    options.visits.sync(vm.repo.care.reminders(LocalDate.now()).first(), enable = true)
                } else options.visits.disable()
                options.reminders = enabled
                message = null
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                message = "Couldn’t update reminders. Check notification access."
            } finally { changing = false }
        }
    }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (allowed) reminders(true) else message = "Allow notifications in Android settings to get reminders."
    }
    GlassCard {
        Text("Appointment reminders", style = type.titleLarge)
        Text("Private alerts about 30 minutes before visits and around 9 AM for recalls. Android may delay alerts. Patient names are hidden.",
            style = type.bodyMedium)
        if (message != null) ErrorLine(checkNotNull(message))
        if (options.reminders && !options.visits.allowed()) ErrorLine("Notifications are blocked by Android.")
        OutlinedButton({
            when {
                options.reminders -> reminders(false)
                Build.VERSION.SDK_INT >= 33 && context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED -> launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
                options.visits.allowed() -> reminders(true)
                else -> message = "Allow notifications in Android settings."
            }
        }, enabled = !changing, modifier = Modifier.heightIn(min = 48.dp)) {
            Text(if (options.reminders) "Disable reminders" else "Enable reminders")
        }
    }
    GlassCard {
        Text("Automatic backups", style = type.titleLarge)
        val status = options.status
        Text(when (status.days) { 1 -> "Daily"; 7 -> "Weekly"; else -> "Off" }, color = colors.primary, style = type.titleMedium)
        Text("Keeps two scheduled copies and the latest pre-update copy on this device. Runs while unlocked and catches up on unlock. Save a copy elsewhere to protect against device loss.", style = type.bodyMedium)
        if (options.backupFailed) ErrorLine("Automatic backup failed. Check storage and configure the schedule again.")
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GlassButton(if (status.days == 0) "Set schedule" else "Change schedule", { show = true })
            if (status.days > 0 || options.backupFailed) TextButton({
                vm.save("Automatic backups stopped") {
                    options.status = options.copies.disable()
                    options.backupFailed = false
                }
            }) { Text("Turn off") }
        }
        status.snapshots.forEach { stamp ->
            TextButton({ files.launch(Transfer(Operation.SNAPSHOT, id = stamp)) }) {
                Text("Save encrypted copy · " + stamp.displayTimestamp())
            }
        }
    }
    if (show) {
        var days by remember { mutableIntStateOf(1) }
        var pass by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        CareDialog("Automatic backups", "Start now", { show = false }, {
            require(pass == repeat) { "Passphrases must match." }
            options.status = options.copies.enable(vm.repo.backup, days, pass)
            options.backupFailed = false
        }) {
            Options(days, listOf(1, 7), { if (it == 1) "Daily" else "Weekly" }, { days = it })
            Text("Use 16–256 characters, at least 8 different characters and no outer spaces. Keep a separate copy of the passphrase. Android Keystore protects the saved passphrase on this device. Previous snapshots keep their original passphrase.")
            GlassTextField("Backup passphrase", pass, { pass = it }, keyboard = KeyboardType.Password)
            GlassTextField("Repeat passphrase", repeat, { repeat = it }, keyboard = KeyboardType.Password)
        }
    }
}

@Composable
internal fun BackupHistory() {
    val backup = LocalFinance.current.repo.backup
    GlassCard {
        Text("Backup history", style = type.titleLarge)
        Live(read = { backup.lastCreated() }) { stamp ->
            Text(stamp?.let { "Last backup saved · ${it.displayTimestamp()}" } ?: "No backup saved on this device")
        }
        Text("This device only. Matching fingerprints identify the same encrypted file. Verify saved copies and test a restore separately.",
            color = colors.onSurfaceVariant, style = type.bodyMedium)
        var limit by remember { mutableIntStateOf(5) }
        Live(limit, read = { backup.history(limit + 1) }) { entries ->
            if (entries.isEmpty()) Text("No backup activity yet. Create an encrypted backup to get started.")
            entries.take(limit).forEach { row ->
                HorizontalDivider()
                val title = BackupAction.entries.firstOrNull { it.name == row.operation }?.label ?: "Backup"
                Text(title, style = type.titleMedium)
                Text(row.recordedAt.displayTimestamp(), style = type.bodyMedium)
                Text("SHA-256 · " + row.digest.take(16) + "…", style = type.labelLarge, color = colors.primary)
            }
            if (entries.size > limit) TextButton({ limit += 5 }) { Text("Earlier backups") }
        }
    }
}
