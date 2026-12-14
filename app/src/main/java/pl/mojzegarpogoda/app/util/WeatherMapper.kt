package pl.mojzegarpogoda.app.util

import pl.mojzegarpogoda.app.R
import pl.mojzegarpogoda.app.data.HourlyForecast

object WeatherMapper {

    fun getWeatherDescription(code: Int): String {
        return when (code) {
            0 -> "Bezchmurnie"
            1 -> "Przeważnie słonecznie"
            2 -> "Częściowe zachmurzenie"
            3 -> "Pochmurno"
            45, 48 -> "Mgła"
            51, 53, 55 -> "Mżawka"
            56, 57 -> "Marznąca mżawka"
            61 -> "Słaby deszcz"
            63 -> "Umiarkowany deszcz"
            65 -> "Silny deszcz"
            66, 67 -> "Marznący deszcz"
            71, 73, 75, 77 -> "Opady śniegu"
            80, 81, 82 -> "Przelotny deszcz"
            85, 86 -> "Przelotny śnieg"
            95, 96, 99 -> "Burza"
            else -> "Zmienna pogoda"
        }
    }

    fun getWeatherIconRes(code: Int, isDay: Boolean = true): Int {
        return when (code) {
            0 -> if (isDay) R.drawable.ic_weather_sun else R.drawable.ic_weather_moon
            1, 2 -> if (isDay) R.drawable.ic_weather_partly_cloudy else R.drawable.ic_weather_cloud
            3 -> R.drawable.ic_weather_cloud
            45, 48 -> R.drawable.ic_weather_fog
            51, 53, 55, 56, 57, 61, 63, 65, 66, 67, 80, 81, 82 -> R.drawable.ic_weather_rain
            71, 73, 75, 77, 85, 86 -> R.drawable.ic_weather_snow
            95, 96, 99 -> R.drawable.ic_weather_storm
            else -> R.drawable.ic_weather_partly_cloudy
        }
    }

    fun getAqiLabel(aqi: Int): String {
        return when {
            aqi <= 20 -> "Bardzo dobra"
            aqi <= 40 -> "Dobra"
            aqi <= 60 -> "Umiarkowana"
            aqi <= 80 -> "Dostateczna"
            else -> "Zła (Smog)"
        }
    }

    fun buildSmartWeatherHint(hourly: List<HourlyForecast>, currentCode: Int): String {
        if (hourly.isEmpty()) return getWeatherDescription(currentCode)

        val next6 = hourly.take(6)
        val isRainingNow = currentCode in listOf(51, 53, 55, 61, 63, 65, 80, 81, 82, 95, 96, 99)
        val isSnowingNow = currentCode in listOf(71, 73, 75, 77, 85, 86)

        if (isRainingNow || isSnowingNow) {
            val dryHour = next6.firstOrNull { it.precipitationProb < 30 }
            return if (dryHour != null) {
                "Opady ustaną ok. ${dryHour.timeLabel}"
            } else {
                "Opady utrzymają się przez najbliższe 6 godz."
            }
        }

        val rainHour = next6.firstOrNull { it.precipitationProb >= 50 }
        if (rainHour != null) {
            return "Możliwe opady ok. ${rainHour.timeLabel} (${rainHour.precipitationProb}%)"
        }

        val frostHour = hourly.take(12).firstOrNull { it.temperature <= 0 }
        if (frostHour != null) {
            return "Uwaga: przymrozek ok. ${frostHour.timeLabel} (${frostHour.temperature}°C)"
        }

        return "Bez opadów przez najbliższe 6 godz."
    }
}
