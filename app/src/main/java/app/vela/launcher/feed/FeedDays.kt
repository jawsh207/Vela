/**
 * Which day each story in the feed belongs to, for the list's day headings.
 */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/** The date in [zone] at [millis]. */
fun dayOf(millis: Long, zone: ZoneId): LocalDate = Instant.ofEpochMilli(millis).atZone(zone).toLocalDate()

/**
 * The [items], newest first as the feed keeps them, by the day they came out, each with its place in
 * the whole list. Stories without a date come last, under null. So do those dated 1970, which is what
 * a website that doesn't know the date tends to send.
 */
fun storiesByDay(items: List<FeedItem>, zone: ZoneId): Map<LocalDate?, List<IndexedValue<FeedItem>>> =
    items.withIndex().groupBy { (_, item) -> item.publishedAt?.takeIf { it > DAY_MS }?.let { dayOf(it, zone) } }

private const val DAY_MS = 24 * 60 * 60 * 1000L
