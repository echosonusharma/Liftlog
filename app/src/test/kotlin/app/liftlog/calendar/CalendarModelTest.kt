package app.liftlog.calendar

import app.liftlog.core.schedule.DayState
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.data.SessionEntity
import app.liftlog.day.PlanBook
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CalendarModelTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val thursday = monday.plusDays(3)
    private val six = LocalTime.of(18, 0)
    private val rules = listOf(MONDAY, WEDNESDAY, FRIDAY).map { ScheduleRule(it, six, monday.minusWeeks(4)) }

    private fun session(date: LocalDate, ended: Boolean = true) =
        SessionEntity(1, date, Instant.EPOCH, if (ended) Instant.EPOCH.plusSeconds(60) else null)

    private fun marks(vararg sessions: SessionEntity, overrides: List<ScheduleOverride> = emptyList()) =
        dayMarks(monday..monday.plusDays(6), PlanBook(thursday, rules, overrides, false), sessions.toList())

    @Test fun weekPagesRoundTrip() {
        listOf(monday, thursday, monday.plusDays(6)).forEach { assertEquals(monday, WeekPages.start(WeekPages.of(it))) }
        val before = LocalDate.of(2019, 12, 30)
        assertEquals(before, WeekPages.start(WeekPages.of(LocalDate.of(2020, 1, 5))))
        assertEquals(WeekPages.of(monday) - 1, WeekPages.of(monday.minusDays(1)))
        assertTrue(WeekPages.of(LocalDate.of(2300, 1, 1)) < WeekPages.COUNT)
    }

    @Test fun monthPagesRoundTrip() {
        assertEquals(YearMonth.of(2026, 12), MonthPages.month(MonthPages.of(thursday)))
        assertEquals(YearMonth.of(2019, 2), MonthPages.month(MonthPages.of(LocalDate.of(2019, 2, 28))))
    }

    @Test fun monthGridStartsOnMonday() {
        val grid = monthGrid(YearMonth.of(2026, 12))
        assertEquals(listOf(null, LocalDate.of(2026, 12, 1)), grid.first().take(2))
        assertTrue(grid.all { it.size == 7 })
        assertEquals((1..31).toList(), grid.flatten().filterNotNull().map { it.dayOfMonth })
        assertEquals(4, monthGrid(YearMonth.of(2027, 2)).size)
    }

    @Test fun selectionFollowsTheWeek() {
        assertEquals(thursday.plusWeeks(1), selectInWeek(monday.plusWeeks(1), thursday, thursday))
        assertEquals(thursday, selectInWeek(monday, monday.plusDays(8), thursday))
        assertEquals(monday, selectInWeek(monday, monday, thursday))
    }

    @Test fun selectionFollowsTheMonth() {
        val jan31 = LocalDate.of(2027, 1, 31)
        assertEquals(LocalDate.of(2027, 2, 28), selectInMonth(YearMonth.of(2027, 2), jan31, thursday))
        assertEquals(thursday, selectInMonth(YearMonth.of(2026, 12), jan31, thursday))
    }

    @Test fun windowCoversWholeWeeksAroundTheMonth() {
        val window = windowAround(YearMonth.of(2026, 12))
        assertEquals(LocalDate.of(2026, 10, 26), window.start)
        assertEquals(LocalDate.of(2027, 1, 31), window.endInclusive)
    }

    @Test fun marksEachState() {
        val marks = marks(session(monday))
        assertEquals(DayMark(DayState.DONE, six), marks[monday])
        assertEquals(DayMark(DayState.REST, null), marks[monday.plusDays(1)])
        assertEquals(DayState.MISSED, marks.getValue(monday.plusDays(2)).state)
        assertEquals(DayState.PLANNED, marks.getValue(monday.plusDays(4)).state)
    }

    @Test fun runningWorkoutIsNeitherDoneNorMissed() =
        assertEquals(DayState.PLANNED, marks(session(monday, ended = false)).getValue(monday).state)

    @Test fun progressSeparatesExtraFromPlanned() {
        val progress = weekProgress(monday, marks(session(monday), session(monday.plusDays(1))))!!
        assertEquals(3, progress.planned)
        assertEquals(1, progress.plannedDone)
        assertEquals("1 missed, 1 to go, 1 extra", describeProgress(progress))
        assertEquals(4, progress.days.size)
    }

    @Test fun progressIgnoresSkippedDays() {
        val progress = weekProgress(monday, marks(overrides = listOf(ScheduleOverride(monday, null))))!!
        assertEquals(2, progress.planned)
        assertEquals(1, progress.missed)
    }

    @Test fun progressNeedsTheWholeWeek() = assertNull(weekProgress(monday.plusDays(7), marks()))

    @Test fun descriptions() {
        val planned = DayMark(DayState.PLANNED, six)
        assertEquals("Thursday 24 December, today, workout planned at 18:00", describeDay(thursday, thursday, planned, true))
        assertEquals("Monday 21 December, workout missed", describeDay(monday, thursday, DayMark(DayState.MISSED, six), true))
        assertEquals("Friday 1 January 2027", describeDay(LocalDate.of(2027, 1, 1), thursday, null, true))
    }
}
