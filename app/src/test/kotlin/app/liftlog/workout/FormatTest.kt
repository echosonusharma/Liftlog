package app.liftlog.workout

import app.liftlog.core.parse.ParsedSet
import app.liftlog.data.SetEntity
import java.time.Duration
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private var id = 0L
    private fun set(reps: Int?, kg: Double? = null, sec: Int? = null) = SetEntity(++id, 1, 1, reps, kg, sec, Instant.EPOCH)

    @Test fun `weights drop trailing zeros`() {
        assertEquals("60", formatKg(60.0))
        assertEquals("100", formatKg(100.0))
        assertEquals("62.5", formatKg(62.5))
        assertEquals("61.25", formatKg(61.25))
    }

    @Test fun `repeated sets collapse and order is kept`() {
        val sets = listOf(set(10, 60.0), set(10, 60.0), set(8, 60.0), set(10, 60.0))
        assertEquals("2 x 10 at 60 kg, 1 x 8 at 60 kg, 1 x 10 at 60 kg", formatSets(sets))
        assertEquals(listOf(1, 3, 4), groupSets(sets).map { it.firstNumber })
        assertEquals("8 reps at 60 kg", groupSets(sets)[1].label)
        assertEquals("3 x 10 at 60 kg", formatSets(List(3) { set(10, 60.0) }))
    }

    @Test fun `bodyweight and timed sets`() {
        assertEquals("1 rep", formatSet(ParsedSet(reps = 1)))
        assertEquals("45 s", formatSet(ParsedSet(durationSec = 45)))
        assertEquals("1:30 min at 20 kg", formatSet(ParsedSet(durationSec = 90, weightKg = 20.0)))
        assertEquals("2 x 45 s", formatSets(listOf(set(null, sec = 45), set(null, sec = 45))))
    }

    @Test fun `times and volume`() {
        assertEquals("0:09", formatElapsed(Duration.ofSeconds(9)))
        assertEquals("1:02:05", formatElapsed(Duration.ofSeconds(3725)))
        assertEquals("0:00", formatElapsed(Duration.ofSeconds(-5)))
        assertEquals("1 h 2 min", formatDuration(Duration.ofSeconds(3725)))
        assertEquals(1080.0, volumeKg(listOf(set(10, 60.0), set(8, 60.0), set(12), set(null, sec = 30))), 0.0)
    }
}
