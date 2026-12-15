package pl.mojzegarpogoda.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import android.view.ViewGroup
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.mojzegarpogoda.app.data.CalendarEventInfo
import pl.mojzegarpogoda.app.data.DeviceInfoRepository
import pl.mojzegarpogoda.app.data.SettingsRepository
import pl.mojzegarpogoda.app.data.WeatherRepository
import pl.mojzegarpogoda.app.data.WeatherState
import pl.mojzegarpogoda.app.data.WidgetSettings
import pl.mojzegarpogoda.app.util.PolishCalendarHelper
import pl.mojzegarpogoda.app.util.WeatherMapper
import pl.mojzegarpogoda.app.widget.TransparentWeatherWidget
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = Color(0xFF0B1120)
                ) {
                    MainWeatherApp()
                }
            }
        }
    }
}

object WidgetFontPrefs {
    private const val PREFS_NAME = "widget_font_prefs"
    private const val KEY_FONT_SCALE = "widget_font_scale"

    fun getFontScale(context: Context): Float {
        return context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getFloat(KEY_FONT_SCALE, 1.0f)
    }

    fun setFontScale(context: Context, scale: Float) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit()
            .putFloat(KEY_FONT_SCALE, scale.coerceIn(0.85f, 1.40f))
            .apply()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainWeatherApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository(context) }
    val weatherRepo = remember { WeatherRepository(context) }
    val deviceRepo = remember { DeviceInfoRepository(context) }

    var weather by remember { mutableStateOf(WeatherState()) }
    var settings by remember { mutableStateOf(WidgetSettings()) }
    var fontScale by remember { mutableStateOf(WidgetFontPrefs.getFontScale(context)) }
    var nextAlarm by remember { mutableStateOf(deviceRepo.getNextAlarmTime()) }
    var events by remember { mutableStateOf(deviceRepo.getUpcomingEvents(5)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf(0) }
    var coords by remember { mutableStateOf(getLastKnownCoordinates(context)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        scope.launch {
            isRefreshing = true
            coords = getLastKnownCoordinates(context)
            weather = weatherRepo.fetchAndCacheWeather()
            nextAlarm = deviceRepo.getNextAlarmTime()
            events = deviceRepo.getUpcomingEvents(5)
            TransparentWeatherWidget().updateAll(context)
            isRefreshing = false
        }
    }

    LaunchedEffect(Unit) {
        weather = settingsRepo.getCachedWeather()
        settings = settingsRepo.getSettings()

        val neededPermissions = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.ACCESS_COARSE_LOCATION)
            neededPermissions.add(Manifest.permission.ACCESS_FINE_LOCATION)
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALENDAR) != PackageManager.PERMISSION_GRANTED) {
            neededPermissions.add(Manifest.permission.READ_CALENDAR)
        }
        if (neededPermissions.isNotEmpty()) {
            permissionLauncher.launch(neededPermissions.toTypedArray())
        } else {
            isRefreshing = true
            coords = getLastKnownCoordinates(context)
            weather = weatherRepo.fetchAndCacheWeather()
            nextAlarm = deviceRepo.getNextAlarmTime()
            events = deviceRepo.getUpcomingEvents(5)
            TransparentWeatherWidget().updateAll(context)
            isRefreshing = false
        }
    }

    Scaffold(
        containerColor = Color(0xFF0B1120),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = if (selectedTab == 0) weather.cityName else "Radar: ${weather.cityName}",
                            fontWeight = FontWeight.Bold,
                            fontSize = 20.sp,
                            color = Color.White
                        )
                        Text(
                            text = if (selectedTab == 0) {
                                LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale("pl", "PL")))
                            } else {
                                "Ruch chmur opadowych (-1h do +1h)"
                            },
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                },
                actions = {
                    if (selectedTab == 1) {
                        TextButton(onClick = { openExternalWindyApp(context, coords.first, coords.second) }) {
                            Text("Windy", color = Color(0xFF38BDF8), fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(onClick = {
                        scope.launch {
                            isRefreshing = true
                            coords = getLastKnownCoordinates(context)
                            weather = weatherRepo.fetchAndCacheWeather()
                            nextAlarm = deviceRepo.getNextAlarmTime()
                            events = deviceRepo.getUpcomingEvents(5)
                            TransparentWeatherWidget().updateAll(context)
                            isRefreshing = false
                        }
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Odśwież", tint = Color.White)
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Default.Settings, contentDescription = "Ustawienia widżetu", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent)
            )
        },
        bottomBar = {
            NavigationBar(
                containerColor = Color(0xFF0F172A),
                contentColor = Color.White
            ) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Default.Home, contentDescription = "Prognoza") },
                    label = { Text("Prognoza", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        indicatorColor = Color(0xFF1E293B),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Default.Place, contentDescription = "Radar na żywo") },
                    label = { Text("Radar", fontWeight = FontWeight.SemiBold) },
                    colors = NavigationBarItemDefaults.colors(
                        selectedIconColor = Color(0xFF38BDF8),
                        selectedTextColor = Color(0xFF38BDF8),
                        indicatorColor = Color(0xFF1E293B),
                        unselectedIconColor = Color(0xFF94A3B8),
                        unselectedTextColor = Color(0xFF94A3B8)
                    )
                )
            }
        }
    ) { padding ->
        if (selectedTab == 0) {
            ForecastTabContent(
                padding = padding,
                weather = weather,
                nextAlarm = nextAlarm,
                events = events,
                isRefreshing = isRefreshing
            )
        } else {
            RadarTabContent(
                padding = padding,
                latitude = coords.first,
                longitude = coords.second,
                cityName = weather.cityName
            )
        }
    }

    if (showSettingsSheet) {
        WidgetSettingsBottomSheet(
            settings = settings,
            fontScale = fontScale,
            onDismiss = { showSettingsSheet = false },
            onFontScaleChanged = { newScale ->
                fontScale = newScale
                WidgetFontPrefs.setFontScale(context, newScale)
                scope.launch {
                    TransparentWeatherWidget().updateAll(context)
                }
            },
            onSettingsChanged = { updated ->
                settings = updated
                scope.launch {
                    settingsRepo.updateSettings { updated }
                    TransparentWeatherWidget().updateAll(context)
                }
            }
        )
    }
}

@Composable
private fun ForecastTabContent(
    padding: PaddingValues,
    weather: WeatherState,
    nextAlarm: String?,
    events: List<CalendarEventInfo>,
    isRefreshing: Boolean
) {
    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (isRefreshing) {
            item {
                LinearProgressIndicator(
                    modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(4.dp)),
                    color = Color(0xFF38BDF8)
                )
            }
        }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1E3A8A), Color(0xFF0F172A))
                        )
                    )
                    .padding(20.dp)
            ) {
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column {
                            Text(
                                text = "${weather.temperature}°",
                                fontSize = 64.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = WeatherMapper.getWeatherDescription(weather.weatherCode),
                                fontSize = 18.sp,
                                color = Color(0xFFE2E8F0)
                            )
                            Text(
                                text = "Odczuwalna ${weather.apparentTemperature}°  •  Max ${weather.tempMax}° / Min ${weather.tempMin}°",
                                fontSize = 13.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                        Image(
                            painter = painterResource(WeatherMapper.getWeatherIconRes(weather.weatherCode, weather.isDay)),
                            contentDescription = "Ikona pogody",
                            modifier = Modifier.size(88.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Surface(
                        color = Color(0x3338BDF8),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text(
                            text = "💡 ${weather.smartHint}",
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            color = Color(0xFFBAE6FD),
                            fontSize = 13.sp
                        )
                    }
                }
            }
        }

        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoCard("Ciśnienie", "${weather.pressureHpa} hPa ${weather.pressureTrend}", Modifier.weight(1f))
                InfoCard("Wilgotność", "${weather.humidityPercent}%", Modifier.weight(1f))
                InfoCard("Wiatr", "${weather.windSpeedKmh} km/h", Modifier.weight(1f))
                InfoCard("Jakość (AQI)", "${weather.aqiValue} (${weather.aqiLabel})", Modifier.weight(1f))
            }
        }

        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "📅 ${PolishCalendarHelper.getExtraDateLabel()}",
                        color = Color.White,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = "🌅 Wschód słońca: ${weather.sunrise}   •   🌇 Zachód: ${weather.sunset}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 13.sp
                    )
                    Text(
                        text = "⏰ Następny alarm: ${nextAlarm ?: "Brak ustawionego alarmu"}",
                        color = Color(0xFF38BDF8),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (weather.hourly.isNotEmpty()) {
            item {
                Text(
                    "Prognoza godzinowa",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(weather.hourly) { item ->
                        Card(
                            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(item.timeLabel, color = Color(0xFF94A3B8), fontSize = 12.sp)
                                Spacer(modifier = Modifier.height(6.dp))
                                Image(
                                    painter = painterResource(WeatherMapper.getWeatherIconRes(item.weatherCode, true)),
                                    contentDescription = null,
                                    modifier = Modifier.size(28.dp)
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("${item.temperature}°", color = Color.White, fontWeight = FontWeight.Bold)
                                if (item.precipitationProb > 0) {
                                    Text("${item.precipitationProb}%", color = Color(0xFF38BDF8), fontSize = 11.sp)
                                }
                            }
                        }
                    }
                }
            }
        }

        if (weather.daily.isNotEmpty()) {
            item {
                Text(
                    "Prognoza 7-dniowa",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        weather.daily.forEach { day ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = day.dayName,
                                    color = Color.White,
                                    fontWeight = FontWeight.Medium,
                                    modifier = Modifier.width(64.dp)
                                )
                                Image(
                                    painter = painterResource(WeatherMapper.getWeatherIconRes(day.weatherCode, true)),
                                    contentDescription = null,
                                    modifier = Modifier.size(26.dp)
                                )
                                Text(
                                    text = "${day.tempMax}° / ${day.tempMin}°",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        item {
            Text(
                "Nadchodzące wydarzenia z kalendarza",
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 16.sp
            )
            Spacer(modifier = Modifier.height(8.dp))
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (events.isEmpty()) {
                        Text("Brak zaplanowanych wydarzeń w najbliższym czasie.", color = Color(0xFF94A3B8), fontSize = 13.sp)
                    } else {
                        events.forEach { ev ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(ev.title, color = Color.White, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                                Text(ev.countdownText, color = Color(0xFF38BDF8), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(modifier = Modifier.height(24.dp)) }
    }
}

private class RadarJsBridge(
    private val onStatusUpdate: (String) -> Unit
) {
    @JavascriptInterface
    fun onTimeChanged(label: String) {
        onStatusUpdate(label)
    }
}

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RadarTabContent(
    padding: PaddingValues,
    latitude: Double,
    longitude: Double,
    cityName: String
) {
    var selectedOffsetMinutes by remember { mutableStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }
    var jsStatusText by remember { mutableStateOf<String?>(null) }

    val timeFormatter = remember {
        DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    }

    val headerTimeLabel = remember(selectedOffsetMinutes) {
        val targetInstant = Instant.now().plusSeconds(selectedOffsetMinutes * 60L)
        val formattedTime = timeFormatter.format(targetInstant)
        val relText = when {
            selectedOffsetMinutes == 0 -> "Teraz (na żywo)"
            selectedOffsetMinutes < 0 -> "${selectedOffsetMinutes} min (wstecz)"
            else -> "+${selectedOffsetMinutes} min (prognoza)"
        }
        "$formattedTime • $relText"
    }

    fun applyOffsetToMap(minutes: Int) {
        val clamped = minutes.coerceIn(-60, 60)
        selectedOffsetMinutes = clamped
        webViewRef?.evaluateJavascript("window.setTimelineOffset($clamped);", null)
    }

    LaunchedEffect(isPlaying) {
        if (isPlaying) {
            while (isPlaying) {
                delay(550L)
                val next = if (selectedOffsetMinutes + 10 <= 60) {
                    selectedOffsetMinutes + 10
                } else {
                    -60
                }
                applyOffsetToMap(next)
            }
        }
    }

    val radarHtml = remember(latitude, longitude, cityName) {
        buildLeafletRadarAndForecastHtml(latitude, longitude, cityName)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 12.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f)
                .clip(RoundedCornerShape(20.dp))
                .background(Color(0xFF2B2B2B))
        ) {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { ctx ->
                    WebView(ctx).apply {
                        layoutParams = ViewGroup.LayoutParams(
                            ViewGroup.LayoutParams.MATCH_PARENT,
                            ViewGroup.LayoutParams.MATCH_PARENT
                        )
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        settings.cacheMode = WebSettings.LOAD_DEFAULT
                        settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                        settings.userAgentString = "MojZegarPogodaAndroid/1.7 (https://github.com/coccolino86-cmyk/MojZegarPogoda)"
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        addJavascriptInterface(
                            RadarJsBridge { info ->
                                post { jsStatusText = info }
                            },
                            "AndroidRadar"
                        )
                        loadDataWithBaseURL("https://pl.mojzegarpogoda.app/", radarHtml, "text/html", "UTF-8", null)
                        webViewRef = this
                    }
                },
                update = { view ->
                    webViewRef = view
                }
            )
        }

        Spacer(modifier = Modifier.height(10.dp))

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
            shape = RoundedCornerShape(18.dp)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = headerTimeLabel,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = jsStatusText ?: "Radar na żywo",
                        color = Color(0xFFBAE6FD),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { isPlaying = !isPlaying },
                        contentPadding = PaddingValues(0.dp),
                        modifier = Modifier.size(38.dp)
                    ) {
                        Text(
                            text = if (isPlaying) "⏸" else "▶",
                            color = Color(0xFF38BDF8),
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }

                    Slider(
                        value = selectedOffsetMinutes.toFloat(),
                        onValueChange = { raw ->
                            isPlaying = false
                            val snapped5 = ((raw / 5f).roundToInt() * 5).coerceIn(-60, 60)
                            if (snapped5 != selectedOffsetMinutes) {
                                applyOffsetToMap(snapped5)
                            }
                        },
                        valueRange = -60f..60f,
                        colors = SliderDefaults.colors(
                            thumbColor = Color(0xFF38BDF8),
                            activeTrackColor = Color(0xFF0284C7),
                            inactiveTrackColor = Color(0xFF334155)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    val quickButtons = listOf(
                        -60 to "-1h",
                        -30 to "-30m",
                        0 to "Teraz",
                        30 to "+30m",
                        60 to "+1h"
                    )
                    quickButtons.forEach { (targetMin, label) ->
                        val isSelected = selectedOffsetMinutes == targetMin
                        Button(
                            onClick = {
                                isPlaying = false
                                applyOffsetToMap(targetMin)
                            },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isSelected) Color(0xFF0284C7) else Color(0xFF0F172A),
                                contentColor = if (isSelected) Color.White else Color(0xFFCBD5E1)
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .height(36.dp)
                        ) {
                            Text(
                                text = label,
                                fontSize = 12.sp,
                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

private fun buildLeafletRadarAndForecastHtml(lat: Double, lon: Double, cityName: String): String {
    val safeCity = cityName.replace("'", "")
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <style>
            html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #2b2b2b; }
            .leaflet-control-attribution { display: none !important; }
            .dark-gray-osm {
              filter: grayscale(100%) invert(86%) contrast(130%) brightness(92%);
            }
            .pulse-marker {
              width: 13px; height: 13px; background: #38bdf8; border: 2px solid #ffffff; border-radius: 50%;
              box-shadow: 0 0 0 0 rgba(56, 189, 248, 0.9); animation: pulseRing 2s infinite;
            }
            @keyframes pulseRing {
              0% { box-shadow: 0 0 0 0 rgba(56, 189, 248, 0.9); }
              70% { box-shadow: 0 0 0 14px rgba(56, 189, 248, 0); }
              100% { box-shadow: 0 0 0 0 rgba(56, 189, 248, 0); }
            }
            .dbz-footer {
              position: absolute; bottom: 0; left: 0; right: 0; z-index: 1000;
              background: rgba(20, 20, 22, 0.92);
              padding: 4px 10px 5px 10px;
              font-family: sans-serif;
              pointer-events: none;
            }
            .dbz-labels {
              display: flex; justify-content: space-between;
              color: #e2e8f0; font-size: 10px; font-weight: 600; margin-bottom: 3px;
            }
            .dbz-gradient {
              height: 5px; width: 100%; border-radius: 3px;
              background: linear-gradient(90deg, #4f46e5 0%, #0ea5e9 25%, #10b981 50%, #eab308 75%, #ef4444 100%);
            }
            .legend-pill {
              position: absolute; top: 10px; right: 10px; z-index: 1000;
              background: rgba(20, 20, 22, 0.85); border: 1px solid rgba(255,255,255,0.16);
              border-radius: 8px; padding: 4px 8px; color: #f8fafc; font-family: sans-serif;
              font-size: 10px; line-height: 1.4; pointer-events: none;
            }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <div class="legend-pill">
            <div>💧 Deszcz (gładka chmura)</div>
            <div>❄️ Śnieg (śnieżynki w chmurze)</div>
            <div>⚡ Burza (błyskawice w chmurze)</div>
          </div>
          <div class="dbz-footer">
            <div class="dbz-labels">
              <span>dBZ</span>
              <span>0</span>
              <span>20</span>
              <span>30</span>
              <span>40</span>
              <span>50</span>
              <span>60</span>
            </div>
            <div class="dbz-gradient"></div>
          </div>
          <script>
            var map = L.map('map', { zoomControl: true, minZoom: 4, maxZoom: 10 }).setView([$lat, $lon], 6);
            L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', {
              maxZoom: 19,
              className: 'dark-gray-osm'
            }).addTo(map);

            var userIcon = L.divIcon({
              className: '',
              html: '<div class="pulse-marker"></div>',
              iconSize: [13, 13],
              iconAnchor: [6, 6]
            });
            L.marker([$lat, $lon], { icon: userIcon, zIndexOffset: 900 }).addTo(map).bindPopup('$safeCity');

            var regionRefs = [
              { lat: ($lat).toFixed(2), lon: ($lon).toFixed(2) },
              { lat: '54.4', lon: '18.6' },
              { lat: '53.4', lon: '14.6' },
              { lat: '53.8', lon: '20.5' },
              { lat: '53.1', lon: '23.2' },
              { lat: '52.4', lon: '16.9' },
              { lat: '52.2', lon: '21.0' },
              { lat: '51.1', lon: '17.0' },
              { lat: '50.1', lon: '19.9' },
              { lat: '49.3', lon: '19.9' },
              { lat: '52.5', lon: '13.4' },
              { lat: '50.1', lon: '14.4' }
            ];
            var regionForecasts = [];
            var currentOffsetMin = 0;
            var radarFrames = [];
            var activeRadarLayer = null;
            var activeFrameUrl = '';
            // Wektor wiatru sterującego (km/h oraz kierunek skąd wieje w stopniach)
            var steeringWindSpeedKmh = 32;
            var steeringWindFromDeg = 255;

            function getRegionPhenomenon(tileLat, tileLon, targetEpochSec) {
              if (!regionForecasts.length) return 'rain';
              var nearestIdx = 0;
              var nearestDist = Infinity;
              for (var i = 0; i < regionRefs.length; i++) {
                var dLat = parseFloat(regionRefs[i].lat) - tileLat;
                var dLon = parseFloat(regionRefs[i].lon) - tileLon;
                var dist = dLat * dLat + dLon * dLon;
                if (dist < nearestDist) { nearestDist = dist; nearestIdx = i; }
              }
              var pt = regionForecasts[nearestIdx];
              if (!pt || !pt.minutely_15 || !pt.minutely_15.time) return 'rain';
              var times = pt.minutely_15.time;
              var bestIdx = 0;
              var bestDiff = Infinity;
              for (var j = 0; j < times.length; j++) {
                var diff = Math.abs(times[j] - targetEpochSec);
                if (diff < bestDiff) { bestDiff = diff; bestIdx = j; }
              }
              var code = pt.minutely_15.weather_code[bestIdx];
              var snow = pt.minutely_15.snowfall[bestIdx] || 0;
              var temp = pt.minutely_15.temperature_2m ? pt.minutely_15.temperature_2m[bestIdx] : 2;
              if (code >= 95) return 'storm';
              if (snow > 0.01 || (code >= 71 && code <= 77) || code === 85 || code === 86 || temp <= 0.5) {
                return 'snow';
              }
              return 'rain';
            }

            var StyledRadarGridLayer = L.GridLayer.extend({
              initialize: function(frameUrl, targetEpochSec, options) {
                this._frameUrl = frameUrl;
                this._targetEpochSec = targetEpochSec;
                L.setOptions(this, options);
              },
              createTile: function(coords, done) {
                var tile = document.createElement('canvas');
                var size = this.getTileSize();
                tile.width = size.x;
                tile.height = size.y;
                var ctx = tile.getContext('2d');

                var maxNative = 7;
                var z = coords.z;
                var x = coords.x;
                var y = coords.y;
                var sx = 0, sy = 0, sw = 256, sh = 256;

                if (z > maxNative) {
                  var scale = Math.pow(2, z - maxNative);
                  var nz = maxNative;
                  var nx = Math.floor(x / scale);
                  var ny = Math.floor(y / scale);
                  sw = 256 / scale;
                  sh = 256 / scale;
                  sx = (x % scale) * sw;
                  sy = (y % scale) * sh;
                  z = nz; x = nx; y = ny;
                }

                var n = Math.pow(2, coords.z);
                var tileLon = (coords.x + 0.5) / n * 360 - 180;
                var latRad = Math.atan(Math.sinh(Math.PI * (1 - 2 * (coords.y + 0.5) / n)));
                var tileLat = latRad * 180 / Math.PI;
                var phen = getRegionPhenomenon(tileLat, tileLon, this._targetEpochSec);

                var url = this._frameUrl
                  .replace('{z}', z)
                  .replace('{x}', x)
                  .replace('{y}', y);

                var img = new Image();
                img.crossOrigin = 'Anonymous';
                img.onload = function() {
                  ctx.clearRect(0, 0, size.x, size.y);
                  ctx.drawImage(img, sx, sy, sw, sh, 0, 0, size.x, size.y);

                  if (phen === 'snow' || phen === 'storm') {
                    ctx.save();
                    ctx.globalCompositeOperation = 'source-atop';
                    ctx.fillStyle = 'rgba(255, 255, 255, 0.88)';
                    ctx.font = 'bold 11px sans-serif';
                    ctx.textAlign = 'center';
                    ctx.textBaseline = 'middle';
                    var glyph = phen === 'snow' ? '❄' : '⚡';
                    var step = 22;
                    for (var py = 11; py < size.y; py += step) {
                      var rowShift = ((py / step) % 2 === 0) ? 0 : step / 2;
                      for (var px = 11 + rowShift; px < size.x; px += step) {
                        ctx.fillText(glyph, px, py);
                      }
                    }
                    ctx.restore();
                  }
                  done(null, tile);
                };
                img.onerror = function() {
                  done(null, tile);
                };
                img.src = url;
                return tile;
              }
            });

            // Dynamiczne przesunięcie warstwy chmur w przyszłość (+5m .. +60m) zgodnie z kierunkiem frontu
            function applyFutureCloudAdvection(layer, futureMinutes) {
              if (!layer || !layer.getContainer) return;
              var container = layer.getContainer();
              if (!container) return;
              if (futureMinutes <= 0) {
                container.style.transition = 'transform 0.15s ease-out';
                container.style.transform = 'translate3d(0px, 0px, 0px)';
                return;
              }
              // Przeliczamy przesunięcie w kilometrach na piksele dla aktualnego zoomu mapy
              var hours = futureMinutes / 60.0;
              var distKm = steeringWindSpeedKmh * hours * 1.45;
              var moveToRad = ((steeringWindFromDeg + 180) % 360) * Math.PI / 180.0;
              var dEastKm = distKm * Math.sin(moveToRad);
              var dNorthKm = distKm * Math.cos(moveToRad);

              var zoom = map.getZoom();
              var metersPerPixel = 156543.03392 * Math.cos($lat * Math.PI / 180.0) / Math.pow(2, zoom);
              var dxPx = (dEastKm * 1000.0) / metersPerPixel;
              var dyPx = -(dNorthKm * 1000.0) / metersPerPixel;

              container.style.transition = 'transform 0.18s linear';
              container.style.transform = 'translate3d(' + dxPx.toFixed(1) + 'px, ' + dyPx.toFixed(1) + 'px, 0px)';
            }

            function renderRadarAt(offsetMinutes) {
              if (!radarFrames.length) return;
              var nowEpoch = Math.floor(Date.now() / 1000);
              var targetEpoch = nowEpoch + (offsetMinutes * 60);

              // Dla przeszłości (-60m .. 0m) wybieramy historyczną klatkę radaru;
              // dla przyszłości (0m .. +60m) bierzemy najnowszą klatkę "Teraz" i przesuwamy ją wektorem frontu!
              var lookupEpoch = offsetMinutes <= 0 ? targetEpoch : nowEpoch;
              var bestIdx = 0;
              var bestDiff = Infinity;
              for (var i = 0; i < radarFrames.length; i++) {
                var diff = Math.abs(radarFrames[i].time - lookupEpoch);
                if (diff < bestDiff) { bestDiff = diff; bestIdx = i; }
              }
              var frameUrl = radarFrames[bestIdx].url;

              if (frameUrl !== activeFrameUrl || !activeRadarLayer) {
                activeFrameUrl = frameUrl;
                var newLayer = new StyledRadarGridLayer(frameUrl, targetEpoch, {
                  opacity: 0.84,
                  zIndex: 20
                });
                newLayer.addTo(map);
                if (activeRadarLayer) {
                  var oldLayer = activeRadarLayer;
                  setTimeout(function() { map.removeLayer(oldLayer); }, 150);
                }
                activeRadarLayer = newLayer;
              }
              applyFutureCloudAdvection(activeRadarLayer, offsetMinutes);
            }

            map.on('zoomend moveend', function() {
              if (currentOffsetMin > 0 && activeRadarLayer) {
                applyFutureCloudAdvection(activeRadarLayer, currentOffsetMin);
              }
            });

            window.setTimelineOffset = function(offsetMinutes) {
              currentOffsetMin = offsetMinutes;
              renderRadarAt(offsetMinutes);
              if (window.AndroidRadar) {
                var modeLabel = offsetMinutes < 0
                  ? 'Historia ' + offsetMinutes + 'm'
                  : (offsetMinutes === 0 ? 'Chmury na żywo' : 'Ruch frontu +' + offsetMinutes + 'm');
                window.AndroidRadar.onTimeChanged(modeLabel);
              }
            };

            fetch('https://api.rainviewer.com/public/weather-maps.json')
              .then(function(r) { return r.json(); })
              .then(function(data) {
                var host = data.host || 'https://tilecache.rainviewer.com';
                var past = (data.radar && data.radar.past) ? data.radar.past.slice(-8) : [];
                var nowcast = (data.radar && data.radar.nowcast) ? data.radar.nowcast : [];
                var all = past.concat(nowcast);
                radarFrames = all.map(function(f) {
                  return {
                    time: f.time,
                    url: host + f.path + '/256/{z}/{x}/{y}/4/1_1.png'
                  };
                });
                window.setTimelineOffset(currentOffsetMin);
              })
              .catch(function(e) { console.error(e); });

            var lats = regionRefs.map(function(p) { return p.lat; }).join(',');
            var lons = regionRefs.map(function(p) { return p.lon; }).join(',');
            var meteoUrl = 'https://api.open-meteo.com/v1/forecast?latitude=' + lats + '&longitude=' + lons +
              '&current=wind_speed_10m,wind_direction_10m&minutely_15=temperature_2m,precipitation,snowfall,weather_code&timeformat=unixtime&past_minutely_15=4&forecast_minutely_15=6';

            fetch(meteoUrl)
              .then(function(r) { return r.json(); })
              .then(function(json) {
                regionForecasts = Array.isArray(json) ? json : [json];
                if (regionForecasts[0] && regionForecasts[0].current) {
                  var ws = regionForecasts[0].current.wind_speed_10m;
                  var wd = regionForecasts[0].current.wind_direction_10m;
                  if (ws && ws > 5) steeringWindSpeedKmh = ws;
                  if (typeof wd === 'number') steeringWindFromDeg = wd;
                }
                window.setTimelineOffset(currentOffsetMin);
              })
              .catch(function(e) { console.error(e); });
          </script>
        </body>
        </html>
    """.trimIndent()
}

@SuppressLint("MissingPermission")
private fun getLastKnownCoordinates(context: Context): Pair<Double, Double> {
    val defaultCoords = 51.9356 to 15.5062
    val hasPermission = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    if (!hasPermission) return defaultCoords
    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = lm.getProviders(true)
        var bestLocation: android.location.Location? = null
        for (provider in providers) {
            val l = lm.getLastKnownLocation(provider) ?: continue
            if (bestLocation == null || l.accuracy < bestLocation.accuracy) { bestLocation = l }
        }
        if (bestLocation != null) { bestLocation.latitude to bestLocation.longitude } else { defaultCoords }
    } catch (_: Exception) { defaultCoords }
}

private fun openExternalWindyApp(context: Context, lat: Double, lon: Double) {
    val pm = context.packageManager
    val windyAppIntent = pm.getLaunchIntentForPackage("com.windyty.android")
    try {
        if (windyAppIntent != null) {
            windyAppIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(windyAppIntent)
        } else {
            val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.windy.com/$lat/$lon?$lat,$lon,8")).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(webIntent)
        }
    } catch (_: Exception) { }
}

@Composable
fun InfoCard(label: String, value: String, modifier: Modifier = Modifier) {
    Card(
        modifier = modifier,
        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
        shape = RoundedCornerShape(16.dp)
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp)
            Spacer(modifier = Modifier.height(4.dp))
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.sp, maxLines = 1)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WidgetSettingsBottomSheet(
    settings: WidgetSettings,
    fontScale: Float,
    onDismiss: () -> Unit,
    onFontScaleChanged: (Float) -> Unit,
    onSettingsChanged: (WidgetSettings) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF0F172A)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Personalizacja widżetu", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)

            Column {
                Text("Przezroczystość tła widżetu: ${(settings.backgroundAlpha * 100).toInt()}%", color = Color(0xFFCBD5E1), fontSize = 14.sp)
                Slider(value = settings.backgroundAlpha, onValueChange = { onSettingsChanged(settings.copy(backgroundAlpha = it)) }, valueRange = 0f..0.95f)
            }

            Column {
                Text("Wielkość czcionki widżetu: ${(fontScale * 100).toInt()}%", color = Color(0xFFCBD5E1), fontSize = 14.sp)
                Slider(value = fontScale, onValueChange = { onFontScaleChanged(it) }, valueRange = 0.85f..1.40f)
            }

            SettingSwitch("Ciemna czcionka (na bardzo jasne tapety)", settings.useDarkText) { onSettingsChanged(settings.copy(useDarkText = it)) }
            SettingSwitch("Nocny auto-kontrast tła", settings.autoNightContrast) { onSettingsChanged(settings.copy(autoNightContrast = it)) }
            SettingSwitch("Jakość powietrza (AQI Smog)", settings.showAirQuality) { onSettingsChanged(settings.copy(showAirQuality = it)) }
            SettingSwitch("Inteligentna podpowiedź pogodowa", settings.showSmartHint) { onSettingsChanged(settings.copy(showSmartHint = it)) }
            SettingSwitch("Polskie imieniny i święta", settings.showNameDay) { onSettingsChanged(settings.copy(showNameDay = it)) }

            Spacer(modifier = Modifier.height(24.dp))
        }
    }
}

@Composable
fun SettingSwitch(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
