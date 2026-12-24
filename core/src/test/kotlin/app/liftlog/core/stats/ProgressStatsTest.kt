package app.liftlog.core.stats

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneOffset
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ProgressStatsTest {
    private val monday = LocalDate.of(2026, 12, 21)
    private val wednesday = monday.plusDays(2)
    private val friday = monday.plusDays(4)
    private val bench = ExerciseDef(1, "Bench Press", muscleGroup = "Chest")
    private val pullUp = ExerciseDef(2, "Pull Up", muscleGroup = "Back", kind = ExerciseKind.BODYWEIGHT)

    private fun session(date: LocalDate, minutes: Long = 60): LoggedSession {
        val start = date.atTime(16, 0).toInstant(ZoneOffset.UTC)
        return LoggedSession(date, start, start.plus(Duration.ofMinutes(minutes)))
    }
    private fun week(offset: Long) = listOf(monday, wednesday, friday).map { it.plusWeeks(offset) }
    private fun thisWeek(today: LocalDate, planned: Collection<LocalDate>, vararg done: LocalDate) =
        ProgressStats.weeks(1, today, planned.toSet(), done.map { session(it) }, emptyList()).single()

    @Test fun todayIsDueOnlyOnceDone() {
        assertEquals(1, thisWeek(wednesday, week(0), monday).planned)
        val after = thisWeek(wednesday, week(0), monday, wednesday)
        assertEquals(2 to 2, after.planned to after.done)
    }

    @Test fun unplannedWorkoutIsExtraNotDone() {
        val w = thisWeek(friday, week(0), monday, monday.plusDays(1), wednesday)
        assertEquals(listOf(2, 2, 1), listOf(w.planned, w.done, w.extra))
    }

    @Test fun missedDayLowersDone() {
        val w = thisWeek(friday, week(0), monday.plusDays(1), wednesday)
        assertEquals(listOf(2, 1, 1), listOf(w.planned, w.done, w.extra))
    }

    @Test fun twoSessionsOnOneDayCountOnceAsDone() {
        val w = thisWeek(wednesday, listOf(monday), monday, monday)
        assertEquals(listOf(1, 1, 2), listOf(w.planned, w.done, w.sessions))
    }

    @Test fun weeksCrossTheYear() {
        val today = LocalDate.of(2027, 1, 2)
        val sets = listOf(LoggedSet(1, LocalDate.of(2026, 12, 31), 10, 50.0), LoggedSet(1, LocalDate.of(2027, 1, 1), 10, 50.0))
        val weeks = ProgressStats.weeks(2, today, emptySet(), sets.map { session(it.date) }, sets)
        assertEquals(listOf(monday, monday.plusWeeks(1)), weeks.map { it.start })
        assertEquals(listOf(0, 2), weeks.map { it.sessions })
        assertEquals(1000.0, weeks.last().volume, 0.0)
    }

    @Test fun streakIgnoresOpenCurrentWeek() {
        val planned = (week(-2) + week(-1) + week(0)).toSet()
        val past = (week(-2) + week(-1)).toSet()
        assertEquals(2, ProgressStats.streakWeeks(planned, past, monday))
        assertEquals(2, ProgressStats.streakWeeks(planned, past + monday, wednesday))
        assertEquals(3, ProgressStats.streakWeeks(planned, past + week(0), friday))
        assertEquals("missed Monday", 0, ProgressStats.streakWeeks(planned, past, wednesday))
    }

    @Test fun streakSkipsUnplannedWeeksAndStopsAtMiss() {
        val planned = (week(-4) + week(-3) + week(-1)).toSet()
        assertEquals(2, ProgressStats.streakWeeks(planned, (week(-3) + week(-1)).toSet(), monday))
        assertEquals(0, ProgressStats.streakWeeks(emptySet(), setOf(monday), monday))
    }

    @Test fun durationSurvivesForgottenSession() {
        val d = ProgressStats.duration(listOf(session(monday, 50), session(wednesday, 60), session(friday, 900)))!!
        assertEquals(DurationStats(Duration.ofMinutes(55), 1), d)
        assertNull(ProgressStats.duration(listOf(session(monday, 900), session(monday, 0))))
        assertNull(ProgressStats.duration(emptyList()))
    }

    @Test fun nothingFinishedHasNoSummary() =
        assertNull(ProgressStats.summary(4, monday, week(0).toSet(), emptyList(), emptyList(), listOf(bench)))

    @Test fun oneSession() {
        val s = ProgressStats.summary(4, monday, emptySet(), listOf(session(monday)), listOf(LoggedSet(1, monday, 5, 80.0)), listOf(bench))!!
        assertNull(s.averageSessions)
        assertTrue(s.records.isEmpty())
        assertNull(s.exercises.single().change)
        assertEquals(LoggedSet(1, monday, 5, 80.0), s.exercises.single().latestTopSet)
    }

    @Test fun summaryOverRange() {
        val old = monday.minusWeeks(10)
        val sets = listOf(
            LoggedSet(1, old, 5, 70.0), LoggedSet(1, monday.minusWeeks(2), 5, 80.0), LoggedSet(1, monday, 5, 85.0),
            LoggedSet(2, old, 12), LoggedSet(2, monday.minusWeeks(1), 10),
        )
        val sessions = sets.map { it.date }.distinct().map { session(it) }
        val s = ProgressStats.summary(4, monday, emptySet(), sessions, sets, listOf(bench, pullUp))!!
        assertEquals(2.0 / 3, s.averageSessions!!, 1e-9)
        assertEquals(listOf("Bench Press", "Pull Up"), s.exercises.map { it.exercise.name })
        assertEquals(5.0, s.exercises.first().change!!, 0.0)
        assertEquals(Metric.REPS, s.exercises.last().metric)
        assertEquals(listOf(Record(Metric.TOP_WEIGHT, 85.0, monday, 80.0)), s.records.map { it.record })
    }

    @Test fun averageStartsAtFirstWorkout() {
        val s = ProgressStats.summary(52, monday, emptySet(), week(-1).map { session(it) }, emptyList(), emptyList())!!
        assertEquals(3.0, s.averageSessions!!, 0.0)
    }
}
