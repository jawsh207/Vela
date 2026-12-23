/**
 * What the Coming up card lists: which calendar events, and in what order. By Loom's rules.
 */
package app.vela.launcher.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/** An event as the phone's calendar stores it. An all-day one runs between midnights in UTC. */
data class StoredEvent(
    val title: String,
    val detail: String?,
    val beginMillis: Long,
    val endMillis: Long,
    val allDay: Boolean,
)

/** How long after it began a timed event is still listed. */
private const val GRACE_MS = 30L * 60 * 1000

/**
 * The first [limit] of [events] that start before [until] and aren't past at [now]: a timed event
 * goes half an hour after it began, an all-day one when its last day is over. The days of all-day
 * events are taken as days in [zone], since an all-day event is on the same date wherever you are.
 */
fun upcomingEvents(events: List<StoredEvent>, now: Long, until: Long, zone: ZoneId, limit: Int): List<AgendaItem> =
    events.map { event ->
        AgendaItem(
            kind = AgendaKind.EVENT,
            title = event.title,
            detail = event.detail,
            startMillis = if (event.allDay) localMidnight(event.beginMillis, zone) else event.beginMillis,
            endMillis = if (event.allDay) localMidnight(event.endMillis, zone) else event.endMillis,
            allDay = event.allDay,
        )
    }.filter { item ->
        val past = if (item.allDay) (item.endMillis ?: 0L) <= now else item.startMillis < now - GRACE_MS
        !past && item.startMillis < until
    }.let { inAgendaOrder(it, now, zone) }.take(limit)

/** [items] by day, with all-day events first in each and the rest by time. */
fun inAgendaOrder(items: List<AgendaItem>, now: Long, zone: ZoneId): List<AgendaItem> =
    items.sortedWith(compareBy({ agendaDay(it.startMillis, now, zone) }, { !it.allDay }, { it.startMillis }))

/** The day something starting at [startMillis] is listed under: today for one already going on. */
fun agendaDay(startMillis: Long, now: Long, zone: ZoneId): LocalDate =
    Instant.ofEpochMilli(maxOf(startMillis, now)).atZone(zone).toLocalDate()

/** The start in [zone] of the date that [utcMidnight] stands for. */
private fun localMidnight(utcMidnight: Long, zone: ZoneId): Long =
    Instant.ofEpochMilli(utcMidnight).atZone(ZoneOffset.UTC).toLocalDate().atStartOfDay(zone).toInstant().toEpochMilli()
