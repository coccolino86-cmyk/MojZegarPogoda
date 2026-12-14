package pl.mojzegarpogoda.app.data

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.Location
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import pl.mojzegarpogoda.app.util.WeatherMapper
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToInt

class WeatherRepository(private val context: Context) {

    private val settingsRepo = SettingsRepository(context)

    @SuppressLint("MissingPermission")
    suspend fun fetchAndCacheWeather(): WeatherState = withContext(Dispatchers.IO) {
        val (lat, lon) = resolveCoordinates()
        val city = resolveCityName(lat, lon)

        val weatherUrl = "https://api.open-meteo.com/v1/forecast" +
                "?latitude=$lat&longitude=$lon" +
                "&current=temperature_2m,relative_humidity_2m,apparent_temperature,is_day,weather_code,cloud_cover,surface_pressure,wind_speed_10m,wind_direction_10m" +
                "&hourly=temperature_2m,precipitation_probability,weather_code,surface_pressure" +
                "&daily=weather_code,temperature_2m_max,temperature_2m_min,sunrise,sunset,uv_index_max,precipitation_sum,precipitation_probability_max" +
                "&timezone=auto&forecast_days=7"

        val aqiUrl = "https://air-quality-api.open-meteo.com/v1/air-quality" +
                "?latitude=$lat&longitude=$lon" +
                "&current=european_aqi"

        val weatherJsonStr = httpGet(weatherUrl)
        val aqiJsonStr = try { httpGet(aqiUrl) } catch (_: Exception) { null }

        if (weatherJsonStr == null) {
            return@withContext settingsRepo.getCachedWeather()
        }

        val root = JSONObject(weatherJsonStr)
        val current = root.getJSONObject("current")
        val daily = root.getJSONObject("daily")
        val hourly = root.getJSONObject("hourly")

        val temp = current.optDouble("temperature_2m", 0.0).roundToInt()
        val apparent = current.optDouble("apparent_temperature", 0.0).roundToInt()
        val code = current.optInt("weather_code", 0)
        val isDay = current.optInt("is_day", 1) == 1
        val pressure = current.optDouble("surface_pressure", 1013.0).roundToInt()
        val humidity = current.optInt("relative_humidity_2m", 50)
        val wind = current.optDouble("wind_speed_10m", 0.0).roundToInt()
        val windDir = current.optInt("wind_direction_10m", 0)
        val clouds = current.optInt("cloud_cover", 0)

        // Daily parsing
        val datesArr = daily.getJSONArray("time")
        val dCodes = daily.getJSONArray("weather_code")
        val dMax = daily.getJSONArray("temperature_2m_max")
        val dMin = daily.getJSONArray("temperature_2m_min")
        val dSunrise = daily.getJSONArray("sunrise")
        val dSunset = daily.getJSONArray("sunset")
        val dUv = daily.getJSONArray("uv_index_max")
        val dPrecipSum = daily.getJSONArray("precipitation_sum")
        val dPrecipProb = daily.getJSONArray("precipitation_probability_max")

        val todayMax = dMax.optDouble(0, temp.toDouble()).roundToInt()
        val todayMin = dMin.optDouble(0, temp.toDouble()).roundToInt()
        val todayUv = dUv.optDouble(0, 0.0)
        val sunriseStr = dSunrise.optString(0, "").substringAfter("T", "07:00").take(5)
        val sunsetStr = dSunset.optString(0, "").substringAfter("T", "16:00").take(5)

        val plLocale = Locale("pl", "PL")
        val dailyList = mutableListOf<DailyForecast>()
        for (i in 0 until minOf(7, datesArr.length())) {
            val date = LocalDate.parse(datesArr.getString(i))
            val dayLabel = if (i == 0) "Dziś" else date.dayOfWeek
                .getDisplayName(TextStyle.SHORT, plLocale)
                .replace(".", "")
                .replaceFirstChar { it.titlecase(plLocale) }
            dailyList.add(
                DailyForecast(
                    dayName = dayLabel,
                    weatherCode = dCodes.optInt(i, 0),
                    tempMax = dMax.optDouble(i, 0.0).roundToInt(),
                    tempMin = dMin.optDouble(i, 0.0).roundToInt(),
                    precipitationProb = dPrecipProb.optInt(i, 0),
                    precipitationSum = dPrecipSum.optDouble(i, 0.0)
                )
            )
        }

        // Hourly parsing from current hour
        val hTimes = hourly.getJSONArray("time")
        val hTemps = hourly.getJSONArray("temperature_2m")
        val hProbs = hourly.getJSONArray("precipitation_probability")
        val hCodes = hourly.getJSONArray("weather_code")
        val hPress = hourly.getJSONArray("surface_pressure")

        val nowIsoPrefix = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyy-MM-dd'T'HH"))
        var startIdx = 0
        for (i in 0 until hTimes.length()) {
            if (hTimes.getString(i).startsWith(nowIsoPrefix)) {
                startIdx = i
                break
            }
        }

        // Pressure trend (+3h vs now)
        val trend = if (startIdx + 3 < hPress.length()) {
            val futureP = hPress.optDouble(startIdx + 3, pressure.toDouble())
            val diff = futureP - pressure
            when {
                diff >= 1.5 -> "↗"
                diff <= -1.5 -> "↘"
                else -> "→"
            }
        } else "→"

        val hourlyList = mutableListOf<HourlyForecast>()
        for (i in startIdx until minOf(startIdx + 24, hTimes.length())) {
            val label = hTimes.getString(i).substringAfter("T").take(5)
            hourlyList.add(
                HourlyForecast(
                    timeLabel = label,
                    temperature = hTemps.optDouble(i, 0.0).roundToInt(),
                    weatherCode = hCodes.optInt(i, 0),
                    precipitationProb = hProbs.optInt(i, 0)
                )
            )
        }

        // AQI parsing
        var aqiVal = 20
        if (aqiJsonStr != null) {
            try {
                val aqiObj = JSONObject(aqiJsonStr).optJSONObject("current")
                if (aqiObj != null) {
                    aqiVal = aqiObj.optInt("european_aqi", 20)
                }
            } catch (_: Exception) { }
        }

        val smartHint = WeatherMapper.buildSmartWeatherHint(hourlyList, code)
        val updatedTime = LocalDateTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))

        val state = WeatherState(
            cityName = city,
            temperature = temp,
            apparentTemperature = apparent,
            tempMax = todayMax,
            tempMin = todayMin,
            weatherCode = code,
            isDay = isDay,
            pressureHpa = pressure,
            pressureTrend = trend,
            humidityPercent = humidity,
            windSpeedKmh = wind,
            windDirectionDeg = windDir,
            cloudCoverPercent = clouds,
            uvIndex = todayUv,
            sunrise = sunriseStr,
            sunset = sunsetStr,
            aqiValue = aqiVal,
            aqiLabel = WeatherMapper.getAqiLabel(aqiVal),
            smartHint = smartHint,
            lastUpdated = updatedTime,
            daily = dailyList,
            hourly = hourlyList
        )

        settingsRepo.saveWeatherState(state)
        state
    }

    @SuppressLint("MissingPermission")
    private suspend fun resolveCoordinates(): Pair<Double, Double> {
        val hasFine = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        val hasCoarse = ContextCompat.checkSelfPermission(
            context, Manifest.permission.ACCESS_COARSE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasFine && !hasCoarse) {
            return settingsRepo.getLastLocation()
        }

        val fusedClient = LocationServices.getFusedLocationProviderClient(context)
        val location: Location? = suspendCancellableCoroutine { cont ->
            fusedClient.getCurrentLocation(Priority.PRIORITY_BALANCED_POWER_ACCURACY, null)
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        cont.resume(loc)
                    } else {
                        fusedClient.lastLocation
                            .addOnSuccessListener { last -> cont.resume(last) }
                            .addOnFailureListener { cont.resume(null) }
                    }
                }
                .addOnFailureListener { cont.resume(null) }
        }

        return if (location != null) {
            settingsRepo.saveLastLocation(location.latitude, location.longitude)
            location.latitude to location.longitude
        } else {
            settingsRepo.getLastLocation()
        }
    }

    @Suppress("DEPRECATION")
    private fun resolveCityName(lat: Double, lon: Double): String {
        return try {
            val geocoder = Geocoder(context, Locale("pl", "PL"))
            val addresses = geocoder.getFromLocation(lat, lon, 1)
            val addr = addresses?.firstOrNull()
            addr?.locality ?: addr?.subAdminArea ?: addr?.adminArea ?: "Moja lokalizacja"
        } catch (_: Exception) {
            "Moja lokalizacja"
        }
    }

    private fun httpGet(urlStr: String): String? {
        return try {
            val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8000
                readTimeout = 8000
            }
            if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().use { it.readText() }
            } else null
        } catch (_: Exception) {
            null
        }
    }
}
