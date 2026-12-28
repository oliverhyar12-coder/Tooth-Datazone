package com.datazone.tooth.presentation.settings

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.datazone.tooth.BuildConfig
import com.datazone.tooth.R
import com.datazone.tooth.domain.*
import com.datazone.tooth.presentation.auth.Gate
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.finance.*

@Composable
fun Settings(
    state: Gate.Open,
    available: Boolean,
    busy: Boolean,
    editClinic: () -> Unit,
    changePin: () -> Unit,
    biometric: () -> Unit,
    preferences: (Preferences) -> Unit,
    lock: () -> Unit,
    configurePin: (String, Boolean) -> Unit,
) {
    var pinDialog by remember { mutableStateOf(false) }
    if (pinDialog) {
        var value by remember { mutableStateOf("") }
        var repeat by remember { mutableStateOf("") }
        var error by remember { mutableStateOf<String?>(null) }
        val remove = state.hasPin
        GlassDialog(if (remove) "Remove PIN?" else "Set clinic PIN", { pinDialog = false },
            if (remove) "Remove PIN" else "Set PIN", busy, error, confirm = {
                error = if (remove) {
                    if (value.length < 6) "Enter your current PIN." else null
                } else pinError(value, repeat)
                if (error == null) {
                    pinDialog = false
                    configurePin(value, remove)
                }
            }) {
            if (remove) Text("Enter your PIN, then verify biometrics. Biometrics will be the only way to unlock. Changing enrollment may permanently block access. Keep an encrypted backup.")
            PinInput(if (remove) "Current PIN" else "New PIN", value, { value = it })
            if (!remove) PinInput("Confirm PIN", repeat, { repeat = it })
        }
    }
    val profile = state.clinic
    val prefs = state.preferences
    ScrollPage {
        GlassTopBar("Settings", "Manage this clinic and device")
        Split({
            Column(verticalArrangement = Arrangement.spacedBy(Glass.gap)) {
                Panel {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Clinic information", Modifier.weight(1f), style = type.titleLarge)
                        TextButton(editClinic) {
                            Glyph(R.drawable.ic_pencil, 18.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Edit")
                        }
                    }
                    Paired(
                        { LabeledValue("Clinic name", profile.name, R.drawable.ic_building_2) },
                        { LabeledValue("Dentist", profile.dentist, R.drawable.ic_user_round) },
                    )
                    LabeledValue("Phone", profile.phone, R.drawable.ic_phone)
                    LabeledValue("Address", profile.address, R.drawable.ic_map_pin)
                }
                Panel {
                    Text("Appearance", style = type.titleLarge)
                    Text("Clinic theme", color = colors.onSurfaceVariant, style = type.bodyMedium)
                    Options(
                        prefs.theme, ThemeMode.entries, ThemeMode::label,
                        { preferences(prefs.copy(theme = it)) },
                        icon = when (prefs.theme) {
                            ThemeMode.SYSTEM -> R.drawable.ic_monitor_smartphone
                            ThemeMode.LIGHT -> R.drawable.ic_sun
                            ThemeMode.DARK -> R.drawable.ic_moon
                        },
                    )
                }
            }
        }, {
            Panel {
                Text("Security", style = type.titleLarge)
                Text(
                    "The clinic locks when you leave the app or after this much inactivity.",
                    style = type.bodyMedium, color = colors.onSurfaceVariant,
                )
                Options(
                    prefs.timeoutMinutes, Preferences.timeouts, { if (it == 1) "1 minute" else "$it minutes" },
                    { preferences(prefs.copy(timeoutMinutes = it)) }, icon = R.drawable.ic_timer,
                )
                HorizontalDivider()
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Glyph(R.drawable.ic_fingerprint, tint = colors.primary)
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Biometric unlock", style = type.titleMedium)
                        Text(
                            if (available) "Any strong biometric enrolled on this device can unlock the clinic."
                            else "A supported, enrolled strong biometric is required.",
                            style = type.bodySmall, color = colors.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = state.biometric, onCheckedChange = { biometric() },
                        enabled = !busy && state.hasPin && (state.biometric || available),
                        modifier = Modifier.semantics { contentDescription = "Biometric unlock" },
                    )
                }
                HorizontalDivider()
                if (state.biometric && (available || !state.hasPin)) {
                    TextButton({ pinDialog = true }, Modifier.fillMaxWidth()) {
                        Text(if (state.hasPin) "Remove PIN" else "Set clinic PIN")
                    }
                }
                if (state.hasPin) TextButton(changePin, Modifier.fillMaxWidth()) {
                    Glyph(R.drawable.ic_key_round)
                    Spacer(Modifier.width(12.dp))
                    Text("Change PIN", Modifier.weight(1f))
                    Glyph(R.drawable.ic_chevron_right)
                }
                OutlinedButton(lock, Modifier.fillMaxWidth().heightIn(min = 50.dp), shape = MaterialTheme.shapes.medium) {
                    Glyph(R.drawable.ic_lock_keyhole)
                    Spacer(Modifier.width(8.dp))
                    Text("Lock clinic")
                }
            }
        })
        GlassCard {
            Text("Finance and recovery", style = type.titleLarge)
            Text("Display currency", style = type.labelLarge)
            Live(read = { state.finance.currency }) { currency -> CurrencyPicker(currency) }
            HorizontalDivider()
            Text("Choose a private local file. Unlock again after returning from the file picker.", style = type.bodyMedium)
            val files = LocalDocuments.current
            GlassButton("Create encrypted backup", { files.launch(Transfer(Operation.BACKUP)) },
                icon = R.drawable.ic_download)
            TextButton({ files.launch(Transfer(Operation.VERIFY)) }, Modifier.heightIn(min = 48.dp)) {
                Glyph(R.drawable.ic_shield_alert)
                Spacer(Modifier.width(8.dp))
                Text("Verify backup")
            }
            TextButton({ files.launch(Transfer(Operation.RESTORE)) }) {
                Glyph(R.drawable.ic_upload)
                Spacer(Modifier.width(8.dp))
                Text("Restore backup")
            }
        }
        ClinicAutomation()
        BackupHistory()
        Panel {
            Text("About Tooth Data Zone", style = type.titleLarge)
            Text("Developed by Data Zone   ·   Version ${BuildConfig.VERSION_NAME}", style = type.bodyMedium)
            Text(
                "All records are encrypted on this device. There is no cloud copy. Clearing app data, uninstalling or losing this device can permanently erase access.",
                style = type.bodyMedium, color = colors.onSurfaceVariant,
            )
        }
    }
}

@Composable
fun EditClinic(profile: Clinic, busy: Boolean, back: () -> Unit, update: (Clinic) -> Unit) {
    var clinic by remember { mutableStateOf(profile) }
    var tried by remember { mutableStateOf(false) }
    ScrollPage(limit = 680.dp) {
        GlassTopBar("Edit clinic", back = back)
        Panel {
            ClinicInputs(clinic, tried) { clinic = it }
            PrimaryAction("Save changes", {
                tried = true
                if (clinic.errors().isEmpty()) update(clinic)
            }, Modifier.fillMaxWidth(), R.drawable.ic_check, busy)
        }
    }
}

@Composable
fun ChangePin(busy: Boolean, back: () -> Unit, update: (String, String) -> Unit) {
    var current by remember { mutableStateOf("") }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    val error = when {
        current.length < 6 -> "Enter your current PIN."
        current == pin -> "Choose a different PIN."
        else -> pinError(pin, confirm)
    }
    fun submit() {
        tried = true
        if (error == null && !busy) update(current, pin)
    }
    ScrollPage(limit = 620.dp) {
        GlassTopBar("Change PIN", back = back)
        Panel {
            Text(
                "Choose 6 to 12 digits. Changing your PIN locks the clinic and turns off biometric unlock until you enable it again.",
                style = type.bodyMedium, color = colors.onSurfaceVariant,
            )
            PinInput("Current PIN", current, { current = it })
            PinInput("New PIN", pin, { pin = it })
            PinInput("Confirm new PIN", confirm, { confirm = it }, if (tried) error else null, ::submit)
            PrimaryAction("Change PIN", ::submit, Modifier.fillMaxWidth(), R.drawable.ic_key_round, busy)
        }
    }
}
