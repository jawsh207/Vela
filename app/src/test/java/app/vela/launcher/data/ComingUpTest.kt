/** Checks which calendar events the Coming up card lists, on which day and in what order. */
package app.vela.launcher.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.ZoneOffset

class ComingUpTest {

    private val newYork = ZoneId.of("America/New_York")
    private val today = LocalDate.of(2026, 12, 23)
    private val now = at(today, 13)

    private fun at(day: LocalDate, hour: Int, minute: Int = 0, zone: ZoneId = newYork) =
        LocalDateTime.of(day, java.time.LocalTime.of(hour, minute)).atZone(zone).toInstant().toEpochMilli()

    private fun allDay(title: String, day: LocalDate, days: Long = 1) = StoredEvent(
        title,
        null,
        day.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        day.plusDays(days).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        allDay = true,
    )

    private fun timed(title: String, begin: Long) = StoredEvent(title, null, begin, begin + 3_600_000L, allDay = false)

    private fun listed(vararg events: StoredEvent, at: Long = now, zone: ZoneId = newYork, limit: Int = 5) =
        upcomingEvents(events.toList(), at, at + 7 * 86_400_000L, zone, limit)

    @Test
    fun todaysAllDayEventIsListedUntilTheDayIsOver() {
        val event = allDay("Holiday", today)
        assertEquals("Holiday", listed(event).single().title)
        assertEquals(1, listed(event, at = at(today, 23, 59)).size)
        assertTrue(listed(event, at = at(today.plusDays(1), 0, 1)).isEmpty())
    }

    @Test
    fun yesterdaysAllDayEventIsNot() {
        assertTrue(listed(allDay("Past", today.minusDays(1))).isEmpty())
    }

    @Test
    fun anAllDayEventKeepsItsDateInEveryTimeZone() {
        for (name in listOf("America/New_York", "UTC", "Asia/Tokyo", "Pacific/Auckland")) {
            val zone = ZoneId.of(name)
            val noon = at(today, 12, zone = zone)
            val item = listed(allDay("Christmas", LocalDate.of(2026, 12, 25)), at = noon, zone = zone).single()
            assertEquals(name, LocalDate.of(2026, 12, 25), agendaDay(item.startMillis, noon, zone))
        }
    }

    @Test
    fun anEventOverSeveralDaysCountsAsToday() {
        val item = listed(allDay("Trip", today.minusDays(2), days = 5)).single()
        assertEquals(today, agendaDay(item.startMillis, now, newYork))
    }

    @Test
    fun aTimedEventStaysHalfAnHourAfterItBegan() {
        assertEquals(1, listed(timed("Just begun", at(today, 12, 40))).size)
        assertTrue(listed(timed("Under way", at(today, 12, 20))).isEmpty())
    }

    @Test
    fun allDayEventsComeFirstInTheirDay() {
        val tomorrow = today.plusDays(1)
        val titles = listed(
            timed("Early tomorrow", at(tomorrow, 7)),
            allDay("Tomorrow", tomorrow),
            timed("Tonight", at(today, 19)),
            allDay("Today", today),
        ).map { it.title }
        assertEquals(listOf("Today", "Tonight", "Tomorrow", "Early tomorrow"), titles)
    }

    @Test
    fun theFirstOnesAreKept() {
        val events = (1..8).map { timed("e$it", at(today, 13 + it)) }.reversed()
        assertEquals(listOf("e1", "e2", "e3"), listed(*events.toTypedArray(), limit = 3).map { it.title })
    }
}
