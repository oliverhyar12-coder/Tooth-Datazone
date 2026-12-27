package com.datazone.tooth

import android.content.ComponentName
import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.test.core.app.ApplicationProvider
import org.robolectric.Shadows.shadowOf

/** Register the empty host only in Robolectric, before ActivityScenario starts. */
internal fun composeHostRule() = ApplicationProvider.getApplicationContext<Context>().let { context ->
    shadowOf(context.packageManager).addActivityIfNotPresent(ComponentName(context, ComponentActivity::class.java))
    createAndroidComposeRule<ComponentActivity>()
}
