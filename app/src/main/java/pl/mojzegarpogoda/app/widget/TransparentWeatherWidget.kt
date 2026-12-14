package pl.mojzegarpogoda.app.widget

import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.provider.CalendarContract
import android.util.TypedValue
import android.widget.RemoteViews
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.*
import androidx.glance.action.ActionParameters
import androidx.glance.action.actionStartActivity
import androidx.glance.action.clickable
import androidx.glance.appwidget.AndroidRemoteViews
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
import pl.mojzegarpogoda.app.WidgetFontPrefs
import pl.mojzegarpogoda.app.data.CalendarEventInfo
import pl.mojzegarpogoda.app.data.DeviceInfoRepository
import pl.mojzegarpogoda.app.data.SettingsRepository
import pl.mojzegarpogoda.app.data.WeatherRepository
import pl.mojzegarpogoda.app.data.WeatherState
import pl.mojzegarpogoda.app.data.WidgetSettings
import pl.mojzegarpogoda.app.util.PolishCalendarHelper
import pl.mojzegarpogoda.app.util.WeatherMapper
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class TransparentWeatherWidget : GlanceAppWidget() {

    companion object {
        val COMPACT_STRIP = DpSize(140.dp, 60.dp)
        val MEDIUM_CARD = DpSize(250.dp, 130.dp)
        val FULL_4X3 = DpSize(270.dp, 210.dp)
        val FULL_5X3 = DpSize(330.dp, 210.dp)
    }

    override val sizeMode = SizeMode.Responsive(
        setOf(COMPACT_STRIP, MEDIUM_CARD, FULL_4X3, FULL_5X3)
    )

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val settingsRepo = SettingsRepository(context)
        val deviceRepo = DeviceInfoRepository(context)

        val weather = settingsRepo.getCachedWeather()
        val settings = settingsRepo.getSettings()
        val fontScale = WidgetFontPrefs.getFontScale(context)
        val nextAlarm = deviceRepo.getNextAlarmTime()
        val events = deviceRepo.getUpcomingEvents(limit = 3)

        provideContent {
            val size = LocalSize.current
            WidgetContent(
                context = context,
                size = size,
                weather = weather,
                settings = settings,
                fontScale = fontScale,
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
        fontScale: Float,
        nextAlarm: String?,
        events: List<CalendarEventInfo>
    ) {
        fun Float.scaled() = (this * fontScale).sp

        val baseAlpha = settings.backgroundAlpha.coerceIn(0f, 0.95f)
        val effectiveAlpha = if (settings.autoNightContrast && !weather.isDay && baseAlpha >= 0.05f) {
            (baseAlpha + 0.12f).coerceAtMost(0.95f)
        } else {
            baseAlpha
        }

        val bgColor = if (effectiveAlpha <= 0.01f) {
            Color.Transparent
        } else if (settings.useDarkText) {
            Color.White.copy(alpha = effectiveAlpha)
        } else {
            Color(0xFF0B1120).copy(alpha = effectiveAlpha)
        }

        val pillAlpha = (effectiveAlpha * 0.45f).coerceIn(0f, 0.22f)
        val pillColor = if (pillAlpha <= 0.01f) {
            Color.Transparent
        } else if (settings.useDarkText) {
            Color.Black.copy(alpha = pillAlpha)
        } else {
            Color.White.copy(alpha = pillAlpha)
        }

        val primaryText = if (settings.useDarkText) Color(0xFF0F172A) else Color.White
        val secondaryText = if (settings.useDarkText) Color(0xFF1E293B) else Color(0xFFF1F5F9)
        val accentText = if (settings.useDarkText) Color(0xFF0369A1) else Color(0xFF38BDF8)

        val openWeatherAppAction = actionStartActivity<MainActivity>()
        val openAlarmAction = actionRunCallback<OpenClockAppAction>()
        val calendarUri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
        val openCalendarAction = actionStartActivity(
            Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(calendarUri, System.currentTimeMillis())).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
        )
        val refreshAction = actionRunCallback<RefreshWeatherAction>()

        val plLocale = Locale("pl", "PL")
        val dateText = LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMM", plLocale))
        val nameDayText = if (settings.showNameDay) PolishCalendarHelper.getExtraDateLabel() else ""

        val isWide5Col = size.width >= 315.dp
        val isTall3Row = size.height >= 185.dp
        val isCompactStrip = size.height < 115.dp

        val clockRemoteViews = RemoteViews(context.packageName, R.layout.widget_text_clock).apply {
            setTextColor(
                R.id.widget_clock,
                if (settings.useDarkText) android.graphics.Color.parseColor("#0F172A")
                else android.graphics.Color.WHITE
            )
            setTextViewTextSize(
                R.id.widget_clock,
                TypedValue.COMPLEX_UNIT_SP,
                52f * fontScale
            )
        }

        Box(
            modifier = GlanceModifier
                .fillMaxSize()
                .background(bgColor)
                .cornerRadius(22.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp)
        ) {
            if (isCompactStrip) {
                Row(
                    modifier = GlanceModifier.fillMaxSize(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(
                        modifier = GlanceModifier.defaultWeight().clickable(openAlarmAction)
                    ) {
                        AndroidRemoteViews(remoteViews = clockRemoteViews)
                        Text(
                            text = dateText,
                            style = TextStyle(color = ColorProvider(secondaryText), fontSize = 13f.scaled()),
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
                            modifier = GlanceModifier.size(38.dp)
                        )
                        Spacer(GlanceModifier.width(6.dp))
                        Text(
                            text = "${weather.temperature}°",
                            style = TextStyle(
                                color = ColorProvider(primaryText),
                                fontSize = 32f.scaled(),
                                fontWeight = FontWeight.Bold
                            )
                        )
                    }
                }
            } else {
                Column(modifier = GlanceModifier.fillMaxSize()) {

                    // PASEK 1: Miasto GPS + Podpowiedź + Odświeżanie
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
                                modifier = GlanceModifier.size(17.dp)
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            Column {
                                Text(
                                    text = weather.cityName,
                                    style = TextStyle(
                                        color = ColorProvider(primaryText),
                                        fontSize = 15f.scaled(),
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                if (settings.showSmartHint) {
                                    Text(
                                        text = weather.smartHint,
                                        style = TextStyle(
                                            color = ColorProvider(accentText),
                                            fontSize = 12f.scaled(),
                                            fontWeight = FontWeight.Medium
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
                                style = TextStyle(color = ColorProvider(secondaryText), fontSize = 12f.scaled())
                            )
                            Spacer(GlanceModifier.width(4.dp))
                            Image(
                                provider = ImageProvider(R.drawable.ic_refresh),
                                contentDescription = "Odśwież",
                                modifier = GlanceModifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(GlanceModifier.height(4.dp))

                    // PASEK 2: Zegar Samsunga (TextClock) + Data | Ikona + Temperatura
                    Row(
                        modifier = GlanceModifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = GlanceModifier.defaultWeight()) {
                            Box(modifier = GlanceModifier.clickable(openAlarmAction)) {
                                AndroidRemoteViews(remoteViews = clockRemoteViews)
                            }
                            Column(modifier = GlanceModifier.clickable(openCalendarAction)) {
                                Text(
                                    text = dateText,
                                    style = TextStyle(
                                        color = ColorProvider(primaryText),
                                        fontSize = 14f.scaled(),
                                        fontWeight = FontWeight.Bold
                                    ),
                                    maxLines = 1
                                )
                                if (nameDayText.isNotEmpty() && isTall3Row) {
                                    Text(
                                        text = nameDayText,
                                        style = TextStyle(
                                            color = ColorProvider(secondaryText),
                                            fontSize = 12f.scaled()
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
                                        fontSize = 12f.scaled()
                                    ),
                                    modifier = GlanceModifier.padding(top = 2.dp)
                                )
                            }
                        }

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
                                    modifier = GlanceModifier.size(if (isTall3Row) 50.dp else 42.dp)
                                )
                                Spacer(GlanceModifier.width(6.dp))
                                Text(
                                    text = "${weather.temperature}°",
                                    style = TextStyle(
                                        color = ColorProvider(primaryText),
                                        fontSize = (if (isTall3Row) 44f else 36f).scaled(),
                                        fontWeight = FontWeight.Bold
                                    )
                                )
                            }
                            Text(
                                text = "${weather.tempMax}°/${weather.tempMin}° • Odcz. ${weather.apparentTemperature}°",
                                style = TextStyle(
                                    color = ColorProvider(secondaryText),
                                    fontSize = 12f.scaled(),
                                    fontWeight = FontWeight.Medium
                                ),
                                maxLines = 1
                            )
                        }
                    }

                    // PASEK 3: Kafelki parametrów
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
                                fontScale = fontScale,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            MetricPill(
                                text = "💧 ${weather.humidityPercent}%",
                                pillColor = pillColor,
                                textColor = primaryText,
                                fontScale = fontScale,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            MetricPill(
                                text = "💨 ${weather.windSpeedKmh} km/h",
                                pillColor = pillColor,
                                textColor = primaryText,
                                fontScale = fontScale,
                                modifier = GlanceModifier.defaultWeight()
                            )
                            if (settings.showAirQuality && isWide5Col) {
                                Spacer(GlanceModifier.width(5.dp))
                                MetricPill(
                                    text = "AQI ${weather.aqiValue}",
                                    pillColor = pillColor,
                                    textColor = accentText,
                                    fontScale = fontScale,
                                    modifier = GlanceModifier.defaultWeight()
                                )
                            }
                        }
                    }

                    // PASEK 4: Prognoza wielodniowa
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
                                            color = ColorProvider(primaryText),
                                            fontSize = 13f.scaled(),
                                            fontWeight = FontWeight.Bold
                                        )
                                    )
                                    Image(
                                        provider = ImageProvider(WeatherMapper.getWeatherIconRes(day.weatherCode, true)),
                                        contentDescription = day.dayName,
                                        modifier = GlanceModifier.size(26.dp).padding(vertical = 2.dp)
                                    )
                                    Text(
                                        text = "${day.tempMax}°/${day.tempMin}°",
                                        style = TextStyle(
                                            color = ColorProvider(secondaryText),
                                            fontSize = 12f.scaled(),
                                            fontWeight = FontWeight.Medium
                                        ),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }

                    Spacer(GlanceModifier.defaultWeight())

                    // PASEK DOLNY (Zegar Samsunga / Alarmy + Kalendarz)
                    Row(
                        modifier = GlanceModifier
                            .fillMaxWidth()
                            .background(pillColor)
                            .cornerRadius(12.dp)
                            .padding(horizontal = 10.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = GlanceModifier.clickable(openAlarmAction).padding(end = 10.dp)
                        ) {
                            Image(
                                provider = ImageProvider(R.drawable.ic_alarm),
                                contentDescription = "Alarm",
                                modifier = GlanceModifier.size(17.dp)
                            )
                            Spacer(GlanceModifier.width(5.dp))
                            Text(
                                text = nextAlarm ?: "Ustaw alarm",
                                style = TextStyle(
                                    color = ColorProvider(primaryText),
                                    fontSize = 13f.scaled(),
                                    fontWeight = FontWeight.Bold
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
                                modifier = GlanceModifier.size(17.dp)
                            )
                            Spacer(GlanceModifier.width(5.dp))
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
                                    fontSize = 13f.scaled(),
                                    fontWeight = FontWeight.Bold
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
        fontScale: Float,
        modifier: GlanceModifier = GlanceModifier
    ) {
        Box(
            modifier = modifier
                .background(pillColor)
                .cornerRadius(10.dp)
                .padding(horizontal = 6.dp, vertical = 5.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = text,
                style = TextStyle(
                    color = ColorProvider(textColor),
                    fontSize = (12f * fontScale).sp,
                    fontWeight = FontWeight.Bold
                ),
                maxLines = 1
            )
        }
    }
}

class OpenClockAppAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters
    ) {
        val pm = context.packageManager
        val samsungClockIntent = pm.getLaunchIntentForPackage("com.sec.android.app.clockpackage")
        val googleClockIntent = pm.getLaunchIntentForPackage("com.google.android.deskclock")

        val targetIntent = (samsungClockIntent ?: googleClockIntent ?: Intent(AlarmClock.ACTION_SHOW_ALARMS)).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(targetIntent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(AlarmClock.ACTION_SET_ALARM).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) { }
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
