package pl.mojzegarpogoda.app.widget

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.ActionCallback
import androidx.glance.appwidget.action.actionRunCallback
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.layout.*
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import androidx.glance.unit.ColorProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import pl.mojzegarpogoda.app.MainActivity
import pl.mojzegarpogoda.app.R
import pl.mojzegarpogoda.app.data.CalendarEventInfo
import pl.mojzegarpogoda.app.data.DeviceInfoRepository
import pl.mojzegarpogoda.app.data.SettingsRepository
import pl.mojzegarpogoda.app.data.WeatherRepository
import pl.mojzegarpogoda.app.data.WeatherState
import pl.mojzegarpogoda.app.data.WidgetSettings
import pl.mojzegarpogoda.app.util.PolishCalendarHelper
import pl.mojzegarpogoda.app.util.WeatherMapper
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

class TransparentWeatherWidget : GlanceAppWidget() {

    companion object {
        val COMPACT_STRIP = DpSize(140.dp, 60.dp)     // 2x1 / 3x1
        val MEDIUM_CARD = DpSize(250.dp, 130.dp)      // 4x2 / 5x2
        val FULL_4X3 = DpSize(270.dp, 210.dp)         // 4x3 (4 dni prognozy)
        val FULL_5X3 = DpSize(330.dp, 210.dp)         // 5x3 (5 dni prognozy + szerszy układ)
        val EXPANDED_5X4 = DpSize(330.dp, 290.dp)     // 5x4 (dodatkowe wydarzenia / godziny)
    }

    override val sizeMode = SizeMode.Responsive(
        setOf(COMPACT_STRIP, MEDIUM_CARD, FULL_4X3, FULL_5X3, EXPANDED_5X4)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settingsRepo = SettingsRepository(context)
        val deviceRepo = DeviceInfoRepository(context)

        val weather = settingsRepo.getCachedWeather()
        val settings = settingsRepo.getSettings()
        val nextAlarm = deviceRepo.getNextAlarmTime()
        val events = deviceRepo.getUpcomingEvents(limit = 3)

        provideContent {
            val size = LocalSize.current
            WidgetContent(
                context = context,
                size = size,
                weather = weather,
                settings = settings,
                nextAlarm = nextAlarm,
                events = events
            )
        }
    }

    @Composable
    private fun WidgetContent(
        context: Context,
        size: DpSize,
        weather: WeatherState,
        settings: WidgetSettings,
        nextAlarm: String?,
        events: List<CalendarEventInfo>
    ) {
        // Feature #4: Auto-contrast po zachodzie słońca
        val effectiveAlpha = if (settings.autoNightContrast && !weather.isDay) {
            (settings.backgroundAlpha + 0.16f).coerceAtMost(0.88f)
        } else {
            settings.backgroundAlpha
        }

        val bgColor = if (settings.useDarkText) {
            Color.White.copy(alpha = effectiveAlpha)
        } else {
            Color(0xFF0F172A).copy(alpha = effectiveAlpha)
        }

        val pillColor = if (settings.useDarkText) {
            Color.Black.copy(alpha = 0.08f)
        } else {
            Color.White.copy(alpha = 0.12f)
        }

        val primaryText = if (settings.useDarkText) Color(0xFF0F172A) else Color.White
        val secondaryText = if (settings.useDarkText) Color(0xFF334155) else Color(0xFFE2E8F0)
        val accentText = if (settings.useDarkText) Color(0xFF0284C7) else Color(0xFF7DD3FC)

        // Hotspots Intents
        val openWeatherAppAction = actionStartActivity<MainActivity>()
        val openAlarmAction = actionStartActivity(
            Intent(AlarmClock.ACTION_SHOW_ALARMS).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
        val calendarUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
        val openCalendarAction = actionStartActivity(
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(calendarUri, System.currentTimeMillis())).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
        val refreshAction = actionRunCallback<RefreshWeatherAction>()

        val nowTime = LocalTime.now().format(DateTimeFormatter.ofPattern("HH:mm"))
        val plLocale = Locale("pl", "PL")
        val dateText = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMM", plLocale))
        val nameDayText = if (settings.showNameDay) PolishCalendarHelper.getExtraDateLabel() else ""

        val isWide5Col = size.width >= 315.dp
        val isTall3Row = size.height >= 195.dp
        val isExtraTall4Row = size.height >= 275.dp
        val isCompactStrip = size.height < 115.dp

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bgColor)
                .cornerRadius(22.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (isCompactStrip) {
                // TRYB MAŁY (2x1 / 3x1)
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = GlanceModifier.defaultWeight().clickable(openAlarmAction)
                    ) {
                        Text(
                            text = nowTime,
                            style = TextStyle(
                                color = ColorProvider(primaryText),
                                fontSize = 28.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                        Text(
                            text = dateText,
                            style = TextStyle(color = ColorProvider(secondaryText), fontSize = 11.sp),
                            maxLines = 1
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = GlanceModifier.clickable(openWeatherAppAction)
                    ) {
                        Image(
                            provider = ImageProvider(WeatherMapper.getWeatherIconRes(weather.weatherCode, weather.isDay)),
                            contentDescription = "Pogoda",
                            modifier = GlanceModifier.size(34.dp)
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "${weather.temperature}°",
                            style = TextStyle(
                                color = ColorProvider(primaryText),
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            } else {
                // TRYBY ŚREDNI (4x2/5x2), DUŻY (4x3/5x3) ORAZ ROZSZERZONY (5x4)
                Column(modifier = GlanceModifier.fillMaxSize()) {

                    // PASEK 1: Lokalizacja GPS + Podpowiedź pogodowa + Odświeżanie
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = GlanceModifier.defaultWeight().clickable(openWeatherAppAction),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_pin),
                                contentDescription = "GPS",
                                modifier = GlanceModifier.size(15.dp)
                            )
                            Spacer(GlanceModifier.width(4.dp))
                            Column {
                                Text(
                                    text = weather.cityName,
                                    style = TextStyle(
                                        color = ColorProvider(primaryText),
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                if (settings.showSmartHint) {
                                    Text(
                                        text = weather.smartHint,
                                        style = TextStyle(
                                            color = ColorProvider(accentText),
                                            fontSize = 10.sp
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = GlanceModifier.clickable(refreshAction).padding(4.dp)
                        ) {
                            Text(
                                text = weather.lastUpdated,
                                style = TextStyle(color = ColorProvider(secondaryText), fontSize = 10.sp)
                            )
                            Spacer(GlanceModifier.width(4.dp))
                            Image(
                                provider = ImageProvider(R.drawable.ic_refresh),
                                contentDescription = "Odśwież",
                                modifier = GlanceModifier.size(16.dp)
                            )
                        }
                    }

                    Spacer(GlanceModifier.height(4.dp))

                    // PASEK 2: Zegar + Data/Imieniny (lewa) | Ikona + Temperatura (prawa)
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            // Kliknięcie w godzinę -> otwiera systemowy Zegar/Alarmy
                            Text(
                                text = nowTime,
                                style = TextStyle(
                                    color = ColorProvider(primaryText),
                                    fontSize = if (isTall3Row) 42.sp else 36.sp,
                                    fontWeight = FontWeight.Bold
                                ),
                                modifier = GlanceModifier.clickable(openAlarmAction)
                            )
                            // Kliknięcie w datę -> otwiera Kalendarz Google
                            Column(modifier = GlanceModifier.clickable(openCalendarAction)) {
                                Text(
                                    text = dateText,
                                    style = TextStyle(
                                        color = ColorProvider(secondaryText),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Medium
                                    ),
                                    maxLines = 1
                                )
                                if (nameDayText.isNotEmpty() && isTall3Row) {
                                    Text(
                                        text = nameDayText,
                                        style = TextStyle(
                                            color = ColorProvider(secondaryText),
                                            fontSize = 10.sp
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                            if (isTall3Row) {
                                Text(
                                    text = "☀ ${weather.sunrise}  •  ☾ ${weather.sunset}",
                                    style = TextStyle(
                                        color = ColorProvider(secondaryText),
                                        fontSize = 10.sp
                                    ),
                                    modifier = GlanceModifier.padding(top = 2.dp)
                                )
                            }
                        }

                        // Kliknięcie w pogodę -> otwiera aplikację pogodową
                        Column(
                            horizontalAlignment = Alignment.End,
                            modifier = GlanceModifier.clickable(openWeatherAppAction)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Image(
                                    provider = ImageProvider(
                                        WeatherMapper.getWeatherIconRes(weather.weatherCode, weather.isDay)
                                    ),
                                    contentDescription = "Ikona pogody",
                                    modifier = GlanceModifier.size(if (isTall3Row) 44.dp else 38.dp)
                                )
                                Spacer(GlanceModifier.width(6.dp))
                                Text(
                                    text = "${weather.temperature}°",
                                    style = TextStyle(
                                        color = ColorProvider(primaryText),
                                        fontSize = if (isTall3Row) 36.sp else 30.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            Text(
                                text = "${weather.tempMax}° / ${weather.tempMin}°  •  Odczuw. ${weather.apparentTemperature}°",
                                style = TextStyle(color = ColorProvider(secondaryText), fontSize = 10.sp),
                                maxLines = 1
                            )
                        }
                    }

                    // PASEK 3: Kafelki parametrów (Ciśnienie, Wilgotność, Wiatr, opcjonalnie AQI Smog)
                    if (isTall3Row) {
                        Spacer(GlanceModifier.height(6.dp))
                        Row(
                            modifier = GlanceModifier.fillMaxWidth().clickable(openWeatherAppAction),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            MetricPill(
                                text = "${weather.pressureHpa} hPa ${weather.pressureTrend}",
                                pillColor = pillColor,
                                textColor = primaryText,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            MetricPill(
                                text = "💧 ${weather.humidityPercent}%",
                                pillColor = pillColor,
                                textColor = primaryText,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            MetricPill(
                                text = "💨 ${weather.windSpeedKmh} km/h",
                                pillColor = pillColor,
                                textColor = primaryText,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            if (settings.showAirQuality && isWide5Col) {
                                Spacer(GlanceModifier.width(5.dp))
                                MetricPill(
                                    text = "AQI ${weather.aqiValue}",
                                    pillColor = pillColor,
                                    textColor = accentText,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                            }
                        }
                    }

                    // PASEK 4: Prognoza 4-dniowa (4x3) lub 5-dniowa (5x3 / 5x4)
                    if (isTall3Row && weather.daily.isNotEmpty()) {
                        Spacer(GlanceModifier.height(6.dp))
                        val daysCount = if (isWide5Col) 5 else 4
                        val daysToShow = weather.daily.drop(1).take(daysCount)

                        Row(
                            modifier = GlanceModifier.fillMaxWidth().clickable(openWeatherAppAction),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            daysToShow.forEach { day ->
                                Column(
                                    modifier = GlanceModifier.defaultWeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = day.dayName,
                                        style = TextStyle(
                                            color = ColorProvider(secondaryText),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    )
                                    Image(
                                        provider = ImageProvider(WeatherMapper.getWeatherIconRes(day.weatherCode, true)),
                                        contentDescription = day.dayName,
                                        modifier = GlanceModifier.size(22.dp).padding(vertical = 2.dp)
                                    )
                                    Text(
                                        text = "${day.tempMax}°/${day.tempMin}°",
                                        style = TextStyle(
                                            color = ColorProvider(primaryText),
                                            fontSize = 10.sp
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    // DODATKOWY PASEK DLA 5x4: Najbliższe godziny
                    if (isExtraTall4Row && weather.hourly.isNotEmpty()) {
                        Spacer(GlanceModifier.height(6.dp))
                        Row(
                            modifier = GlanceModifier
                                .fillMaxWidth()
                                .background(pillColor)
                                .cornerRadius(12.dp)
                                .padding(horizontal = 8.dp, vertical = 4.dp)
                                .clickable(openWeatherAppAction)
                        ) {
                            weather.hourly.take(5).forEach { hr ->
                                Column(
                                    modifier = GlanceModifier.defaultWeight(),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = hr.timeLabel,
                                        style = TextStyle(color = ColorProvider(secondaryText), fontSize = 10.sp)
                                    )
                                    Text(
                                        text = "${hr.temperature}°",
                                        style = TextStyle(
                                            color = ColorProvider(primaryText),
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                }
                            }
                        }
                    }

                    Spacer(GlanceModifier.defaultWeight())

                    // PASEK DOLNY (Hotspots: Alarm po lewej, Kalendarz z odliczaniem po prawej)
                    Row(
                        modifier = GlanceModifier.fillMaxWidth().padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = GlanceModifier.clickable(openAlarmAction).padding(end = 8.dp)
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_alarm),
                                contentDescription = "Alarm",
                                modifier = GlanceModifier.size(15.dp)
                            )
                            Spacer(GlanceModifier.width(4.dp))
                            Text(
                                text = nextAlarm ?: "Brak alarmu",
                                style = TextStyle(
                                    color = ColorProvider(primaryText),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            )
                        }

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalAlignment = Alignment.End,
                            modifier = GlanceModifier.defaultWeight().clickable(openCalendarAction)
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_calendar),
                                contentDescription = "Kalendarz",
                                modifier = GlanceModifier.size(15.dp)
                            )
                            Spacer(GlanceModifier.width(4.dp))
                            val firstEvent = events.firstOrNull()
                            val eventLabel = if (firstEvent != null) {
                                "${firstEvent.countdownText} • ${firstEvent.title}"
                            } else {
                                "Brak wydarzeń"
                            }
                            Text(
                                text = eventLabel,
                                style = TextStyle(
                                    color = ColorProvider(
                                        if (firstEvent?.isUrgent == true) Color(0xFFFBBF24) else primaryText
                                    ),
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun MetricPill(
        text: String,
        pillColor: Color,
        textColor: Color,
        modifier: GlanceModifier = GlanceModifier
    ) {
        Box(
            modifier = modifier
                .background(pillColor)
                .cornerRadius(10.dp)
                .padding(horizontal = 6.dp, vertical = 4.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = ColorProvider(textColor),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium
                ),
                maxLines = 1
            )
        }
    }
}

class RefreshWeatherAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        WeatherRepository(context).fetchAndCacheWeather()
        TransparentWeatherWidget().updateAll(context)
    }
}

class TransparentWeatherWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = TransparentWeatherWidget()

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        CoroutineScope(Dispatchers.IO).launch {
            TransparentWeatherWidget().updateAll(context)
        }
    }
}
