package app.liftlog.settings

import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertEquals
import org.junit.Test

class ScheduleSummaryTest {
    private val format = DateTimeFormatter.ofPattern("HH:mm")
    private val six = LocalTime.of(18, 0)

    @Test fun oneTime() =
        assertEquals("Mon, Wed, Fri at 18:00", scheduleSummary(mapOf(FRIDAY to six, MONDAY to six, WEDNESDAY to six), format))

    @Test fun differentTimes() =
        assertEquals("Mon, Fri at 18:00; Wed at 07:30", scheduleSummary(mapOf(MONDAY to six, WEDNESDAY to LocalTime.of(7, 30), FRIDAY to six), format))

    @Test fun none() = assertEquals("No days chosen yet", scheduleSummary(emptyMap(), format))
}
