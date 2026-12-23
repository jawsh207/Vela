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
import app.vela.launcher.data.StoredEvent
import app.vela.launcher.data.inAgendaOrder
import app.vela.launcher.data.upcomingEvents
import java.time.ZoneId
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
        val items = listOfNotNull(nextAlarm()) + calendarEvents()
        inAgendaOrder(items, System.currentTimeMillis(), ZoneId.systemDefault())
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
        // From a day earlier: all-day events are stored in UTC, so today's can seem to be over.
        ContentUris.appendId(builder, now - DAY_MS)
        ContentUris.appendId(builder, windowEnd)

        val projection = arrayOf(
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.ALL_DAY,
            CalendarContract.Instances.EVENT_LOCATION,
            CalendarContract.Instances.CALENDAR_DISPLAY_NAME,
        )

        // Some sync apps leave the attendee status empty, and in SQL "empty != declined" isn't true,
        // so an empty one is allowed for by name.
        val shown = "${CalendarContract.Instances.VISIBLE} = 1 AND " +
            "(${CalendarContract.Instances.SELF_ATTENDEE_STATUS} IS NULL OR " +
            "${CalendarContract.Instances.SELF_ATTENDEE_STATUS} != " +
            "${CalendarContract.Attendees.ATTENDEE_STATUS_DECLINED})"

        val events = ArrayList<StoredEvent>()
        runCatching {
            context.contentResolver.query(
                builder.build(),
                projection,
                shown,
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

                while (cursor.moveToNext()) {
                    events += StoredEvent(
                        title = cursor.getString(titleIndex)?.takeIf { it.isNotBlank() }
                            ?: context.getString(R.string.untitled_event),
                        detail = cursor.getString(locationIndex)?.takeIf { it.isNotBlank() }
                            ?: cursor.getString(calendarIndex),
                        beginMillis = cursor.getLong(beginIndex),
                        endMillis = cursor.getLong(endIndex),
                        allDay = cursor.getInt(allDayIndex) == 1,
                    )
                }
            }
        }
        return upcomingEvents(events, now, windowEnd, ZoneId.systemDefault(), MAX_EVENTS)
    }

    private companion object {
        const val DAY_MS = 24L * 60 * 60 * 1000
        const val LOOKAHEAD_MS = 7 * DAY_MS
        const val MAX_EVENTS = 5
    }
}
