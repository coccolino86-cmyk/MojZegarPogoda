package pl.mojzegarpogoda.app.data

import android.Manifest
import android.app.AlarmManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

class DeviceInfoRepository(private val context: Context) {

    fun getNextAlarmTime(): String? {
        return try {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager
            val nextAlarm = alarmManager?.nextAlarmClock ?: return null
            val triggerMillis = nextAlarm.triggerTime
            val dt = LocalDateTime.ofInstant(
                Instant.ofEpochMilli(triggerMillis),
                ZoneId.systemDefault()
            )
            dt.format(DateTimeFormatter.ofPattern("HH:mm"))
        } catch (_: Exception) {
            null
        }
    }

    fun getUpcomingEvents(limit: Int = 3): List<CalendarEventInfo> {
        val hasPerm = ContextCompat.checkSelfPermission(
            context, Manifest.permission.READ_CALENDAR
        ) == PackageManager.PERMISSION_GRANTED

        if (!hasPerm) return emptyList()

        val now = System.currentTimeMillis()
        val endRange = now + TimeUnit.DAYS.toMillis(7)

        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, endRange)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.ALL_DAY
        )

        val result = mutableListOf<CalendarEventInfo>()
        try {
            context.contentResolver.query(
                builder.build(),
                projection,
                "${CalendarContract.Instances.ALL_DAY} = 0",
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                val titleIdx = cursor.getColumnIndex(CalendarContract.Instances.TITLE)
                val beginIdx = cursor.getColumnIndex(CalendarContract.Instances.BEGIN)

                while (cursor.moveToNext() && result.size < limit) {
                    val title = cursor.getString(titleIdx)?.takeIf { it.isNotBlank() } ?: "Wydarzenie"
                    val begin = cursor.getLong(beginIdx)
                    if (begin < now - 60_000) continue

                    val dt = LocalDateTime.ofInstant(
                        Instant.ofEpochMilli(begin),
                        ZoneId.systemDefault()
                    )
                    val timeStr = dt.format(DateTimeFormatter.ofPattern("HH:mm"))
                    val diffMins = TimeUnit.MILLISECONDS.toMinutes(begin - now).coerceAtLeast(0)

                    val countdown = when {
                        diffMins < 1 -> "teraz"
                        diffMins < 60 -> "za ${diffMins} min"
                        diffMins < 24 * 60 -> {
                            val h = diffMins / 60
                            val m = diffMins % 60
                            if (m > 0) "za ${h} godz. ${m} min" else "za ${h} godz."
                        }
                        else -> dt.format(DateTimeFormatter.ofPattern("dd.MM"))
                    }

                    result.add(
                        CalendarEventInfo(
                            title = title,
                            startTimeMillis = begin,
                            formattedTime = timeStr,
                            countdownText = countdown,
                            isUrgent = diffMins <= 15
                        )
                    )
                }
            }
        } catch (_: Exception) { }

        return result
    }
}
