package com.datazone.tooth.presentation.auth

import android.os.SystemClock
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.datazone.tooth.core.security.PinRejected
import com.datazone.tooth.data.repository.ClinicSession
import com.datazone.tooth.data.repository.SessionGateway
import com.datazone.tooth.domain.Clinic
import com.datazone.tooth.domain.IdleTimer
import com.datazone.tooth.domain.PatientRepository
import com.datazone.tooth.domain.chart.DentalRepository
import com.datazone.tooth.domain.Preferences
import com.datazone.tooth.domain.SortPreference
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.crypto.Cipher
import javax.inject.Inject
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed interface Gate {
    data object Starting : Gate
    data object Setup : Gate
    data object Unavailable : Gate
    data class Locked(val biometric: Boolean, val retryAt: Long) : Gate
    data class Open(
        val patients: PatientRepository,
        val clinic: Clinic,
        val preferences: Preferences,
        val biometric: Boolean,
        val dental: DentalRepository,
        val finance: com.datazone.tooth.data.repository.FinanceRepository,
    ) : Gate
}

@HiltViewModel
class SessionViewModel @Inject constructor(
    private val gateway: SessionGateway,
    val sortPreference: SortPreference,
) : ViewModel() {
    private val _gate = MutableStateFlow<Gate>(Gate.Starting)
    val gate = _gate.asStateFlow()
    private val _busy = MutableStateFlow(false)
    val busy = _busy.asStateFlow()
    private val _message = MutableStateFlow<String?>(null)
    val message = _message.asStateFlow()

    private var session: ClinicSession? = null
    private var idle = IdleTimer(0)
    private var timer: Job? = null
    private var observer: Job? = null
    private var generation = 0
    private var prompt: Cipher? = null

    init { refresh() }

    fun refresh() = action {
        _gate.value = withContext(Dispatchers.IO) { lockedState() }
    }

    private fun lockedState(): Gate {
        val status = gateway.status() ?: return Gate.Setup
        return Gate.Locked(status.biometric, SystemClock.elapsedRealtime() + status.delayMillis)
    }

    fun dismissMessage() { _message.value = null }

    fun setup(clinic: Clinic, pin: String) = authenticate { gateway.setup(clinic, pin) }
    fun login(pin: String) = authenticate { gateway.login(pin) }

    private fun authenticate(open: suspend () -> ClinicSession) = action {
        if (session != null) return@action
        val started = generation
        var acquired: ClinicSession? = null
        try {
            val biometric = withContext(NonCancellable + Dispatchers.IO) {
                acquired = open()
                gateway.status()?.biometric == true
            }
            if (started != generation || !viewModelScope.isActive) {
                _gate.value = withContext(Dispatchers.IO) { lockedState() }
                return@action
            }
            val live = checkNotNull(acquired)
            session = live
            acquired = null
            idle = IdleTimer(SystemClock.elapsedRealtime())
            observer = viewModelScope.launch {
                try {
                    live.clinic.observeClinic().combine(live.clinic.observePreferences()) { clinic, prefs ->
                        clinic to prefs
                    }.collect { (clinic, prefs) ->
                        if (session !== live) return@collect
                        val enabled = (_gate.value as? Gate.Open)?.biometric ?: biometric
                        _gate.value = Gate.Open(live.patients, clinic, prefs, enabled, live.dental, live.finance)
                        scheduleLock(prefs)
                    }
                } catch (cancel: CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    lock()
                    _message.value = "Unable to read clinic settings. Unlock to retry."
                }
            }
        } finally {
            acquired?.let { release(it) }
        }
    }

    private fun scheduleLock(prefs: Preferences) {
        timer?.cancel()
        timer = viewModelScope.launch {
            while (isActive) {
                val left = idle.remaining(SystemClock.elapsedRealtime(), prefs.timeoutMinutes)
                if (left == 0L) {
                    lock()
                    break
                }
                delay(left)
            }
        }
    }

    fun touch() {
        val open = _gate.value as? Gate.Open ?: return
        if (!idle.touch(SystemClock.elapsedRealtime(), open.preferences.timeoutMinutes)) lock()
    }

    fun lock() {
        generation++
        prompt = null
        timer?.cancel()
        observer?.cancel()
        val live = session ?: return
        session = null
        _gate.value = Gate.Locked((_gate.value as? Gate.Open)?.biometric == true, 0)
        _message.value = null
        release(live)
        if (!_busy.value) refresh()
    }

    // Close independently of a cancelled Activity/ViewModel scope.
    private fun release(live: ClinicSession) {
        CoroutineScope(Dispatchers.IO).launch { runCatching { live.close() } }
    }

    fun updateClinic(profile: Clinic, saved: () -> Unit) = action {
        val live = session ?: return@action
        live.clinic.updateClinic(profile)
        if (session === live) saved()
    }

    fun updatePreferences(preferences: Preferences) = action {
        session?.clinic?.updatePreferences(preferences)
    }

    fun changePin(old: String, new: String) = action {
        if (session == null) return@action
        withContext(Dispatchers.IO) { gateway.vault.changePin(old, new) }
        setBiometric(false)
        lock()
        _message.value = "PIN changed. Unlock with your new PIN."
    }

    fun requestBiometric(show: (Cipher, Boolean) -> Unit) = action {
        val token = generation
        val enroll = session != null
        val cipher = try {
            withContext(Dispatchers.IO) { gateway.vault.prepareBiometric(enroll) }
        } catch (_: Exception) {
            _message.value = "Biometrics unavailable. Use your PIN and check device enrollment."
            return@action
        }
        if (generation == token) {
            prompt = cipher
            show(cipher, enroll)
        }
    }

    fun biometricFinished(cipher: Cipher?) {
        val expected = prompt ?: return
        prompt = null
        if (cipher !== expected) {
            _message.value = "Biometric verification cancelled. Your PIN is still available."
            return
        }
        val live = session
        if (live == null) {
            authenticate { gateway.login(cipher) }
        } else {
            action {
                withContext(Dispatchers.IO) { live.enableBiometric(gateway.vault, cipher) }
                setBiometric(true)
            }
        }
    }

    fun disableBiometric() = action {
        if (session == null) return@action
        withContext(Dispatchers.IO) { gateway.vault.disableBiometric() }
        setBiometric(false)
    }

    private fun setBiometric(enabled: Boolean) {
        val open = _gate.value as? Gate.Open ?: return
        _gate.value = open.copy(biometric = enabled)
    }

    private fun action(block: suspend () -> Unit) {
        if (_busy.value) return
        _busy.value = true
        dismissMessage()
        viewModelScope.launch {
            try {
                block()
            } catch (e: PinRejected) {
                if (e.remainingMillis > 0) lock()
                val locked = _gate.value as? Gate.Locked
                if (locked != null) {
                    _gate.value = locked.copy(retryAt = SystemClock.elapsedRealtime() + e.remainingMillis)
                }
                _message.value = "Incorrect PIN. Please try again."
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                failed()
            } catch (_: LinkageError) {
                failed()
            } finally {
                _busy.value = false
            }
        }
    }

    private suspend fun failed() {
        if (session == null) {
            _gate.value = withContext(Dispatchers.IO) {
                runCatching { lockedState() }.getOrDefault(Gate.Unavailable)
            }
        }
        _message.value = "Couldn’t complete this operation. Check device storage and try again."
    }

    override fun onCleared() {
        generation++
        session?.let(::release)
        session = null
    }
}
