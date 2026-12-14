package pl.mojzegarpogoda.app.data

data class DailyForecast(
    val dayName: String,
    val weatherCode: Int,
    val tempMax: Int,
    val tempMin: Int,
    val precipitationProb: Int,
    val precipitationSum: Double
)

data class HourlyForecast(
    val timeLabel: String,
    val temperature: Int,
    val weatherCode: Int,
    val precipitationProb: Int
)

data class WeatherState(
    val cityName: String = "Zielona Góra",
    val temperature: Int = 2,
    val apparentTemperature: Int = -1,
    val tempMax: Int = 4,
    val tempMin: Int = -2,
    val weatherCode: Int = 1,
    val isDay: Boolean = true,
    val pressureHpa: Int = 1018,
    val pressureTrend: String = "↗",
    val humidityPercent: Int = 78,
    val windSpeedKmh: Int = 14,
    val windDirectionDeg: Int = 220,
    val cloudCoverPercent: Int = 20,
    val uvIndex: Double = 1.2,
    val sunrise: String = "07:54",
    val sunset: String = "15:42",
    val aqiValue: Int = 24,
    val aqiLabel: String = "Dobra",
    val smartHint: String = "Bez opadów przez najbliższe 6 godz.",
    val lastUpdated: String = "--:--",
    val daily: List<DailyForecast> = emptyList(),
    val hourly: List<HourlyForecast> = emptyList()
)

data class CalendarEventInfo(
    val title: String,
    val startTimeMillis: Long,
    val formattedTime: String,
    val countdownText: String,
    val isUrgent: Boolean
)

data class WidgetSettings(
    val backgroundAlpha: Float = 0.28f, // 0.0f = pełna przezroczystość, 0.85f = ciemne szkło
    val autoNightContrast: Boolean = true,
    val useDarkText: Boolean = false,
    val showAirQuality: Boolean = true,
    val showSmartHint: Boolean = true,
    val showNameDay: Boolean = true
)
