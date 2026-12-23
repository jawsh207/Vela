/**
 * Times and dates as the feed and the Coming up card show them, in the phone's language and its
 * 12- or 24-hour setting: day headings, clock times, how long ago a story came out and how long
 * until the next alarm.
 */
package app.vela.launcher.util

import android.content.Context
import android.text.format.DateFormat
import android.text.format.DateUtils
import app.vela.launcher.R
import app.vela.launcher.data.agendaDay
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun zone(): ZoneId = ZoneId.systemDefault()

/** "09:41" or "9:41 AM", following the phone's 24-hour setting and language. */
fun formatClock(context: Context, millis: Long): String = DateFormat.getTimeFormat(context).format(millis)

/** "Today", "Yesterday", "Tomorrow", a weekday and date this year, or a full date. */
fun formatDayHeader(context: Context, millis: Long, now: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()
    return when (date) {
        today -> context.getString(R.string.today)
        today.minusDays(1) -> context.getString(R.string.yesterday)
        today.plusDays(1) -> context.getString(R.string.tomorrow)
        else -> {
            val skeleton = if (date.year == today.year) "EEEEdMMMM" else "dMMMyyyy"
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), skeleton)
            date.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }
    }
}

/** Compact time for the Coming up card: the clock time, or "All day" for all-day events. */
fun formatAgendaTime(context: Context, millis: Long, allDay: Boolean): String =
    if (allDay) context.getString(R.string.all_day) else formatClock(context, millis)

/** The day beside a Coming up row: "Tomorrow", then "Fri, Dec 25". Null for today, which goes unsaid. */
fun formatAgendaDay(context: Context, startMillis: Long, now: Long = System.currentTimeMillis()): String? {
    val today = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()
    return when (val day = agendaDay(startMillis, now, zone())) {
        today -> null
        today.plusDays(1) -> context.getString(R.string.tomorrow)
        else -> {
            val pattern = DateFormat.getBestDateTimePattern(Locale.getDefault(), "EEEMMMd")
            day.format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
        }
    }
}

/**
 * How long ago a story came out, kept short because it sits in a dense list: "5 min. ago",
 * "3 hr. ago", "2 days ago", then a date. The words are the system's, in the phone's language.
 */
fun formatRelative(context: Context, millis: Long?, now: Long = System.currentTimeMillis()): String {
    if (millis == null) return ""
    if (now - millis < DateUtils.MINUTE_IN_MILLIS) return context.getString(R.string.just_now)
    return DateUtils.getRelativeTimeSpanString(
        millis,
        now,
        DateUtils.MINUTE_IN_MILLIS,
        DateUtils.FORMAT_ABBREV_RELATIVE,
    ).toString()
}

/** How long until a future moment, for the next-alarm line: "in 6 h 20 min". */
fun formatCountdown(context: Context, target: Long, now: Long = System.currentTimeMillis()): String {
    val minutes = ((target - now) / 60_000L).coerceAtLeast(0)
    val hours = minutes / 60
    val days = hours / 24
    return when {
        minutes < 1 -> context.getString(R.string.countdown_now)
        days >= 1 -> context.getString(R.string.countdown_days, days, hours % 24)
        hours >= 1 -> context.getString(R.string.countdown_hours, hours, minutes % 60)
        else -> context.getString(R.string.countdown_minutes, minutes)
    }
}

/** A web address's host without "www.", as a feed's second line shows it. */
fun hostOf(url: String): String = runCatching { java.net.URI(url).host ?: url }.getOrDefault(url)
    .removePrefix("www.")
