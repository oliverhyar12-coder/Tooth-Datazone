package com.datazone.tooth.presentation.components

import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import com.datazone.tooth.core.security.isObscured
import com.datazone.tooth.core.security.protectClinicalContent

/** Dialog input bypasses the Activity's touch and idle handlers. */
@Composable
internal fun ProtectClinicalDialog() {
    val view = LocalView.current
    val touch by rememberUpdatedState(LocalTextInteraction.current)
    DisposableEffect(view) {
        view.protectClinicalContent()
        val window = (view.parent as? DialogWindowProvider)?.window
        val original = window?.callback
        if (window != null && original != null) {
            window.decorView.protectClinicalContent()
            val callback = object : Window.Callback by original {
                override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                    if (event.isObscured()) return false
                    if (event.actionMasked == MotionEvent.ACTION_DOWN) touch()
                    return original.dispatchTouchEvent(event)
                }

                override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                    if (event.action == KeyEvent.ACTION_DOWN) touch()
                    return original.dispatchKeyEvent(event)
                }
            }
            window.callback = callback
            onDispose { if (window.callback === callback) window.callback = original }
        } else onDispose {}
    }
}
