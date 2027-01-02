package com.datazone.tooth.update

import android.content.Context
import android.content.SharedPreferences
import androidx.work.*
import com.datazone.tooth.BuildConfig
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

internal class UpdateStore(context: Context) {
    val preferences = context.getSharedPreferences("stable-updates", Context.MODE_PRIVATE)
    fun offer(raw: String?) {
        val edit = preferences.edit()
        if (raw == null) edit.remove("release") else edit.putString("release", raw)
        edit.apply()
    }

    fun snooze(release: ReleaseMetadata) {
        preferences.edit().putLong("snoozed-code", release.versionCode)
            .putLong("snoozed-at", System.currentTimeMillis()).apply()
    }

    fun releases() = callbackFlow {
        fun read() {
            val release = preferences.getString("release", null)?.let { raw ->
                runCatching { ReleaseMetadata.parse(raw) }.getOrNull()
            }?.takeIf { it.available(BuildConfig.VERSION_CODE.toLong(), BuildConfig.APPLICATION_ID) }
            val elapsed = System.currentTimeMillis() - preferences.getLong("snoozed-at", 0)
            val snoozed = release?.versionCode == preferences.getLong("snoozed-code", 0) &&
                elapsed in 0 until TimeUnit.HOURS.toMillis(24)
            trySend(release?.takeUnless { snoozed })
        }
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> read() }
        preferences.registerOnSharedPreferenceChangeListener(listener)
        read()
        launch {
            while (isActive) {
                delay(TimeUnit.MINUTES.toMillis(1))
                read()
            }
        }
        awaitClose { preferences.unregisterOnSharedPreferenceChangeListener(listener) }
    }.distinctUntilChanged()
}

class UpdateCheck(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    override suspend fun doWork(): Result {
        val store = UpdateStore(applicationContext)
        return try {
            val raw = UpdateTransport(ReleaseUrls(BuildConfig.UPDATE_FEED)).metadata()
            val release = ReleaseMetadata.parse(raw)
            require(release.packageName == applicationContext.packageName)
            store.offer(raw.takeIf { release.available(BuildConfig.VERSION_CODE.toLong(), applicationContext.packageName) })
            Result.success()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: IOException) {
            if (runAttemptCount < 2) Result.retry() else Result.success()
        } catch (_: Exception) {
            store.offer(null)
            Result.failure()
        }
    }

    companion object {
        fun schedule(context: Context) {
            val requirements = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            val work = WorkManager.getInstance(context)
            work.enqueueUniqueWork("stable-update-launch", ExistingWorkPolicy.KEEP,
                OneTimeWorkRequestBuilder<UpdateCheck>().setConstraints(requirements).build())
            work.enqueueUniquePeriodicWork("stable-update-daily", ExistingPeriodicWorkPolicy.KEEP,
                PeriodicWorkRequestBuilder<UpdateCheck>(24, TimeUnit.HOURS)
                    .setInitialDelay(24, TimeUnit.HOURS).setConstraints(requirements).build())
        }
    }
}
