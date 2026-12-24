package app.liftlog.schedule

import app.liftlog.core.schedule.ScheduleOverride
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.TUESDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ScheduleDraftTest {
    private val seven = LocalTime.of(7, 0)
    private val today = LocalDate.of(2026, 12, 24)

    @Test fun startsEmptyAtSix() {
        val draft = ScheduleDraft.from(emptyMap())
        assertEquals(emptyMap<Any, Any>(), draft.toWeekly())
        assertEquals(mapOf(MONDAY to DefaultTime), draft.withCount(1).toWeekly())
    }

    @Test fun loadsWithoutChangingAnything() {
        val same = mapOf(MONDAY to seven, FRIDAY to seven)
        val mixed = mapOf(MONDAY to seven, FRIDAY to DefaultTime)
        assertEquals(same, ScheduleDraft.from(same).toWeekly())
        assertEquals(mixed, ScheduleDraft.from(mixed).toWeekly())
        assertTrue(ScheduleDraft.from(same).sameTime)
        assertFalse(ScheduleDraft.from(mixed).sameTime)
    }

    @Test fun countSpreadsDaysAndTogglesKeepOwnTimes() {
        val draft = ScheduleDraft.from(mapOf(MONDAY to seven, TUESDAY to DefaultTime)).withCount(3)
        assertEquals(mapOf(MONDAY to seven, WEDNESDAY to DefaultTime, FRIDAY to DefaultTime), draft.toWeekly())
        assertEquals(seven, draft.toggle(MONDAY).toggle(MONDAY).timeOf(MONDAY))
        assertEquals(2, draft.toggle(MONDAY).days.size)
    }

    @Test fun sameTimeSwitch() {
        val mixed = ScheduleDraft.from(mapOf(MONDAY to seven, FRIDAY to DefaultTime))
        val same = mixed.withSameTime(true)
        assertEquals(mapOf(MONDAY to seven, FRIDAY to seven), same.toWeekly())
        val split = same.withSameTime(false).withTime(FRIDAY, LocalTime.NOON)
        assertEquals(mapOf(MONDAY to seven, FRIDAY to LocalTime.NOON), split.toWeekly())
    }

    @Test fun upcomingChanges() {
        val past = ScheduleOverride(today.minusDays(1), null)
        assertFalse(hasUpcomingChanges(listOf(past), today))
        assertTrue(hasUpcomingChanges(listOf(past, ScheduleOverride(today, null)), today))
    }

    @Test fun leftoversAreOldWorkoutsMovedAhead() {
        val old = today.minusDays(3)
        val overrides = listOf(
            ScheduleOverride(old, today.plusDays(1)),
            ScheduleOverride(today.minusDays(2), today.minusDays(1)),
            ScheduleOverride(today.minusDays(1), null),
            ScheduleOverride(today, today.plusDays(2)),
        )
        assertEquals(listOf(old), leftoverMoves(overrides, today))
    }
}
