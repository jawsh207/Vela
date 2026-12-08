/**
 * The Coming up card's data: the next alarm and the next week of calendar events.
 */
package app.vela.launcher.feed

import app.vela.launcher.R
import android.Manifest
import android.app.AlarmManager
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import androidx.core.content.ContextCompat
import app.vela.launcher.data.AgendaItem
import app.vela.launcher.data.AgendaKind
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Collects what comes next: the system's next alarm clock plus the next week of visible calendar
 * events. Calendar access is a runtime permission; without it the card still shows the alarm and
 * offers to connect the calendar.
 */
class AgendaStore(private val context: Context) {

    fun hasCalendarPermission(): Boolean = ContextCompat.checkSelfPermission(
        context,
        Manifest.permission.READ_CALENDAR,
    ) == PackageManager.PERMISSION_GRANTED

    suspend fun load(): List<AgendaItem> = withContext(Dispatchers.IO) {
        buildList {
            nextAlarm()?.let(::add)
            addAll(calendarEvents())
        }.sortedBy { it.startMillis }
    }

    private fun nextAlarm(): AgendaItem? {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return null
        val alarm = runCatching { manager.nextAlarmClock }.getOrNull() ?: return null
        val trigger = alarm.triggerTime
        if (trigger <= System.currentTimeMillis()) return null
        return AgendaItem(
            kind = AgendaKind.ALARM,
            title = context.getString(R.string.next_alarm),
            detail = null,
            startMillis = trigger,
        )
    }

    private fun calendarEvents(): List<AgendaItem> {
        if (!hasCalendarPermission()) return emptyList()

        val now = System.currentTimeMillis()
        val windowEnd = now + LOOKAHEAD_MS
        val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(builder, now)
        ContentUris.appendId(builder, windowEnd)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
        )

        val events = ArrayList<AgendaItem>(6)
        runCatching {
            context.contentResolver.query(
                builder.build(),
                projection,
                null,
                null,
                CalendarContract.Instances.BEGIN + " ASC",
            )?.use { cursor ->
                val titleIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.TITLE)
                val beginIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.BEGIN)
                val endIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.END)
                val allDayIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.ALL_DAY)
                val locationIndex = cursor.getColumnIndexOrThrow(CalendarContract.Instances.EVENT_LOCATION)
                val calendarIndex =
                    cursor.getColumnIndexOrThrow(CalendarContract.Instances.CALENDAR_DISPLAY_NAME)

                while (cursor.moveToNext() && events.size < MAX_EVENTS) {
                    val begin = cursor.getLong(beginIndex)
                    val allDay = cursor.getInt(allDayIndex) == 1
                    // Keep an event that started up to 30 minutes ago; it is still "up next".
                    if (begin < now - GRACE_MS) continue
                    val title = cursor.getString(titleIndex)?.takeIf { it.isNotBlank() } ?: context.getString(R.string.untitled_event)
                    val detail = cursor.getString(locationIndex)?.takeIf { it.isNotBlank() }
                        ?: cursor.getString(calendarIndex)
                    events += AgendaItem(
                        kind = AgendaKind.EVENT,
                        title = title,
                        detail = detail,
                        startMillis = begin,
                        endMillis = cursor.getLong(endIndex),
                        allDay = allDay,
                    )
                }
            }
        }
        return events
    }

    private companion object {
        const val LOOKAHEAD_MS = 7L * 24 * 60 * 60 * 1000
        const val GRACE_MS = 30L * 60 * 1000
        const val MAX_EVENTS = 5
    }
}
