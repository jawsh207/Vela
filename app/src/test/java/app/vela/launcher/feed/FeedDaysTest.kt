/** Checks which day heading each story in the feed comes under. */
package app.vela.launcher.feed

import app.vela.launcher.data.FeedItem
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FeedDaysTest {

    private val zone = ZoneId.of("America/New_York")
    private val today = LocalDate.of(2026, 12, 29)

    private fun at(date: LocalDate, hour: Int) = date.atTime(hour, 0).atZone(zone).toInstant().toEpochMilli()

    private fun story(id: String, publishedAt: Long?) =
        FeedItem(id = id, sourceId = "s", sourceName = "s", title = id, link = null, summary = null, imageUrl = null, publishedAt = publishedAt)

    @Test
    fun storiesComeUnderTheirDayWithTheirPlaceInTheList() {
        val items = listOf(
            story("evening", at(today, 23)),
            story("morning", at(today, 0)),
            story("day before", at(today.minusDays(1), 23)),
        )
        val days = storiesByDay(items, zone)
        assertEquals(listOf(today, today.minusDays(1)), days.keys.toList())
        assertEquals(listOf(0, 1), days.getValue(today).map { it.index })
        assertEquals(listOf(2), days.getValue(today.minusDays(1)).map { it.index })
    }

    @Test
    fun storiesWithoutARealDateShareOneHeading() {
        // One heading each would give the list two with the same name, which it can't show.
        val days = storiesByDay(listOf(story("a", null), story("b", 0L), story("c", null)), zone)
        assertEquals(listOf<LocalDate?>(null), days.keys.toList())
        assertEquals(3, days.getValue(null).size)
    }
}
