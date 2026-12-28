package com.datazone.tooth.core.security

import android.os.Build
import android.view.MotionEvent
import android.view.View

internal fun View.protectClinicalContent() {
    filterTouchesWhenObscured = true
    importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
    if (Build.VERSION.SDK_INT >= 30) {
        importantForContentCapture = View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
    }
}

internal fun MotionEvent.isObscured(): Boolean {
    val mask = MotionEvent.FLAG_WINDOW_IS_OBSCURED or
        if (Build.VERSION.SDK_INT >= 29) MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED else 0
    return flags and mask != 0
}
