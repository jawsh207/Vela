package app.vela.launcher.util

import android.content.Context
import android.text.format.DateFormat
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private fun zone(): ZoneId = ZoneId.systemDefault()

/** "09:41" or "9:41" depending on the device's 24-hour setting. */
fun formatClock(context: Context, millis: Long): String {
    val pattern = if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm"
    return Instant.ofEpochMilli(millis).atZone(zone())
        .format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun formatAmPm(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(zone())
        .format(DateTimeFormatter.ofPattern("a", Locale.getDefault()))

fun formatLongDate(millis: Long): String =
    Instant.ofEpochMilli(millis).atZone(zone())
        .format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))

fun formatDayHeader(millis: Long, now: Long): String {
    val date = Instant.ofEpochMilli(millis).atZone(zone()).toLocalDate()
    val today = Instant.ofEpochMilli(now).atZone(zone()).toLocalDate()
    return when (date) {
        today -> "Today"
        today.minusDays(1) -> "Yesterday"
        today.plusDays(1) -> "Tomorrow"
        else -> if (date.year == today.year) {
            date.format(DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.getDefault()))
        } else {
            date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
        }
    }
}

/** Compact time for the agenda card: "06:30", or "All day" for all-day events. */
fun formatAgendaTime(context: Context, millis: Long, allDay: Boolean): String =
    if (allDay) "All day" else formatClock(context, millis)

/**
 * Relative age for feed rows: "now", "18m", "4h", "3d", then a short date. Kept deliberately
 * terse because it sits in a dense list.
 */
fun formatRelative(millis: Long?, now: Long = System.currentTimeMillis()): String {
    if (millis == null) return ""
    val delta = now - millis
    if (delta < 0) return "now"
    val minutes = delta / 60_000L
    return when {
        minutes < 1 -> "now"
        minutes < 60 -> "${minutes}m"
        minutes < 60 * 24 -> "${minutes / 60}h"
        minutes < 60 * 24 * 7 -> "${minutes / (60 * 24)}d"
        else -> Instant.ofEpochMilli(millis).atZone(zone())
            .format(DateTimeFormatter.ofPattern("d MMM", Locale.getDefault()))
    }
}

/** Duration until a future instant, used for the next-alarm line: "in 6h 20m". */
fun formatCountdown(target: Long, now: Long = System.currentTimeMillis()): String {
    val delta = target - now
    if (delta <= 0) return "now"
    val minutes = delta / 60_000L
    val hours = minutes / 60
    val days = hours / 24
    return when {
        days >= 1 -> "in ${days}d ${hours % 24}h"
        hours >= 1 -> "in ${hours}h ${minutes % 60}m"
        else -> "in ${minutes}m"
    }
}

fun hostOf(url: String): String = runCatching { java.net.URI(url).host ?: url }.getOrDefault(url)
    .removePrefix("www.")
