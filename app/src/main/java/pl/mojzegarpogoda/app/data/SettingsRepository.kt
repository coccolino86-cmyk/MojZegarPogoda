package pl.mojzegarpogoda.app.data

import android.content.Context
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.dataStore by preferencesDataStore(name = "weather_clock_prefs")

class SettingsRepository(private val context: Context) {

    companion object {
        val KEY_BG_ALPHA = floatPreferencesKey("bg_alpha")
        val KEY_AUTO_NIGHT = booleanPreferencesKey("auto_night")
        val KEY_DARK_TEXT = booleanPreferencesKey("dark_text")
        val KEY_SHOW_AQI = booleanPreferencesKey("show_aqi")
        val KEY_SHOW_HINT = booleanPreferencesKey("show_hint")
        val KEY_SHOW_NAMEDAY = booleanPreferencesKey("show_nameday")
        val KEY_CACHED_WEATHER = stringPreferencesKey("cached_weather_json")
        val KEY_LAST_LAT = doublePreferencesKey("last_lat")
        val KEY_LAST_LON = doublePreferencesKey("last_lon")
    }

    val settingsFlow: Flow<WidgetSettings> = context.dataStore.data.map { prefs ->
        WidgetSettings(
            backgroundAlpha = prefs[KEY_BG_ALPHA] ?: 0.28f,
            autoNightContrast = prefs[KEY_AUTO_NIGHT] ?: true,
            useDarkText = prefs[KEY_DARK_TEXT] ?: false,
            showAirQuality = prefs[KEY_SHOW_AQI] ?: true,
            showSmartHint = prefs[KEY_SHOW_HINT] ?: true,
            showNameDay = prefs[KEY_SHOW_NAMEDAY] ?: true
        )
    }

    suspend fun getSettings(): WidgetSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (WidgetSettings) -> WidgetSettings) {
        val updated = transform(getSettings())
        context.dataStore.edit { prefs ->
            prefs[KEY_BG_ALPHA] = updated.backgroundAlpha
            prefs[KEY_AUTO_NIGHT] = updated.autoNightContrast
            prefs[KEY_DARK_TEXT] = updated.useDarkText
            prefs[KEY_SHOW_AQI] = updated.showAirQuality
            prefs[KEY_SHOW_HINT] = updated.showSmartHint
            prefs[KEY_SHOW_NAMEDAY] = updated.showNameDay
        }
    }

    suspend fun saveLastLocation(lat: Double, lon: Double) {
        context.dataStore.edit { prefs ->
            prefs[KEY_LAST_LAT] = lat
            prefs[KEY_LAST_LON] = lon
        }
    }

    suspend fun getLastLocation(): Pair<Double, Double> {
        val prefs = context.dataStore.data.first()
        val lat = prefs[KEY_LAST_LAT] ?: 51.9356 // Domyślnie Zielona Góra
        val lon = prefs[KEY_LAST_LON] ?: 15.5062
        return lat to lon
    }

    suspend fun saveWeatherState(state: WeatherState) {
        val root = JSONObject().apply {
            put("cityName", state.cityName)
            put("temperature", state.temperature)
            put("apparentTemperature", state.apparentTemperature)
            put("tempMax", state.tempMax)
            put("tempMin", state.tempMin)
            put("weatherCode", state.weatherCode)
            put("isDay", state.isDay)
            put("pressureHpa", state.pressureHpa)
            put("pressureTrend", state.pressureTrend)
            put("humidityPercent", state.humidityPercent)
            put("windSpeedKmh", state.windSpeedKmh)
            put("windDirectionDeg", state.windDirectionDeg)
            put("cloudCoverPercent", state.cloudCoverPercent)
            put("uvIndex", state.uvIndex)
            put("sunrise", state.sunrise)
            put("sunset", state.sunset)
            put("aqiValue", state.aqiValue)
            put("aqiLabel", state.aqiLabel)
            put("smartHint", state.smartHint)
            put("lastUpdated", state.lastUpdated)

            val dailyArr = JSONArray()
            state.daily.forEach { d ->
                dailyArr.put(JSONObject().apply {
                    put("dayName", d.dayName)
                    put("weatherCode", d.weatherCode)
                    put("tempMax", d.tempMax)
                    put("tempMin", d.tempMin)
                    put("precipitationProb", d.precipitationProb)
                    put("precipitationSum", d.precipitationSum)
                })
            }
            put("daily", dailyArr)

            val hourlyArr = JSONArray()
            state.hourly.forEach { h ->
                hourlyArr.put(JSONObject().apply {
                    put("timeLabel", h.timeLabel)
                    put("temperature", h.temperature)
                    put("weatherCode", h.weatherCode)
                    put("precipitationProb", h.precipitationProb)
                })
            }
            put("hourly", hourlyArr)
        }
        context.dataStore.edit { it[KEY_CACHED_WEATHER] = root.toString() }
    }

    suspend fun getCachedWeather(): WeatherState {
        val raw = context.dataStore.data.first()[KEY_CACHED_WEATHER] ?: return WeatherState()
        return try {
            val json = JSONObject(raw)
            val dailyList = mutableListOf<DailyForecast>()
            val dailyArr = json.optJSONArray("daily") ?: JSONArray()
            for (i in 0 until dailyArr.length()) {
                val o = dailyArr.getJSONObject(i)
                dailyList.add(
                    DailyForecast(
                        dayName = o.optString("dayName"),
                        weatherCode = o.optInt("weatherCode"),
                        tempMax = o.optInt("tempMax"),
                        tempMin = o.optInt("tempMin"),
                        precipitationProb = o.optInt("precipitationProb"),
                        precipitationSum = o.optDouble("precipitationSum")
                    )
                )
            }

            val hourlyList = mutableListOf<HourlyForecast>()
            val hourlyArr = json.optJSONArray("hourly") ?: JSONArray()
            for (i in 0 until hourlyArr.length()) {
                val o = hourlyArr.getJSONObject(i)
                hourlyList.add(
                    HourlyForecast(
                        timeLabel = o.optString("timeLabel"),
                        temperature = o.optInt("temperature"),
                        weatherCode = o.optInt("weatherCode"),
                        precipitationProb = o.optInt("precipitationProb")
                    )
                )
            }

            WeatherState(
                cityName = json.optString("cityName", "Zielona Góra"),
                temperature = json.optInt("temperature", 2),
                apparentTemperature = json.optInt("apparentTemperature", -1),
                tempMax = json.optInt("tempMax", 4),
                tempMin = json.optInt("tempMin", -2),
                weatherCode = json.optInt("weatherCode", 1),
                isDay = json.optBoolean("isDay", true),
                pressureHpa = json.optInt("pressureHpa", 1018),
                pressureTrend = json.optString("pressureTrend", "↗"),
                humidityPercent = json.optInt("humidityPercent", 78),
                windSpeedKmh = json.optInt("windSpeedKmh", 14),
                windDirectionDeg = json.optInt("windDirectionDeg", 220),
                cloudCoverPercent = json.optInt("cloudCoverPercent", 20),
                uvIndex = json.optDouble("uvIndex", 1.2),
                sunrise = json.optString("sunrise", "07:54"),
                sunset = json.optString("sunset", "15:42"),
                aqiValue = json.optInt("aqiValue", 24),
                aqiLabel = json.optString("aqiLabel", "Dobra"),
                smartHint = json.optString("smartHint", "Bez opadów przez najbliższe 6 godz."),
                lastUpdated = json.optString("lastUpdated", "--:--"),
                daily = dailyList,
                hourly = hourlyList
            )
        } catch (e: Exception) {
            WeatherState()
        }
    }
}
