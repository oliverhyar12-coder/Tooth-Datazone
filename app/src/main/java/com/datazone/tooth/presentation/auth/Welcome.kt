package com.datazone.tooth.presentation.auth

import android.os.SystemClock
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.datazone.tooth.R
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.errors
import com.datazone.tooth.domain.pinError
import com.datazone.tooth.presentation.components.*
import com.datazone.tooth.presentation.theme.BrandMuted
import com.datazone.tooth.presentation.theme.BrandInk
import com.datazone.tooth.presentation.theme.BrandBrown
import com.datazone.tooth.presentation.theme.BrandGold
import kotlinx.coroutines.delay

@Composable
fun Splash() {
    val reveal = remember { Animatable(0f) }
    LaunchedEffect(Unit) { reveal.animateTo(1f, tween(520)) }
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(BrandInk, BrandBrown))), contentAlignment = Alignment.Center) {
        Column(
            Modifier.graphicsLayer {
                alpha = reveal.value
                translationY = (1f - reveal.value) * 18.dp.toPx()
            },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Glyph(R.drawable.tooth, 84.dp, Color.Unspecified)
            Spacer(Modifier.height(16.dp))
            Text("Tooth Data Zone", color = Color.White, style = type.headlineLarge)
        }
        Text(
            "Developed by Data Zone", Modifier.align(Alignment.BottomCenter).padding(34.dp),
            color = BrandMuted, style = type.bodyMedium,
        )
    }
}

@Composable
private fun WelcomePanel(setup: Boolean) {
    Box(Modifier.fillMaxSize().background(Brush.linearGradient(listOf(BrandInk, BrandBrown)))) {
        Canvas(Modifier.fillMaxSize().clipToBounds()) {
            val center = Offset(size.width * 1.12f, size.height * .06f)
            repeat(7) {
                drawCircle(BrandGold.copy(alpha = .10f), size.width * (.40f + it * .055f), center, style = Stroke(1.dp.toPx()))
            }
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(32.dp),
            verticalArrangement = Arrangement.spacedBy(28.dp, Alignment.CenterVertically),
        ) {
            Glyph(R.drawable.tooth, 68.dp, Color.Unspecified)
            Text("Tooth Data Zone", style = type.headlineLarge, color = Color.White)
            Text(
                if (setup) "Set up your private clinic workspace on this device."
                else "Your clinic records stay on this device.",
                style = type.bodyLarge, color = BrandMuted,
            )
            OfflineBadge(onBrandInk = true)
            Text("Developed by Data Zone", style = type.labelMedium, color = BrandMuted)
        }
    }
}

@Composable
fun Welcome(
    gate: Gate,
    busy: Boolean,
    message: String?,
    biometricAvailable: Boolean,
    onSetup: (Clinic, String) -> Unit,
    onLogin: (String) -> Unit,
    biometric: () -> Unit,
    retry: () -> Unit,
    setupBiometric: ((Clinic) -> Unit)? = null,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 820.dp
        Row(Modifier.fillMaxSize()) {
            if (wide) Box(Modifier.weight(.82f)) { WelcomePanel(gate == Gate.Setup) }
            Box(Modifier.weight(1.3f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                Column(
                    Modifier.widthIn(max = 556.dp).fillMaxWidth().verticalScroll(rememberScrollState())
                        .padding(if (wide) 32.dp else 18.dp),
                    verticalArrangement = Arrangement.spacedBy(20.dp),
                ) {
                    if (!wide) {
                        Surface(shape = MaterialTheme.shapes.large, color = BrandInk) {
                            Row(
                                Modifier.fillMaxWidth().padding(20.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) { Brand() }
                        }
                    }
                    Panel(padding = if (wide) 26.dp else 18.dp) {
                        when (gate) {
                            Gate.Setup -> Setup(busy, message, onSetup, setupBiometric.takeIf { biometricAvailable })
                            is Gate.Locked -> Lock(gate, busy, message, biometricAvailable, onLogin, biometric)
                            else -> EmptyState(
                                "Clinic storage unavailable",
                                "Device keys or local files are unavailable. Keep the app installed and contact support.",
                                R.drawable.ic_shield_alert, "Try again", retry,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Setup(busy: Boolean, message: String?, onSetup: (Clinic, String) -> Unit, setupBiometric: ((Clinic) -> Unit)?) {
    var onlyBiometric by remember { mutableStateOf(false) }
    var clinic by remember { mutableStateOf(Clinic()) }
    var pin by remember { mutableStateOf("") }
    var confirm by remember { mutableStateOf("") }
    var tried by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        pin = ""
        confirm = ""
    }
    fun submit() {
        tried = true
        if (busy || clinic.errors().isNotEmpty()) return
        if (onlyBiometric && setupBiometric != null) setupBiometric(clinic)
        else if (pinError(pin, confirm) == null) onSetup(clinic, pin)
    }
    Text("Set up your clinic", style = type.headlineMedium)
    Text("Enter your practice details. All fields are required.", style = type.bodyMedium, color = colors.onSurfaceVariant)
    ClinicInputs(clinic, tried) { clinic = it }
    HorizontalDivider()
    Text("Protect your records", style = type.titleMedium)
    if (setupBiometric != null) Row(verticalAlignment = Alignment.CenterVertically) {
        Text("Use only strong biometrics", Modifier.weight(1f))
        Switch(onlyBiometric, { onlyBiometric = it })
    }
    if (onlyBiometric && setupBiometric != null) {
        Text("Changing enrollment or losing biometric access can lock you out. Create an encrypted backup after setup.")
    } else {
        Text(
            "Choose 6 to 12 digits. Keep your PIN safe. Set up an encrypted backup in Settings.",
            style = type.bodyMedium, color = colors.onSurfaceVariant,
        )
        PinInput("Create PIN", pin, { pin = it })
        PinInput("Confirm PIN", confirm, { confirm = it }, if (tried) pinError(pin, confirm) else null, ::submit)
    }
    if (tried && clinic.errors().isNotEmpty()) ErrorLine("Check the clinic details above.")
    if (message != null) ErrorLine(message)
    PrimaryAction("Create clinic", ::submit, Modifier.fillMaxWidth(), R.drawable.ic_shield_check, busy)
}

@Composable
private fun Lock(
    gate: Gate.Locked, busy: Boolean, message: String?, available: Boolean,
    onLogin: (String) -> Unit, biometric: () -> Unit,
) {
    var pin by remember { mutableStateOf("") }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { pin = "" }
    val seconds by produceState(0L, gate.retryAt) {
        do {
            value = ((gate.retryAt - SystemClock.elapsedRealtime() + 999) / 1000).coerceAtLeast(0L)
            if (value > 0) delay(500)
        } while (value > 0)
    }
    val ready = pin.length >= 6 && seconds == 0L && !busy
    fun submit() {
        if (ready) {
            onLogin(pin)
            pin = ""
        }
    }
    Emblem(R.drawable.ic_lock_keyhole, 52.dp)
    Text("Welcome back", style = type.headlineMedium)
    if (gate.hasPin) {
        Text("Enter your PIN to unlock the clinic.", color = colors.onSurfaceVariant)
        PinInput("Clinic PIN", pin, { pin = it }, done = ::submit)
        if (seconds > 0) {
            ErrorLine("Too many attempts. Try again in $seconds seconds.")
        } else if (message != null) {
            Text(message, color = colors.onSurfaceVariant, style = type.bodyMedium)
        }
        PrimaryAction("Unlock clinic", ::submit, Modifier.fillMaxWidth(), R.drawable.ic_arrow_right, busy, ready)
    } else {
        Text(if (available) "Verify your biometric to unlock this clinic." else "Strong biometric access is unavailable on this device.")
        if (message != null) ErrorLine(message)
    }
    if (gate.biometric && available) {
        TextButton(biometric, Modifier.fillMaxWidth(), enabled = !busy) {
            Glyph(R.drawable.ic_fingerprint)
            Spacer(Modifier.width(8.dp))
            Text("Use biometrics")
        }
    }
}
