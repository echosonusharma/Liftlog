package app.liftlog.day

import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.core.schedule.Scheduler
import java.time.LocalDate
import java.time.LocalTime

/** What a one-off change did to the workout that belonged on a date. */
sealed interface DayChange {
    data object Skipped : DayChange
    data class MovedAway(val to: LocalDate) : DayChange
    data object NewTime : DayChange
}

/** The schedule as seen on [today]: answers what is on a date and which changes are allowed. */
data class PlanBook(
    val today: LocalDate,
    val rules: List<ScheduleRule>,
    val overrides: List<ScheduleOverride>,
    val doneToday: Boolean,
) {
    val hasSchedule: Boolean get() = rules.any { rule -> rule.validTo.let { it == null || it >= today } }

    fun plannedOn(date: LocalDate): PlannedWorkout? = Scheduler.plan(date, date, rules, overrides)[date]

    fun usualTime(date: LocalDate): LocalTime? = Scheduler.plan(date, date, rules, emptyList())[date]?.time

    fun overrideOf(originalDate: LocalDate): ScheduleOverride? = overrides.find { it.originalDate == originalDate }

    fun changeOn(date: LocalDate): DayChange? {
        val change = overrideOf(date) ?: return null
        val usual = usualTime(date) ?: return null
        val to = change.movedTo
        return when {
            to == null -> DayChange.Skipped
            to != date -> DayChange.MovedAway(to)
            change.time != null && change.time != usual -> DayChange.NewTime
            else -> null
        }
    }

    /** The workout's own date is allowed, so that only its time can be changed. */
    fun canMoveTo(workout: PlannedWorkout, date: LocalDate): Boolean = when {
        date < today -> false
        date == workout.date -> true
        date == today && doneToday -> false
        else -> plannedOn(date) == null
    }

    /**
     * Restoring onto a date that has since taken another workout would hide that one,
     * because the scheduler keeps a single workout per date.
     */
    fun canRestore(originalDate: LocalDate): Boolean {
        if (originalDate < today || overrideOf(originalDate) == null || usualTime(originalDate) == null) return false
        val occupant = plannedOn(originalDate)
        return occupant == null || occupant.originalDate == originalDate
    }
}
