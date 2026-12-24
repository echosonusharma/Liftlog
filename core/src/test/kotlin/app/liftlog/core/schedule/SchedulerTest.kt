package app.liftlog.core.schedule

import java.time.DayOfWeek.*
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class SchedulerTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val four = LocalTime.of(16, 0)
    private val rules = listOf(MONDAY, WEDNESDAY, FRIDAY).map { ScheduleRule(it, four, monday) }
    private fun plan(o: List<ScheduleOverride> = emptyList(), r: List<ScheduleRule> = rules) =
        Scheduler.plan(monday, monday.plusDays(6), r, o)

    @Test fun evenSplitSpreadsDays() {
        assertEquals(setOf(MONDAY, WEDNESDAY, FRIDAY), Scheduler.evenSplit(3))
        assertEquals(setOf(MONDAY, TUESDAY, THURSDAY, SATURDAY), Scheduler.evenSplit(4))
        (1..7).forEach { assertEquals(it, Scheduler.evenSplit(it).size) }
    }

    @Test fun repeatsInLaterYears() {
        val later = monday.plusWeeks(80)
        assertEquals(3, Scheduler.plan(later, later.plusDays(6), rules, emptyList()).size)
    }

    @Test fun nothingBeforeValidFromOrAfterValidTo() {
        val r = listOf(ScheduleRule(MONDAY, four, monday, monday))
        assertEquals(setOf(monday), Scheduler.plan(monday.minusDays(30), monday.plusDays(30), r, emptyList()).keys)
    }

    @Test fun moveChangesOneDayOnly() {
        val p = plan(listOf(ScheduleOverride(monday, monday.plusDays(1), LocalTime.of(18, 0))))
        assertEquals(setOf(monday.plusDays(1), monday.plusDays(2), monday.plusDays(4)), p.keys)
        assertEquals(LocalTime.of(18, 0), p.getValue(monday.plusDays(1)).time)
        assertEquals(monday, p.getValue(monday.plusDays(1)).originalDate)
    }

    @Test fun skipRemovesOneDay() =
        assertEquals(setOf(monday.plusDays(2), monday.plusDays(4)), plan(listOf(ScheduleOverride(monday, null))).keys)

    @Test fun moveInFromOutsideRange() {
        val p = Scheduler.plan(monday.plusDays(8), monday.plusDays(8), rules, listOf(ScheduleOverride(monday, monday.plusDays(8))))
        assertEquals(monday, p.getValue(monday.plusDays(8)).originalDate)
    }

    @Test fun moveOutlivesItsRule() {
        val move = ScheduleOverride(monday.plusDays(4), monday.plusDays(2), LocalTime.of(18, 0))
        assertEquals(setOf(monday.plusDays(2)), plan(listOf(move), emptyList()).keys)
    }

    @Test fun states() {
        assertEquals(DayState.MISSED, Scheduler.state(monday, monday.plusDays(1), planned = true, done = false))
        assertEquals(DayState.PLANNED, Scheduler.state(monday, monday, planned = true, done = false))
        assertEquals(DayState.DONE, Scheduler.state(monday, monday, planned = false, done = true))
        assertEquals(DayState.REST, Scheduler.state(monday, monday, planned = false, done = false))
    }
}
