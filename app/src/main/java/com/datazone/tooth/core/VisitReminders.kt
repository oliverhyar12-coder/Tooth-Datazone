package com.datazone.tooth.core

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.os.Build
import com.datazone.tooth.MainActivity
import com.datazone.tooth.R
import com.datazone.tooth.core.security.PrivateState
import com.datazone.tooth.data.database.VisitTime
import com.datazone.tooth.domain.reminderAt
import java.time.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** The alarm has no patient identifier or clinical payload. Only local times survive a session lock. */
class VisitReminders(private val context: Context) {
    private val times = PrivateState(context, "tdz-visit-times-v1")
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)
    private fun trigger() = PendingIntent.getBroadcast(context, 8,
        Intent(context, ReminderReceiver::class.java).setAction(ACTION), PendingIntent.FLAG_IMMUTABLE)

    fun allowed() = (Build.VERSION.SDK_INT < 33 ||
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) &&
        notifications.areNotificationsEnabled() &&
        notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    suspend fun enabled() = withContext(Dispatchers.IO) { mutex.withLock { times.exists() } }

    suspend fun disable() = withContext(Dispatchers.IO) {
        mutex.withLock {
            times.clear()
            alarms.cancel(trigger())
            notifications.cancel(8)
        }
    }

    suspend fun sync(visits: List<VisitTime>, enable: Boolean = false) = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (!enable && !times.exists()) return@withLock
            val previous = if (enable) emptyMap() else read()
            val fresh = visits.map { LocalDate.parse(it.date).atStartOfDay().plusMinutes(it.start.toLong()) }
                .associateWith { previous[it] ?: false }
            schedule(fresh, deliver = false)
        }
    }

    private fun read() = times.read().orEmpty().lineSequence().filter { it.isNotBlank() }.associate {
        LocalDateTime.parse(it.substringBefore(' ')) to it.endsWith(" 1")
    }

    suspend fun receive() = mutex.withLock {
        if (times.exists()) schedule(read(), deliver = true)
    }

    private fun schedule(visits: Map<LocalDateTime, Boolean>, deliver: Boolean) {
        val now = LocalDateTime.now()
        val future = visits.filterKeys { it > now }.toMutableMap()
        if (deliver && allowed()) {
            val due = future.filter { (date, sent) -> !sent && reminderAt(date, now) == now }
            if (due.isNotEmpty() && notifyClinic()) due.keys.forEach { future[it] = true }
        }
        times.save(future.entries.joinToString("\n") { (time, sent) -> "$time " + if (sent) "1" else "0" })
        val next = future.filterValues { !it }.keys.minOrNull()
        if (next == null || !allowed()) alarms.cancel(trigger())
        else {
            val at = checkNotNull(reminderAt(next, now)).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, trigger())
        }
    }

    private fun notifyClinic(): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) return false
        notifications.createNotificationChannel(NotificationChannel(CHANNEL, "Clinic reminders", NotificationManager.IMPORTANCE_DEFAULT))
        val open = PendingIntent.getActivity(context, 9, Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE)
        notifications.notify(8, Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_calendar_days).setContentTitle("Tooth Data Zone")
            .setContentText("An appointment is coming up. Open the clinic schedule.")
            .setVisibility(Notification.VISIBILITY_SECRET).setLocalOnly(true).setAutoCancel(true)
            .setContentIntent(open).build())
        return true
    }

    companion object {
        const val ACTION = "com.datazone.tooth.VISIT_REMINDER"
        private const val CHANNEL = "clinic.visits"
        private val mutex = Mutex()
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action !in setOf(VisitReminders.ACTION, Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_TIME_CHANGED,
                Intent.ACTION_TIMEZONE_CHANGED, Intent.ACTION_MY_PACKAGE_REPLACED)) return
        val result = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                VisitReminders(context.applicationContext).receive()
            } catch (_: Exception) {
                // An unavailable vault must not expose patient information or prevent the next unlock.
            } finally {
                result.finish()
            }
        }
    }
}
