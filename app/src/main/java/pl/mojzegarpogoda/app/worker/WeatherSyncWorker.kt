package pl.mojzegarpogoda.app.worker

import android.content.Context
import androidx.glance.appwidget.updateAll
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import pl.mojzegarpogoda.app.data.WeatherRepository
import pl.mojzegarpogoda.app.widget.TransparentWeatherWidget

class WeatherSyncWorker(
    private val appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result {
        return try {
            WeatherRepository(appContext).fetchAndCacheWeather()
            TransparentWeatherWidget().updateAll(appContext)
            Result.success()
        } catch (_: Exception) {
            Result.retry()
        }
    }
}
