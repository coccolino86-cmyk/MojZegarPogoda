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
            Color
