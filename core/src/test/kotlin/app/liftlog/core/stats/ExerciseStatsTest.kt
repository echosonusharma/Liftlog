package app.liftlog.core.stats

import app.liftlog.core.ExerciseKind
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ExerciseStatsTest {
    private val day = LocalDate.of(2026, 12, 21)
    private fun set(weight: Double?, reps: Int?, date: LocalDate = day, sec: Int? = null) = LoggedSet(1, date, reps, weight, sec)

    @Test fun epley() {
        assertEquals(100.0, ExerciseStats.est1Rm(100.0, 1)!!, 0.0)
        assertEquals(133.333, ExerciseStats.est1Rm(100.0, 10)!!, 0.001)
        assertEquals(140.0, ExerciseStats.est1Rm(100.0, 12)!!, 1e-9)
        listOf(0, 13, null).forEach { assertNull(ExerciseStats.est1Rm(100.0, it)) }
        assertNull(ExerciseStats.est1Rm(null, 5))
    }

    @Test fun emptyHistory() {
        assertTrue(ExerciseStats.days(emptyList()).isEmpty())
        assertNull(ExerciseStats.record(emptyList(), Metric.TOP_WEIGHT))
        assertTrue(ExerciseStats.metrics(ExerciseKind.WEIGHT_REPS, emptyList()).isEmpty())
    }

    @Test fun dayAggregatesAndIgnoresNulls() {
        val d = ExerciseStats.days(listOf(set(80.0, 10), set(90.0, 3), set(null, 20), set(95.0, null))).single()
        assertEquals(95.0, d.topWeight!!, 0.0)
        assertEquals(1070.0, d.volume!!, 0.0)
        assertEquals(80 * (1 + 10 / 30.0), d.est1Rm!!, 1e-9)
        assertEquals(20, d.bestReps)
        assertNull(d.bestDurationSec)
    }

    @Test fun valuesAreNullWithoutUsableSets() {
        val d = ExerciseStats.days(listOf(set(null, 8), set(null, null))).single()
        assertNull(d.topWeight)
        assertNull(d.volume)
        assertNull(d.est1Rm)
    }

    @Test fun failedAttemptIsNotTopWeight() =
        assertEquals(100.0, ExerciseStats.days(listOf(set(100.0, 1), set(120.0, 0))).single().topWeight!!, 0.0)

    @Test fun daysAreSortedByDate() {
        val days = ExerciseStats.days(listOf(set(80.0, 5), set(70.0, 5, day.minusDays(3))))
        assertEquals(listOf(day.minusDays(3), day), days.map { it.date })
    }

    @Test fun recordKeepsFirstDateOnTie() {
        val days = ExerciseStats.days(listOf(set(80.0, 5), set(90.0, 5, day.plusDays(2)), set(90.0, 5, day.plusDays(4))))
        assertEquals(Record(Metric.TOP_WEIGHT, 90.0, day.plusDays(2), 80.0), ExerciseStats.record(days, Metric.TOP_WEIGHT))
    }

    @Test fun metricsFollowKindThenData() {
        val weighted = ExerciseStats.days(listOf(set(80.0, 5)))
        assertEquals(listOf(Metric.TOP_WEIGHT, Metric.EST_1RM, Metric.VOLUME), ExerciseStats.metrics(ExerciseKind.WEIGHT_REPS, weighted))
        assertEquals(listOf(Metric.REPS), ExerciseStats.metrics(ExerciseKind.BODYWEIGHT, weighted))
        assertEquals(listOf(Metric.REPS), ExerciseStats.metrics(ExerciseKind.WEIGHT_REPS, ExerciseStats.days(listOf(set(null, 5)))))
        val plank = ExerciseStats.days(listOf(set(null, null, sec = 60), set(null, null, sec = 90)))
        assertEquals(listOf(Metric.DURATION), ExerciseStats.metrics(ExerciseKind.DURATION, plank))
        assertEquals(90, plank.single().bestDurationSec)
    }

    @Test fun topSetPrefersWeightThenReps() {
        val d = ExerciseStats.days(listOf(set(80.0, 10), set(90.0, 3), set(90.0, 5))).single()
        assertEquals(set(90.0, 5), ExerciseStats.topSet(d, Metric.TOP_WEIGHT))
        assertEquals(set(80.0, 10), ExerciseStats.topSet(d, Metric.REPS))
    }
}
