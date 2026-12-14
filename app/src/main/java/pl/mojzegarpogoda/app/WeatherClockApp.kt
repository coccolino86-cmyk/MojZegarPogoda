package pl.mojzegarpogoda.app

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import pl.mojzegarpogoda.app.worker.WeatherSyncWorker
import java.util.concurrent.TimeUnit

class WeatherClockApp : Application() {
    override fun onCreate() {
        super.onCreate()
        schedulePeriodicWeatherSync()
    }

    private fun schedulePeriodicWeatherSync() {
        val workRequest = PeriodicWorkRequestBuilder<WeatherSyncWorker>(
            30, TimeUnit.MINUTES
        ).build()

        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "PeriodicWeatherSync",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
    }
}
