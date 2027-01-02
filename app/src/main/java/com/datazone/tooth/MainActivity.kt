package com.datazone.tooth

import android.os.Build
import android.os.Bundle
import android.view.MotionEvent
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
import com.datazone.tooth.core.security.isObscured
import com.datazone.tooth.core.security.protectClinicalContent
import com.datazone.tooth.domain.ThemeMode
import com.datazone.tooth.presentation.auth.*
import com.datazone.tooth.presentation.components.LocalTextInteraction
import com.datazone.tooth.presentation.components.colors
import com.datazone.tooth.presentation.components.PremiumBackground
import com.datazone.tooth.presentation.navigation.Workspace
import com.datazone.tooth.presentation.finance.DocumentHost
import com.datazone.tooth.presentation.theme.BrandInk
import com.datazone.tooth.presentation.theme.ToothTheme
import com.datazone.tooth.update.UpdateEntry
import com.datazone.tooth.update.scheduleUpdates
import dagger.hilt.android.AndroidEntryPoint
import javax.crypto.Cipher

@AndroidEntryPoint
class MainActivity : FragmentActivity() {
    private val session by viewModels<SessionViewModel>()
    private lateinit var prompt: BiometricPrompt
    private var available by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        super.onCreate(savedInstanceState)
        scheduleUpdates(this)
        val bars = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        enableEdgeToEdge(statusBarStyle = bars, navigationBarStyle = bars)
        window.decorView.protectClinicalContent()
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
                DocumentHost(session::lock) { ToothApp(session, available, ::showPrompt) }
                UpdateEntry(this@MainActivity, session)
            }
        }
    }

    private fun showPrompt(cipher: Cipher, purpose: BiometricPurpose) {
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(purpose.title)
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
        if (event.isObscured()) return false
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
fun ToothApp(session: SessionViewModel, available: Boolean, showPrompt: (Cipher, BiometricPurpose) -> Unit) {
    val gate by session.gate.collectAsStateWithLifecycle()
    val busy by session.busy.collectAsStateWithLifecycle()
    val message by session.message.collectAsStateWithLifecycle()
    val open = gate as? Gate.Open
    ToothTheme(open?.preferences?.theme ?: ThemeMode.SYSTEM) {
        Surface(
            Modifier.fillMaxSize().background(BrandInk).safeDrawingPadding().imePadding(),
            color = colors.background,
        ) {
            when {
                gate == Gate.Starting -> Splash()
                open != null -> Workspace(open, session, busy, message, available) { session.requestBiometric(showPrompt, it) }
                else -> PremiumBackground { Welcome(
                    gate, busy, message, available, session::setup, session::login,
                    { session.requestBiometric(showPrompt) }, session::refresh, { session.requestSetup(it, showPrompt) },
                ) }
            }
        }
    }
}
