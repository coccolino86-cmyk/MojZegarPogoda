package pl.mojzegarpogoda.app

import android.Manifest
import android.content.ContentUris
import android.content.Intent
import android.os.Bundle
import android.provider.AlarmClock
import android.provider.CalendarContract
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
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
import androidx.glance.appwidget.updateAll
import kotlinx.coroutines.launch
import pl.mojzegarpogoda.app.data.*
import pl.mojzegarpogoda.app.util.PolishCalendarHelper
import pl.mojzegarpogoda.app.util.WeatherMapper
import pl.mojzegarpogoda.app.widget.TransparentWeatherWidget
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                WeatherDashboardScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherDashboardScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settingsRepo = remember { SettingsRepository(context) }
    val weatherRepo = remember { WeatherRepository(context) }
    val deviceRepo = remember { DeviceInfoRepository(context) }

    val settings by settingsRepo.settingsFlow.collectAsState(initial = WidgetSettings())
    var weather by remember { mutableStateOf(WeatherState()) }
    var isRefreshing by remember { mutableStateOf(false) }
    var showSettingsSheet by remember { mutableStateOf(false) }

    val nextAlarm = remember { deviceRepo.getNextAlarmTime() }
    val upcomingEvents = remember { mutableStateOf(deviceRepo.getUpcomingEvents(limit = 5)) }

    fun syncAll() {
        scope.launch {
            isRefreshing = true
            weather = weatherRepo.fetchAndCacheWeather()
            upcomingEvents.value = deviceRepo.getUpcomingEvents(limit = 5)
            TransparentWeatherWidget().updateAll(context)
            isRefreshing = false
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        syncAll()
    }

    LaunchedEffect(Unit) {
        weather = settingsRepo.getCachedWeather()
        permissionLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION,
                Manifest.permission.READ_CALENDAR
            )
        )
    }

    val bgBrush = Brush.verticalGradient(
        colors = listOf(Color(0xFF0F172A), Color(0xFF1E293B), Color(0xFF090D16))
    )

    Scaffold(
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Transparent),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Rounded.LocationOn,
                            contentDescription = null,
                            tint = Color(0xFF38BDF8),
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Column {
                            Text(
                                text = weather.cityName,
                                fontSize = 18.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                            Text(
                                text = "Aktualizacja: ${weather.lastUpdated}",
                                fontSize = 11.sp,
                                color = Color(0xFF94A3B8)
                            )
                        }
                    }
                },
                actions = {
                    IconButton(onClick = { syncAll() }) {
                        if (isRefreshing) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = Color(0xFF38BDF8)
                            )
                        } else {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Odśwież", tint = Color.White)
                        }
                    }
                    IconButton(onClick = { showSettingsSheet = true }) {
                        Icon(Icons.Rounded.Tune, contentDescription = "Ustawienia widżetu", tint = Color.White)
                    }
                }
            )
        }
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(bgBrush)
                .padding(padding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // 1. Główna karta pogody
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(24.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(20.dp)) {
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
                                    fontSize = 16.sp,
                                    color = Color(0xFFE2E8F0)
                                )
                                Text(
                                    text = "Max ${weather.tempMax}° / Min ${weather.tempMin}° • Odczuwalna ${weather.apparentTemperature}°",
                                    fontSize = 13.sp,
                                    color = Color(0xFF94A3B8),
                                    modifier = Modifier.padding(top = 4.dp)
                                )
                            }
                            Image(
                                painter = painterResource(
                                    WeatherMapper.getWeatherIconRes(weather.weatherCode, weather.isDay)
                                ),
                                contentDescription = null,
                                modifier = Modifier.size(88.dp)
                            )
                        }

                        Spacer(Modifier.height(12.dp))
                        Surface(
                            color = Color(0xFF38BDF8).copy(alpha = 0.15f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "💡 ${weather.smartHint}",
                                color = Color(0xFF7DD3FC),
                                fontSize = 13.sp,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                    }
                }
            }

            // 2. Szybkie akcje (Alarm + Kalendarz)
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                context.startActivity(Intent(AlarmClock.ACTION_SHOW_ALARMS))
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.Alarm, contentDescription = null, tint = Color(0xFFFBBF24))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                Text("Następny alarm", fontSize = 11.sp, color = Color(0xFF94A3B8))
                                Text(
                                    text = nextAlarm ?: "Ustaw alarm",
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }

                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                val uri = CalendarContract.CONTENT_URI.buildUpon().appendPath("time").build()
                                context.startActivity(
                                    Intent(Intent.ACTION_VIEW, ContentUris.withAppendedId(uri, System.currentTimeMillis()))
                                )
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Rounded.CalendarMonth, contentDescription = null, tint = Color(0xFF60A5FA))
                            Spacer(Modifier.width(10.dp))
                            Column {
                                val extra = PolishCalendarHelper.getExtraDateLabel()
                                Text(
                                    text = extra.ifEmpty { "Kalendarz" },
                                    fontSize = 11.sp,
                                    color = Color(0xFF94A3B8),
                                    maxLines = 1
                                )
                                Text(
                                    text = LocalDate.now().format(DateTimeFormatter.ofPattern("d MMM", Locale("pl"))),
                                    fontSize = 15.sp,
                                    fontWeight = FontWeight.Bold,
                                    color = Color.White
                                )
                            }
                        }
                    }
                }
            }

            // 3. Szczegółowe parametry (Ciśnienie, Smog AQI, Wilgotność, Wiatr, UV, Słońce)
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Warunki atmosferyczne", fontWeight = FontWeight.Bold, color = Color.White)
                        Row(Modifier.fillMaxWidth()) {
                            DetailItem("Ciśnienie", "${weather.pressureHpa} hPa ${weather.pressureTrend}", Modifier.weight(1f))
                            DetailItem("Jakość powietrza", "AQI ${weather.aqiValue} (${weather.aqiLabel})", Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            DetailItem("Wilgotność", "${weather.humidityPercent}%", Modifier.weight(1f))
                            DetailItem("Wiatr", "${weather.windSpeedKmh} km/h", Modifier.weight(1f))
                        }
                        Row(Modifier.fillMaxWidth()) {
                            DetailItem("Indeks UV / Chmury", "UV ${weather.uvIndex} • ${weather.cloudCoverPercent}%", Modifier.weight(1f))
                            DetailItem("Wschód / Zachód", "${weather.sunrise} / ${weather.sunset}", Modifier.weight(1f))
                        }
                    }
                }
            }

            // 4. Prognoza godzinowa (24h)
            if (weather.hourly.isNotEmpty()) {
                item {
                    Text("Prognoza godzinowa", fontWeight = FontWeight.Bold, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        items(weather.hourly) { hr ->
                            Card(
                                colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(hr.timeLabel, fontSize = 12.sp, color = Color(0xFF94A3B8))
                                    Image(
                                        painter = painterResource(WeatherMapper.getWeatherIconRes(hr.weatherCode, true)),
                                        contentDescription = null,
                                        modifier = Modifier.size(28.dp).padding(vertical = 4.dp)
                                    )
                                    Text("${hr.temperature}°", fontWeight = FontWeight.Bold, color = Color.White)
                                    if (hr.precipitationProb > 0) {
                                        Text("${hr.precipitationProb}%", fontSize = 10.sp, color = Color(0xFF38BDF8))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // 5. Prognoza 7-dniowa
            if (weather.daily.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text("Prognoza na 7 dni", fontWeight = FontWeight.Bold, color = Color.White)
                            weather.daily.forEach { day ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = day.dayName,
                                        color = Color.White,
                                        modifier = Modifier.width(64.dp),
                                        fontWeight = FontWeight.Medium
                                    )
                                    Image(
                                        painter = painterResource(WeatherMapper.getWeatherIconRes(day.weatherCode, true)),
                                        contentDescription = null,
                                        modifier = Modifier.size(26.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = if (day.precipitationProb > 15) "💧 ${day.precipitationProb}%" else "",
                                        color = Color(0xFF38BDF8),
                                        fontSize = 12.sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = "${day.tempMax}°  /  ${day.tempMin}°",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // 6. Nadchodzące wydarzenia z kalendarza
            if (upcomingEvents.value.isNotEmpty()) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White.copy(alpha = 0.08f)),
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text("Najbliższe wydarzenia", fontWeight = FontWeight.Bold, color = Color.White)
                            upcomingEvents.value.forEach { ev ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = ev.formattedTime,
                                        color = Color(0xFF38BDF8),
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(56.dp)
                                    )
                                    Text(
                                        text = ev.title,
                                        color = Color.White,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(
                                        text = ev.countdownText,
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }

    // Panel personalizacji widżetu (Bottom Sheet)
    if (showSettingsSheet) {
        ModalBottomSheet(
            onDismissRequest = { showSettingsSheet = false },
            containerColor = Color(0xFF1E293B)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    "Wygląd widżetu na ekranie głównym",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Column {
                    Text(
                        "Przezroczystość tła: ${(settings.backgroundAlpha * 100).toInt()}%",
                        color = Color(0xFFE2E8F0),
                        fontSize = 14.sp
                    )
                    Slider(
                        value = settings.backgroundAlpha,
                        onValueChange = { v ->
                            scope.launch {
                                settingsRepo.updateSettings { it.copy(backgroundAlpha = v) }
                                TransparentWeatherWidget().updateAll(context)
                            }
                        },
                        valueRange = 0f..0.85f
                    )
                }

                SettingSwitchRow(
                    title = "Ciemna czcionka (na bardzo jasne tapety)",
                    checked = settings.useDarkText
                ) { v ->
                    scope.launch {
                        settingsRepo.updateSettings { it.copy(useDarkText = v) }
                        TransparentWeatherWidget().updateAll(context)
                    }
                }

                SettingSwitchRow(
                    title = "Auto-kontrast po zachodzie słońca",
                    checked = settings.autoNightContrast
                ) { v ->
                    scope.launch {
                        settingsRepo.updateSettings { it.copy(autoNightContrast = v) }
                        TransparentWeatherWidget().updateAll(context)
                    }
                }

                SettingSwitchRow(
                    title = "Pokaż jakość powietrza (AQI / Smog) w 5x3",
                    checked = settings.showAirQuality
                ) { v ->
                    scope.launch {
                        settingsRepo.updateSettings { it.copy(showAirQuality = v) }
                        TransparentWeatherWidget().updateAll(context)
                    }
                }

                SettingSwitchRow(
                    title = "Inteligentna podpowiedź o opadach",
                    checked = settings.showSmartHint
                ) { v ->
                    scope.launch {
                        settingsRepo.updateSettings { it.copy(showSmartHint = v) }
                        TransparentWeatherWidget().updateAll(context)
                    }
                }

                SettingSwitchRow(
                    title = "Polskie imieniny i święta pod datą",
                    checked = settings.showNameDay
                ) { v ->
                    scope.launch {
                        settingsRepo.updateSettings { it.copy(showNameDay = v) }
                        TransparentWeatherWidget().updateAll(context)
                    }
                }

                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun DetailItem(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(label, fontSize = 12.sp, color = Color(0xFF94A3B8))
        Text(value, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun SettingSwitchRow(title: String, checked: Boolean, onCheckedChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(title, color = Color.White, fontSize = 14.sp, modifier = Modifier.weight(1f))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
