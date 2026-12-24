package app.liftlog.core.stats

import app.liftlog.core.ExerciseKind
import java.time.LocalDate

/** One set of a finished workout. */
data class LoggedSet(
    val exerciseId: Long,
    val date: LocalDate,
    val reps: Int? = null,
    val weightKg: Double? = null,
    val durationSec: Int? = null,
)

enum class Metric { TOP_WEIGHT, EST_1RM, VOLUME, REPS, DURATION }

/** Everything done for one exercise on one date. A value is null when no set that day supports it. */
data class DayStats(
    val date: LocalDate,
    val sets: List<LoggedSet>,
    val topWeight: Double?,
    val volume: Double?,
    val est1Rm: Double?,
    val bestReps: Int?,
    val bestDurationSec: Int?,
) {
    fun value(metric: Metric): Double? = when (metric) {
        Metric.TOP_WEIGHT -> topWeight
        Metric.EST_1RM -> est1Rm
        Metric.VOLUME -> volume
        Metric.REPS -> bestReps?.toDouble()
        Metric.DURATION -> bestDurationSec?.toDouble()
    }
}

data class MetricPoint(val date: LocalDate, val value: Double)

/** Best value and the date it was first reached. [previous] is the best before that, null when there was none. */
data class Record(val metric: Metric, val value: Double, val date: LocalDate, val previous: Double?)

object ExerciseStats {
    /** Epley drifts too far from a real single above this many reps. */
    const val MAX_1RM_REPS = 12

    fun volume(set: LoggedSet): Double? {
        val weight = set.liftedWeight() ?: return null
        return set.reps?.let { weight * it }
    }

    fun est1Rm(weightKg: Double?, reps: Int?): Double? = when {
        weightKg == null || weightKg <= 0 || reps == null || reps !in 1..MAX_1RM_REPS -> null
        // Plain Epley would add 3% to a single that was actually lifted.
        reps == 1 -> weightKg
        else -> weightKg * (1 + reps / 30.0)
    }

    /** Sets of one exercise grouped by date, oldest first. */
    fun days(sets: List<LoggedSet>): List<DayStats> = sets.groupBy { it.date }.toSortedMap().map { (date, day) ->
        DayStats(
            date = date,
            sets = day,
            topWeight = day.mapNotNull { it.liftedWeight() }.maxOrNull(),
            volume = day.mapNotNull(::volume).takeIf { it.isNotEmpty() }?.sum(),
            est1Rm = day.mapNotNull { est1Rm(it.weightKg, it.reps) }.maxOrNull(),
            bestReps = day.mapNotNull { it.reps }.filter { it > 0 }.maxOrNull(),
            bestDurationSec = day.mapNotNull { it.durationSec }.filter { it > 0 }.maxOrNull(),
        )
    }

    fun series(days: List<DayStats>, metric: Metric): List<MetricPoint> =
        days.mapNotNull { d -> d.value(metric)?.let { MetricPoint(d.date, it) } }

    /** Metrics worth showing, main one first. Falls back to what was logged when it does not fit the kind. */
    fun metrics(kind: ExerciseKind, days: List<DayStats>): List<Metric> {
        fun List<Metric>.logged() = filter { m -> days.any { it.value(m) != null } }
        val usual = when (kind) {
            ExerciseKind.WEIGHT_REPS -> listOf(Metric.TOP_WEIGHT, Metric.EST_1RM, Metric.VOLUME)
            ExerciseKind.BODYWEIGHT -> listOf(Metric.REPS)
            ExerciseKind.DURATION -> listOf(Metric.DURATION)
        }
        return usual.logged().ifEmpty { Metric.entries.logged() }
    }

    /** [days] must be oldest first; equalling a record later does not move its date. */
    fun record(days: List<DayStats>, metric: Metric): Record? =
        series(days, metric).fold(null as Record?) { best, p ->
            if (best == null || p.value > best.value) Record(metric, p.value, p.date, best?.value) else best
        }

    fun topSet(day: DayStats, metric: Metric): LoggedSet? = when (metric) {
        Metric.REPS -> day.sets.maxByOrNull { it.reps ?: 0 }
        Metric.DURATION -> day.sets.maxByOrNull { it.durationSec ?: 0 }
        else -> day.sets.maxWithOrNull(compareBy({ it.liftedWeight() ?: 0.0 }, { it.reps ?: 0 }))
    }

    /** Zero reps is a failed attempt, not a lift. Unknown reps still proves the weight was used. */
    private fun LoggedSet.liftedWeight(): Double? = weightKg?.takeIf { it > 0 && reps != 0 }
}
