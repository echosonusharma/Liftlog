package app.liftlog.day

import app.liftlog.core.ExerciseCatalog
import app.liftlog.data.SessionEntity
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DayLogTest {
    private val exercises = ExerciseCatalog.defaults.associateBy { it.id }
    private val start = Instant.parse("2026-12-24T17:00:00Z")

    private fun set(id: Long, exercise: Long = 1, reps: Int? = null, kg: Double? = null, sec: Int? = null) =
        SetEntity(id, 1, exercise, reps, kg, sec, start.plusSeconds(id))

    private fun line(count: Int, reps: Int? = null, kg: Double? = null, sec: Int? = null) =
        describe(SetRun((1L..count).map { set(it, reps = reps, kg = kg, sec = sec) }))

    @Test fun groupsInOrderPerformedAndCollapsesRuns() {
        val sets = listOf(set(4, 1, 8, 60.0), set(1, 2, 5, 100.0), set(2, 1, 10, 60.0), set(3, 1, 10, 60.0), set(5, 1, 10, 60.0))
        val log = groupByExercise(sets, exercises)
        assertEquals(listOf("Squat", "Bench Press"), log.map { it.name })
        assertEquals(listOf("2 × 10 at 60 kg", "60 kg × 8", "60 kg × 10"), log[1].runs.map(::describe))
        assertEquals(4, log[1].setCount)
    }

    @Test fun setText() {
        assertEquals("60 kg × 10", line(1, 10, 60.0))
        assertEquals("3 × 10 at 62.5 kg", line(3, 10, 62.5))
        assertEquals("1 rep", line(1, 1))
        assertEquals("3 × 12 reps", line(3, 12))
        assertEquals("1 min 30 s", line(1, sec = 90))
        assertEquals("2 × 45 s at 10 kg", line(2, kg = 10.0, sec = 45))
        assertEquals("60 kg, reps missing", line(1, kg = 60.0))
        assertEquals("2 sets at 60 kg, reps missing", line(2, kg = 60.0))
        assertEquals("no values", line(1))
    }

    @Test fun summaryCountsFinishedSessionsOnly() {
        val day = LocalDate.of(2026, 12, 24)
        val done = SessionWithSets(SessionEntity(1, day, start, start.plusSeconds(3900)), listOf(set(1, 1, 10, 60.0), set(2, 4, 8)))
        val running = SessionWithSets(SessionEntity(2, day, start), listOf(set(3, 2, 5, 100.0)))
        assertNull(summarize(listOf(running), exercises))
        assertEquals(
            DaySummary(listOf("Bench Press", "Pull Up"), 2, 600.0, Duration.ofMinutes(65)),
            summarize(listOf(done, running), exercises),
        )
    }

    @Test fun parsesEdits() {
        assertEquals(Field.Value(10), parseReps(" 10 "))
        assertEquals(Field.Value(null), parseReps(""))
        listOf("0", "-1", "1.5", "ten", "1000").forEach { assertEquals(it, Field.Invalid, parseReps(it)) }
        assertEquals(Field.Value(62.5), parseWeight("62,5"))
        listOf("1001", "NaN", "5f", "1e3", "-5", ".").forEach { assertEquals(it, Field.Invalid, parseWeight(it)) }
        assertEquals(Field.Value(90), parseSeconds("90"))
        assertEquals(Field.Value(90), parseSeconds("1:30"))
        listOf("0", "1:60", "1:5", "999999").forEach { assertEquals(it, Field.Invalid, parseSeconds(it)) }
    }

    @Test fun editNeedsAtLeastOneValidValue() {
        assertNull(toSetEdit(Field.Value(null), Field.Value(null), Field.Value(null)))
        assertNull(toSetEdit(Field.Value(5), Field.Invalid, Field.Value(null)))
        assertEquals(SetEdit(5, null, null), toSetEdit(Field.Value(5), Field.Value(null), Field.Value(null)))
    }

    @Test fun formats() {
        assertEquals("1 h 5 min", formatDuration(Duration.ofMinutes(65)))
        assertEquals("<1 min", formatDuration(Duration.ofSeconds(30)))
        assertEquals("1:04:07", formatElapsed(Duration.ofSeconds(3847)))
        assertEquals("0:00", formatElapsed(Duration.ofSeconds(-5)))
        assertEquals("12,500", formatVolume(12_500.0))
        assertEquals("100", formatKg(100.0))
        assertEquals("6:05 PM", formatTime(LocalTime.of(18, 5), is24Hour = false))
        assertEquals("18:05", formatTime(LocalTime.of(18, 5), is24Hour = true))
    }
}
