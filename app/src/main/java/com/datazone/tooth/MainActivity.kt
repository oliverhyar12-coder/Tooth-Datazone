package com.datazone.tooth

import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.LocalSaveableStateRegistry
import androidx.compose.ui.Modifier
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.datazone.tooth.domain.ThemeMode
import com.datazone.tooth.presentation.auth.*
import com.datazone.tooth.presentation.components.LocalTextInteraction
import com.datazone.tooth.presentation.components.colors
import com.datazone.tooth.presentation.components.PremiumBackground
import com.datazone.tooth.presentation.navigation.Workspace
import com.datazone.tooth.presentation.finance.DocumentHost
import com.datazone.tooth.presentation.theme.BrandInk
import com.datazone.tooth.presentation.theme.ToothTheme
import dagger.hilt.android.AndroidEntryPoint
import javax.crypto.Cipher
import kotlinx.coroutines.delay

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val session by viewModels<SessionViewModel>()
    private lateinit var prompt: BiometricPrompt
    private var available by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        window.decorView.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
        if (Build.VERSION.SDK_INT >= 30) {
            window.decorView.importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
        }
        if (Build.VERSION.SDK_INT >= 33) setRecentsScreenshotEnabled(false)
        prompt = BiometricPrompt(this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    session.biometricFinished(result.cryptoObject?.cipher)
                }
                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    session.biometricFinished(null)
                }
            },
        )
        setContent {
            // Do not serialize medical forms, search text or PINs into activity state.
            CompositionLocalProvider(
                LocalSaveableStateRegistry provides null,
                LocalTextInteraction provides session::touch,
            ) {
                DocumentHost(session::lock) { ToothApp(session, available, { session.requestBiometric(::showPrompt) }, savedInstanceState == null) { session.requestSetup(it, ::showPrompt) } }
            }
        }
    }

    private fun showPrompt(cipher: Cipher, enroll: Boolean) {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(if (enroll) "Enable biometric unlock" else "Unlock Tooth Data Zone")
            .setAllowedAuthenticators(BIOMETRIC_STRONG)
            .setNegativeButtonText("Cancel")
            .build()
        prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
    }

    override fun onResume() {
        super.onResume()
        available = BiometricManager.from(this).canAuthenticate(BIOMETRIC_STRONG) == BiometricManager.BIOMETRIC_SUCCESS
    }

    // Ignore obscured gestures before they can authorize a sensitive action.
    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        val mask = MotionEvent.FLAG_WINDOW_IS_OBSCURED or
            if (Build.VERSION.SDK_INT >= 29) MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED else 0
        if (event.flags and mask != 0) return false
        return super.dispatchTouchEvent(event)
    }

    override fun onUserInteraction() {
        super.onUserInteraction()
        session.touch()
    }

    override fun onStop() {
        if (!isChangingConfigurations) {
            prompt.cancelAuthentication()
            session.lock()
        }
        super.onStop()
    }
}

@Composable
fun ToothApp(session: SessionViewModel, available: Boolean, biometric: () -> Unit, animate: Boolean = true, setupBiometric: ((com.datazone.tooth.domain.Clinic) -> Unit)? = null) {
    val gate by session.gate.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val message by session.message.collectAsStateWithLifecycle()
    var splash by remember { mutableStateOf(animate) }
    LaunchedEffect(Unit) {
        if (splash && android.animation.ValueAnimator.areAnimatorsEnabled()) delay(220)
        splash = false
    }
    val open = gate as? Gate.Open
    ToothTheme(open?.preferences?.theme ?: ThemeMode.SYSTEM) {
        Surface(
            Modifier.fillMaxSize().background(BrandInk).safeDrawingPadding().imePadding(),
            color = colors.background,
        ) {
            when {
                splash || gate == Gate.Starting -> Splash()
                open != null -> Workspace(open, session, busy, message, available, biometric)
                else -> PremiumBackground { Welcome(
                    gate, busy, message, available, session::setup, session::login, biometric, session::refresh, setupBiometric,
                ) }
            }
        }
    }
}
