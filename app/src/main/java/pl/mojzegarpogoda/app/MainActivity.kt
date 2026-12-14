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
                                "Mapa Polski + animowany radar opadów i śniegu"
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
    private val onFramesLoaded: (List<Long>, Int) -> Unit
) {
    @JavascriptInterface
    fun onRadarReady(timestampsCsv: String, nowIndex: Int) {
        val list = timestampsCsv.split(",").mapNotNull { it.trim().toLongOrNull() }
        onFramesLoaded(list, nowIndex)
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
    var frameTimestamps by remember { mutableStateOf<List<Long>>(emptyList()) }
    var nowFrameIndex by remember { mutableStateOf(0) }
    var currentFrameIndex by remember { mutableStateOf(0) }
    var isPlaying by remember { mutableStateOf(false) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val timeFormatter = remember {
        DateTimeFormatter.ofPattern("HH:mm").withZone(ZoneId.systemDefault())
    }

    LaunchedEffect(isPlaying, frameTimestamps) {
        if (isPlaying && frameTimestamps.isNotEmpty()) {
            while (isPlaying) {
                delay(550L)
                val nextIdx = if (currentFrameIndex + 1 < frameTimestamps.size) {
                    currentFrameIndex + 1
                } else {
                    nowFrameIndex.coerceIn(0, frameTimestamps.lastIndex)
                }
                currentFrameIndex = nextIdx
                webViewRef?.evaluateJavascript("window.setRadarFrame($nextIdx);", null)
            }
        }
    }

    val currentFrameInfo = remember(frameTimestamps, currentFrameIndex, nowFrameIndex) {
        if (frameTimestamps.isEmpty()) {
            "Ładowanie mapy i radaru..."
        } else {
            val safeIdx = currentFrameIndex.coerceIn(0, frameTimestamps.lastIndex)
            val safeNow = nowFrameIndex.coerceIn(0, frameTimestamps.lastIndex)
            val ts = frameTimestamps[safeIdx]
            val nowTs = frameTimestamps[safeNow]
            val timeStr = timeFormatter.format(Instant.ofEpochSecond(ts))
            val diffMin = ((ts - nowTs) / 60L).toInt()
            val relLabel = when {
                diffMin == 0 -> "Teraz"
                diffMin > 0 -> "+${diffMin} min (prognoza)"
                else -> "${diffMin} min (historia)"
            }
            "$timeStr • $relLabel"
        }
    }

    val radarHtml = remember(latitude, longitude, cityName) {
        buildLeafletRainViewerHtml(latitude, longitude, cityName)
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
                .background(Color(0xFF1E293B))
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
                        settings.userAgentString = "MojZegarPogodaAndroid/1.1 (https://github.com)"
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        addJavascriptInterface(
                            RadarJsBridge { list, nowIdx ->
                                post {
                                    frameTimestamps = list
                                    nowFrameIndex = nowIdx.coerceIn(0, (list.size - 1).coerceAtLeast(0))
                                    currentFrameIndex = nowFrameIndex
                                }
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
                        text = currentFrameInfo,
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "🌧️ Deszcz  ❄️ Śnieg  ⛈️ Burza",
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

                    val maxIndex = (frameTimestamps.size - 1).coerceAtLeast(1)
                    Slider(
                        value = currentFrameIndex.coerceIn(0, maxIndex).toFloat(),
                        onValueChange = { raw ->
                            isPlaying = false
                            val idx = raw.roundToInt().coerceIn(0, maxIndex)
                            if (idx != currentFrameIndex) {
                                currentFrameIndex = idx
                                webViewRef?.evaluateJavascript("window.setRadarFrame($idx);", null)
                            }
                        },
                        valueRange = 0f..maxIndex.toFloat(),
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
                    val quickOffsetsMin = listOf(
                        -60 to "-1h",
                        0 to "Teraz",
                        20 to "+20m",
                        40 to "+40m",
                        60 to "+1h"
                    )
                    quickOffsetsMin.forEach { (offsetMin, label) ->
                        val targetIdx = if (frameTimestamps.isNotEmpty()) {
                            val nowTs = frameTimestamps[nowFrameIndex.coerceIn(0, frameTimestamps.lastIndex)]
                            val targetTs = nowTs + offsetMin * 60L
                            frameTimestamps.indices.minByOrNull { kotlin.math.abs(frameTimestamps[it] - targetTs) } ?: nowFrameIndex
                        } else {
                            0
                        }
                        val isSelected = frameTimestamps.isNotEmpty() && currentFrameIndex == targetIdx

                        Button(
                            onClick = {
                                isPlaying = false
                                currentFrameIndex = targetIdx
                                webViewRef?.evaluateJavascript("window.setRadarFrame($targetIdx);", null)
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

private fun buildLeafletRainViewerHtml(lat: Double, lon: Double, cityName: String): String {
    val safeCity = cityName.replace("'", "")
    return """
        <!DOCTYPE html>
        <html>
        <head>
          <meta name="viewport" content="width=device-width, initial-scale=1.0, maximum-scale=1.0, user-scalable=no" />
          <link rel="stylesheet" href="https://unpkg.com/leaflet@1.9.4/dist/leaflet.css" />
          <script src="https://unpkg.com/leaflet@1.9.4/dist/leaflet.js"></script>
          <style>
            html, body, #map { margin: 0; padding: 0; width: 100%; height: 100%; background: #1e293b; }
            .leaflet-control-attribution { display: none !important; }
            .base-map-tiles { filter: invert(90%) hue-rotate(180deg) brightness(95%) contrast(115%); }
            .radar-tile-layer { transition: opacity 0.25s ease-in-out; }
            .pulse-marker {
              width: 14px; height: 14px; background: #38bdf8; border: 2px solid #ffffff; border-radius: 50%;
              box-shadow: 0 0 0 0 rgba(56, 189, 248, 0.85); animation: pulseRing 2s infinite;
            }
            @keyframes pulseRing {
              0% { box-shadow: 0 0 0 0 rgba(56, 189, 248, 0.85); }
              70% { box-shadow: 0 0 0 14px rgba(56, 189, 248, 0); }
              100% { box-shadow: 0 0 0 0 rgba(56, 189, 248, 0); }
            }
            .legend-box {
              position: absolute; top: 10px; right: 10px; z-index: 1000;
              background: rgba(15, 23, 42, 0.85); border: 1px solid rgba(148, 163, 184, 0.35);
              border-radius: 10px; padding: 6px 9px; color: #f8fafc; font-family: sans-serif;
              font-size: 11px; line-height: 1.45; pointer-events: none;
            }
            .dot { display: inline-block; width: 8px; height: 8px; border-radius: 50%; margin-right: 5px; }
          </style>
        </head>
        <body>
          <div id="map"></div>
          <div class="legend-box">
            <div><span class="dot" style="background:#38bdf8;"></span>Lekki deszcz / mżawka</div>
            <div><span class="dot" style="background:#a5f3fc;"></span>Śnieg / opad mieszany</div>
            <div><span class="dot" style="background:#facc15;"></span>Ulewa</div>
            <div><span class="dot" style="background:#ef4444;"></span>Burza / grad ⚡</div>
          </div>
          <script>
            var map = L.map('map', { zoomControl: true, minZoom: 4, maxZoom: 10 }).setView([$lat, $lon], 7);
            L.tileLayer('https://tile.openstreetmap.org/{z}/{x}/{y}.png', { maxZoom: 10, className: 'base-map-tiles' }).addTo(map);
            var userIcon = L.divIcon({ className: '', html: '<div class="pulse-marker"></div>', iconSize: [14, 14], iconAnchor: [7, 7] });
            L.marker([$lat, $lon], { icon: userIcon }).addTo(map).bindPopup('$safeCity');
            var radarLayers = [];
            var activeIndex = 0;
            window.setRadarFrame = function(idx) {
              if (!radarLayers.length) return;
              if (idx < 0) idx = 0;
              if (idx >= radarLayers.length) idx = radarLayers.length - 1;
              if (activeIndex !== idx && radarLayers[activeIndex]) { radarLayers[activeIndex].setOpacity(0); }
              activeIndex = idx;
              if (radarLayers[activeIndex]) { radarLayers[activeIndex].setOpacity(0.82); }
            };
            fetch('https://api.rainviewer.com/public/weather-maps.json')
              .then(function(r) { return r.json(); })
              .then(function(data) {
                var host = data.host || 'https://tilecache.rainviewer.com';
                var past = (data.radar && data.radar.past) ? data.radar.past.slice(-6) : [];
                var nowcast = (data.radar && data.radar.nowcast) ? data.radar.nowcast : [];
                var allFrames = past.concat(nowcast);
                var nowIdx = past.length > 0 ? past.length - 1 : 0;
                allFrames.forEach(function(frame, i) {
                  var layer = L.tileLayer(host + frame.path + '/256/{z}/{x}/{y}/2/1_1.png', {
                    tileSize: 256,
                    maxNativeZoom: 7,
                    maxZoom: 10,
                    opacity: (i === nowIdx) ? 0.82 : 0,
                    zIndex: 10 + i,
                    className: 'radar-tile-layer'
                  });
                  layer.addTo(map);
                  radarLayers.push(layer);
                });
                activeIndex = nowIdx;
                var csv = allFrames.map(function(f) { return f.time; }).join(',');
                if (window.AndroidRadar) { window.AndroidRadar.onRadarReady(csv, nowIdx); }
              });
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
