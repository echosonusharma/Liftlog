package app.liftlog.core.stats

import app.liftlog.core.ExerciseDef
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

/** A finished workout. */
data class LoggedSession(val date: LocalDate, val startedAt: Instant, val endedAt: Instant)

/** Monday to Sunday. [planned] and [done] count planned days due so far, [extra] workout days that were not planned. */
data class WeekStats(
    val start: LocalDate,
    val planned: Int,
    val done: Int,
    val extra: Int,
    val sessions: Int,
    val volume: Double,
)

/** [ignored] sessions had an implausible length and are not part of [typical]. */
data class DurationStats(val typical: Duration, val ignored: Int)

data class RecentRecord(val exercise: ExerciseDef, val record: Record)

data class ExerciseTrend(
    val exercise: ExerciseDef,
    val metric: Metric,
    val points: List<MetricPoint>,
    val lastDate: LocalDate,
    val latestTopSet: LoggedSet?,
) {
    /** Null with a single day, where there is nothing to compare. */
    val change: Double? get() = if (points.size < 2) null else points.last().value - points.first().value
}

data class ProgressSummary(
    /** Oldest first, one per week of the range, ending with the current week. */
    val weeks: List<WeekStats>,
    val streakWeeks: Int,
    /** Per full week since the first workout; null until one full week has passed. */
    val averageSessions: Double?,
    val averageVolume: Double?,
    val duration: DurationStats?,
    val records: List<RecentRecord>,
    val exercises: List<ExerciseTrend>,
) {
    val planned get() = weeks.sumOf { it.planned }
    val done get() = weeks.sumOf { it.done }
    val extra get() = weeks.sumOf { it.extra }
}

object ProgressStats {
    val LONGEST_PLAUSIBLE_SESSION: Duration = Duration.ofHours(4)

    fun weekStart(date: LocalDate): LocalDate = date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /**
     * Consecutive weeks in which every planned day was done. [planned] must run to the end of the current week:
     * that week counts once complete, breaks the streak once a day is missed, and is ignored in between.
     */
    fun streakWeeks(planned: Set<LocalDate>, done: Set<LocalDate>, today: LocalDate): Int {
        val current = weekStart(today)
        val weeks = planned.filter { weekStart(it) <= current }.groupBy(::weekStart).toSortedMap(reverseOrder())
        var streak = 0
        for (days in weeks.values) {
            val open = days.filter { it !in done }
            when {
                open.isEmpty() -> streak++
                open.any { it < today } -> return streak
            }
        }
        return streak
    }

    /**
     * Median, because one session left running for hours would drag a mean far off. Over the plausible limit
     * they are dropped as well: with only a few sessions even the median would move.
     */
    fun duration(sessions: List<LoggedSession>): DurationStats? {
        val all = sessions.map { Duration.between(it.startedAt, it.endedAt) }
        val valid = all.filter { it > Duration.ZERO && it <= LONGEST_PLAUSIBLE_SESSION }.sorted()
        if (valid.isEmpty()) return null
        val mid = valid.size / 2
        val median = if (valid.size % 2 == 1) valid[mid] else valid[mid - 1].plus(valid[mid]).dividedBy(2)
        return DurationStats(median, all.size - valid.size)
    }

    fun weeks(
        count: Int,
        today: LocalDate,
        planned: Set<LocalDate>,
        sessions: List<LoggedSession>,
        sets: List<LoggedSet>,
    ): List<WeekStats> {
        val done = sessions.mapTo(HashSet()) { it.date }
        val due = planned.filter { it < today || it == today && it in done }.groupBy(::weekStart)
        val extra = done.filter { it !in planned }.groupingBy(::weekStart).eachCount()
        val sessionCount = sessions.groupingBy { weekStart(it.date) }.eachCount()
        val volume = HashMap<LocalDate, Double>()
        sets.forEach { s -> ExerciseStats.volume(s)?.let { volume.merge(weekStart(s.date), it, Double::plus) } }
        val first = weekStart(today).minusWeeks(count - 1L)
        return List(count) { i ->
            val week = first.plusWeeks(i.toLong())
            val days = due[week].orEmpty()
            WeekStats(week, days.size, days.count { it in done }, extra[week] ?: 0, sessionCount[week] ?: 0, volume[week] ?: 0.0)
        }
    }

    /** Null when nothing was ever finished. [planned] must cover the whole history up to the end of this week. */
    fun summary(
        weekCount: Int,
        today: LocalDate,
        planned: Set<LocalDate>,
        sessions: List<LoggedSession>,
        sets: List<LoggedSet>,
        exercises: List<ExerciseDef>,
    ): ProgressSummary? {
        val firstDate = sessions.minOfOrNull { it.date } ?: return null
        val weeks = weeks(weekCount, today, planned, sessions, sets)
        val from = weeks.first().start
        val fullWeeks = weeks.filter { it.start >= weekStart(firstDate) && it.start < weekStart(today) }
        val byId = exercises.associateBy { it.id }
        val history = sets.groupBy { it.exerciseId }
            .mapNotNull { (id, list) -> byId[id]?.let { it to ExerciseStats.days(list) } }

        return ProgressSummary(
            weeks = weeks,
            streakWeeks = streakWeeks(planned, sessions.mapTo(HashSet()) { it.date }, today),
            averageSessions = fullWeeks.map { it.sessions }.takeIf { it.isNotEmpty() }?.average(),
            averageVolume = fullWeeks.map { it.volume }.takeIf { it.isNotEmpty() }?.average(),
            duration = duration(sessions.filter { it.date >= from }),
            records = history.mapNotNull { (exercise, days) -> recentRecord(exercise, days, from) }
                .sortedByDescending { it.record.date },
            exercises = history.mapNotNull { (exercise, days) -> trend(exercise, days.filter { it.date >= from }) }
                .sortedWith(compareByDescending<ExerciseTrend> { it.lastDate }.thenBy { it.exercise.name }),
        )
    }

    /**
     * Newest record per exercise, top weight winning over an estimate from the same day. A first-ever value
     * beats nothing, and daily volume rises with every added set, so neither is news.
     */
    private fun recentRecord(exercise: ExerciseDef, days: List<DayStats>, from: LocalDate): RecentRecord? =
        ExerciseStats.metrics(exercise.kind, days).filter { it != Metric.VOLUME }
            .mapNotNull { ExerciseStats.record(days, it) }
            .filter { it.previous != null && it.date >= from }
            .maxByOrNull { it.date }
            ?.let { RecentRecord(exercise, it) }

    private fun trend(exercise: ExerciseDef, days: List<DayStats>): ExerciseTrend? {
        val metric = ExerciseStats.metrics(exercise.kind, days).firstOrNull() ?: return null
        val last = days.last()
        return ExerciseTrend(exercise, metric, ExerciseStats.series(days, metric), last.date, ExerciseStats.topSet(last, metric))
    }
}
