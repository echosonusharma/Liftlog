package app.liftlog.core.schedule

import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

/** Repeats weekly while validFrom <= date <= validTo (open-ended when null). */
data class ScheduleRule(
    val dayOfWeek: DayOfWeek,
    val time: LocalTime,
    val validFrom: LocalDate,
    val validTo: LocalDate? = null,
)

/** One-off change to the occurrence on [originalDate]. A null [movedTo] means skipped. */
data class ScheduleOverride(
    val originalDate: LocalDate,
    val movedTo: LocalDate?,
    val time: LocalTime? = null,
)

data class PlannedWorkout(
    val date: LocalDate,
    val time: LocalTime,
    /** Differs from [date] when moved; use it as the key when changing overrides. */
    val originalDate: LocalDate,
)

enum class DayState { REST, PLANNED, DONE, MISSED }

object Scheduler {
    fun evenSplit(daysPerWeek: Int): Set<DayOfWeek> {
        require(daysPerWeek in 1..7)
        return (0 until daysPerWeek).map { DayOfWeek.of(it * 7 / daysPerWeek + 1) }.toSet()
    }

    /** At most one workout per date; a regular occurrence wins over one moved onto it. */
    fun plan(
        from: LocalDate,
        to: LocalDate,
        rules: List<ScheduleRule>,
        overrides: List<ScheduleOverride>,
    ): Map<LocalDate, PlannedWorkout> {
        val changed = overrides.associateBy { it.originalDate }
        val moved = overrides.mapNotNull { o ->
            val target = o.movedTo?.takeIf { it in from..to } ?: return@mapNotNull null
            // The weekday may have been dropped from the schedule since; the move still stands.
            val time = o.time ?: ruleFor(o.originalDate, rules)?.time ?: return@mapNotNull null
            PlannedWorkout(target, time, o.originalDate)
        }
        val regular = generateSequence(from) { it.plusDays(1) }.takeWhile { it <= to }
            .filter { it !in changed }
            .mapNotNull { d -> ruleFor(d, rules)?.let { PlannedWorkout(d, it.time, d) } }
        return (moved + regular).associateBy { it.date }.toSortedMap()
    }

    fun state(date: LocalDate, today: LocalDate, planned: Boolean, done: Boolean): DayState = when {
        done -> DayState.DONE
        !planned -> DayState.REST
        date < today -> DayState.MISSED
        else -> DayState.PLANNED
    }

    private fun ruleFor(date: LocalDate, rules: List<ScheduleRule>) = rules.lastOrNull {
        it.dayOfWeek == date.dayOfWeek && date >= it.validFrom && (it.validTo == null || date <= it.validTo)
    }
}
