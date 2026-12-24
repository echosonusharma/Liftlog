package app.liftlog.progress

import app.liftlog.core.stats.LoggedSet
import app.liftlog.core.stats.Metric
import java.time.Duration
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private fun set(reps: Int? = null, kg: Double? = null, sec: Int? = null) = LoggedSet(1, LocalDate.EPOCH, reps, kg, sec)

    @Test fun figures() {
        assertEquals("82.5 kg", Metric.TOP_WEIGHT.figure(82.5).toString())
        assertEquals("93.3 kg", Metric.EST_1RM.figure(93.333).toString())
        assertEquals("12,400 kg", Metric.VOLUME.figure(12400.0).toString())
        assertEquals("1 rep", Metric.REPS.figure(1.0).toString())
        assertEquals("45 s", Metric.DURATION.figure(45.0).toString())
        assertEquals("1:30 min", Metric.DURATION.figure(90.0).toString())
    }

    @Test fun changes() {
        assertEquals("+2.5 kg", Metric.TOP_WEIGHT.change(2.5))
        assertEquals("\u22122 reps", Metric.REPS.change(-2.0))
        assertEquals("No change", Metric.DURATION.change(0.0))
    }

    @Test fun setsShowOnlyWhatWasLogged() {
        assertEquals("80 kg × 8", set(8, 80.0).text())
        assertEquals("80 kg", set(kg = 80.0).text())
        assertEquals("12 reps", set(12).text())
        assertEquals("1:30 min", set(sec = 90).text())
        assertEquals("No values", set().text())
    }

    @Test fun sessionLengths() {
        assertEquals("45 min", sessionLength(Duration.ofMinutes(45)).toString())
        assertEquals("1h 05 min", sessionLength(Duration.ofMinutes(65)).toString())
    }
}
