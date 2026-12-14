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
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.OpenInNew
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
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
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
import pl.mojzegarpogoda.app.worker.WeatherUpdateWorker
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.TimeUnit

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        schedulePeriodicWeatherUpdates()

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

    private fun schedulePeriodicWeatherUpdates() {
        val workRequest = PeriodicWorkRequestBuilder<WeatherUpdateWorker>(30, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            "WeatherWidgetSyncWork",
            ExistingPeriodicWorkPolicy.KEEP,
            workRequest
        )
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

    var weather by remember { mutableStateOf(settingsRepo.getCachedWeather()) }
    var settings by remember { mutableStateOf(settingsRepo.getSettings()) }
    var fontScale by remember { mutableFloatStateOf(WidgetFontPrefs.getFontScale(context)) }
    var nextAlarm by remember { mutableStateOf(deviceRepo.getNextAlarmTime()) }
    var events by remember { mutableStateOf(deviceRepo.getUpcomingEvents(5)) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = Prognoza, 1 = Radar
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
                                "Podgląd ruchu chmur i opadów na żywo"
                            },
                            fontSize = 12.sp,
                            color = Color(0xFF94A3B8)
                        )
                    }
                },
                actions = {
                    if (selectedTab == 1) {
                        IconButton(onClick = { openExternalWindyApp(context, coords.first, coords.second) }) {
                            Icon(
                                Icons.Default.OpenInNew,
                                contentDescription = "Otwórz w aplikacji Windy",
                                tint = Color(0xFF38BDF8)
                            )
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
                    icon = { Icon(Icons.Default.Cloud, contentDescription = "Prognoza") },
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
                    icon = { Icon(Icons.Default.LocationOn, contentDescription = "Radar na żywo") },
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
                settingsRepo.saveSettings(updated)
                scope.launch {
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

        // Karta główna pogody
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
                                text = "Odczuwalna ${weather.apparentTemperature}°  •  Max ${weather.tempMax}° / Min${weather.tempMin}°",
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

        // Kafelki parametrów
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                InfoCard("Ciśnienie", "${weather.pressureHpa} hPa${weather.pressureTrend}", Modifier.weight(1f))
                InfoCard("Wilgotność", "${weather.humidityPercent}%", Modifier.weight(1f))
                InfoCard("Wiatr", "${weather.windSpeedKmh} km/h", Modifier.weight(1f))
                InfoCard("Jakość (AQI)", "${weather.aqiValue} (${weather.aqiLabel})", Modifier.weight(1f))
            }
        }

        // Imieniny, Słońce i Budzik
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

        // Prognoza godzinowa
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

        // Prognoza 7-dniowa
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
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Image(
                                        painter = painterResource(WeatherMapper.getWeatherIconRes(day.weatherCode, true)),
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    if (day.precipitationProbMax > 10) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("${day.precipitationProbMax}%", color = Color(0xFF38BDF8), fontSize = 12.sp)
                                    }
                                }
                                Text(
                                    text = "${day.tempMax}° /${day.tempMin}°",
                                    color = Color.White,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // Wydarzenia z kalendarza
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

@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RadarTabContent(
    padding: PaddingValues,
    latitude: Double,
    longitude: Double,
    cityName: String
) {
    val layers = listOf(
        "radar" to "Opady (Radar)",
        "clouds" to "Chmury",
        "wind" to "Wiatr",
        "temp" to "Temp."
    )
    var selectedOverlay by remember { mutableStateOf("radar") }

    val embedUrl = remember(latitude, longitude, selectedOverlay) {
        "https://embed.windy.com/embed2.html?lat=$latitude&lon=$longitude&detailLat=$latitude&detailLon=$longitude" +
            "&width=650&height=650&zoom=7&level=surface&overlay=$selectedOverlay&product=ecmwf" +
            "&menu=&message=true&marker=true&calendar=now&pressure=true&type=map&location=coordinates" +
            "&detail=&metricWind=km%2Fh&metricTemp=%C2%B0C&radarRange=-1"
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .padding(horizontal = 12.dp)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            layers.forEach { (key, label) ->
                val isSelected = selectedOverlay == key
                FilterChip(
                    selected = isSelected,
                    onClick = { selectedOverlay = key },
                    label = {
                        Text(
                            text = label,
                            fontSize = 12.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    },
                    modifier = Modifier.weight(1f),
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFF0284C7),
                        selectedLabelColor = Color.White,
                        containerColor = Color(0xFF1E293B),
                        labelColor = Color(0xFFCBD5E1)
                    )
                )
            }
        }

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
                        settings.useWideViewPort = true
                        settings.loadWithOverviewMode = true
                        webChromeClient = WebChromeClient()
                        webViewClient = WebViewClient()
                        loadUrl(embedUrl)
                    }
                },
                update = { webView ->
                    if (webView.url != embedUrl) {
                        webView.loadUrl(embedUrl)
                    }
                }
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Pinezka wskazuje: $cityName • Użyj przycisków na dole mapy, aby odtworzyć ruch chmur.",
            color = Color(0xFF94A3B8),
            fontSize = 11.sp,
            modifier = Modifier.padding(bottom = 6.dp)
        )
    }
}

@SuppressLint("MissingPermission")
private fun getLastKnownCoordinates(context: Context): Pair<Double, Double> {
    val defaultCoords = 51.9356 to 15.5062 // Zielona Góra
    val hasPermission = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.ACCESS_COARSE_LOCATION
    ) == PackageManager.PERMISSION_GRANTED
    if (!hasPermission) return defaultCoords

    return try {
        val lm = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager
        val providers = lm.getProviders(true)
        var bestLocation: android.location.Location? = null
        for (provider in providers) {
            val l = lm.getLastKnownLocation(provider) ?: continue
            if (bestLocation == null || l.accuracy < bestLocation.accuracy) {
                bestLocation = l
            }
        }
        if (bestLocation != null) {
            bestLocation.latitude to bestLocation.longitude
        } else {
            defaultCoords
        }
    } catch (_: Exception) {
        defaultCoords
    }
}

private fun openExternalWindyApp(context: Context, lat: Double, lon: Double) {
    val pm = context.packageManager
    val windyAppIntent = pm.getLaunchIntentForPackage("com.windyty.android")
    try {
        if (windyAppIntent != null) {
            windyAppIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(windyAppIntent)
        } else {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.windy.com/$lat/$lon?$lat,$lon,8")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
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
                Text(
                    "Przezroczystość tła widżetu: ${(settings.backgroundAlpha * 100).toInt()}%",
                    color = Color(0xFFCBD5E1),
                    fontSize = 14.sp
                )
                Slider(
                    value = settings.backgroundAlpha,
                    onValueChange = { onSettingsChanged(settings.copy(backgroundAlpha = it)) },
                    valueRange = 0f..0.85f
                )
            }

            Column {
                Text(
                    "Wielkość czcionki widżetu: ${(fontScale * 100).toInt()}%",
                    color = Color(0xFFCBD5E1),
                    fontSize = 14.sp
                )
                Slider(
                    value = fontScale,
                    onValueChange = { onFontScaleChanged(it) },
                    valueRange = 0.85f..1.40f
                )
            }

            SettingSwitch("Ciemna czcionka (na bardzo jasne tapety)", settings.useDarkText) {
                onSettingsChanged(settings.copy(useDarkText = it))
            }
            SettingSwitch("Nocny auto-kontrast tła", settings.autoNightContrast) {
                onSettingsChanged(settings.copy(autoNightContrast = it))
            }
            SettingSwitch("Jakość powietrza (AQI Smog)", settings.showAirQuality) {
                onSettingsChanged(settings.copy(showAirQuality = it))
            }
            SettingSwitch("Inteligentna podpowiedź pogodowa", settings.showSmartHint) {
                onSettingsChanged(settings.copy(showSmartHint = it))
            }
            SettingSwitch("Polskie imieniny i święta", settings.showNameDay) {
                onSettingsChanged(settings.copy(showNameDay = it))
            }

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
