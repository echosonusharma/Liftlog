package app.liftlog.day

import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanBookTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val tuesday = monday.plusDays(1)
    private val wednesday = monday.plusDays(2)
    private val friday = monday.plusDays(4)
    private val six = LocalTime.of(18, 0)
    private val rules = listOf(MONDAY, WEDNESDAY, FRIDAY).map { ScheduleRule(it, six, monday) }

    private fun book(vararg overrides: ScheduleOverride, today: LocalDate = monday, doneToday: Boolean = false) =
        PlanBook(today, rules, overrides.toList(), doneToday)

    @Test fun movesOnlyToFreeDatesFromToday() {
        val book = book(today = tuesday)
        val workout = book.plannedOn(wednesday)!!
        assertTrue(book.canMoveTo(workout, tuesday))
        assertTrue(book.canMoveTo(workout, wednesday))
        assertFalse(book.canMoveTo(workout, friday))
        assertFalse(book.canMoveTo(workout, monday))
        assertFalse(book(today = tuesday, doneToday = true).canMoveTo(workout, tuesday))
    }

    @Test fun skippedDateIsFreeAgain() {
        val book = book(ScheduleOverride(friday, null))
        assertTrue(book.canMoveTo(book.plannedOn(wednesday)!!, friday))
    }

    @Test fun changes() {
        assertNull(book().changeOn(monday))
        assertEquals(DayChange.Skipped, book(ScheduleOverride(monday, null)).changeOn(monday))
        assertEquals(DayChange.MovedAway(tuesday), book(ScheduleOverride(monday, tuesday)).changeOn(monday))
        assertEquals(DayChange.NewTime, book(ScheduleOverride(monday, monday, LocalTime.NOON)).changeOn(monday))
        assertNull(book(ScheduleOverride(monday, monday, six)).changeOn(monday))
    }

    @Test fun restoresUnlessPastOrOccupied() {
        val skipped = ScheduleOverride(friday, null)
        assertTrue(book(skipped).canRestore(friday))
        assertFalse(book().canRestore(friday))
        assertFalse(book(skipped, today = friday.plusDays(1)).canRestore(friday))
        assertFalse(book(skipped, ScheduleOverride(wednesday, friday)).canRestore(friday))
        assertTrue(book(ScheduleOverride(friday, friday, LocalTime.NOON)).canRestore(friday))
    }

    @Test fun scheduleThatEndedIsNoSchedule() {
        assertTrue(book().hasSchedule)
        val ended = rules.map { it.copy(validTo = tuesday) }
        assertFalse(PlanBook(wednesday, ended, emptyList(), false).hasSchedule)
    }
}
