package app.liftlog.schedule

import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.Scheduler
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime

val DefaultTime: LocalTime = LocalTime.of(18, 0)

/** The weekly schedule being edited. [commonTime] also seeds days that have no time of their own. */
data class ScheduleDraft(
    val days: Set<DayOfWeek> = emptySet(),
    val sameTime: Boolean = true,
    val commonTime: LocalTime = DefaultTime,
    val ownTimes: Map<DayOfWeek, LocalTime> = emptyMap(),
) {
    val sortedDays: List<DayOfWeek> get() = days.sorted()

    fun timeOf(day: DayOfWeek): LocalTime = if (sameTime) commonTime else ownTimes[day] ?: commonTime

    fun withCount(count: Int) = copy(days = Scheduler.evenSplit(count))

    fun toggle(day: DayOfWeek) = copy(days = if (day in days) days - day else days + day)

    fun withTime(day: DayOfWeek, time: LocalTime) = copy(ownTimes = ownTimes + (day to time))

    fun withCommonTime(time: LocalTime) = copy(commonTime = time)

    /** Turning it on takes the first day's time; turning it off starts every day from the shared one. */
    fun withSameTime(on: Boolean) =
        if (on) copy(sameTime = true, commonTime = sortedDays.firstOrNull()?.let(::timeOf) ?: commonTime)
        else copy(sameTime = false, ownTimes = emptyMap())

    fun toWeekly(): Map<DayOfWeek, LocalTime> = days.associateWith(::timeOf)

    companion object {
        fun from(weekly: Map<DayOfWeek, LocalTime>): ScheduleDraft {
            val times = weekly.values.distinct()
            return ScheduleDraft(
                days = weekly.keys,
                sameTime = times.size <= 1,
                commonTime = times.singleOrNull() ?: DefaultTime,
                ownTimes = weekly,
            )
        }
    }
}

/** Replacing the weekly schedule drops these, so the user is told when there are any. */
fun hasUpcomingChanges(overrides: List<ScheduleOverride>, today: LocalDate): Boolean =
    overrides.any { it.originalDate >= today }

/**
 * Workouts whose own date has passed but that were moved to today or later. Replacing the
 * schedule leaves them in place, which is wrong once the user asks for no workouts at all.
 */
fun leftoverMoves(overrides: List<ScheduleOverride>, today: LocalDate): List<LocalDate> =
    overrides.filter { o -> o.originalDate < today && o.movedTo.let { it != null && it >= today } }.map { it.originalDate }
