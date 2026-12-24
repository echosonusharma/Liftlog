package app.liftlog.reminders

import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.core.schedule.Scheduler
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class Snooze(val workout: PlannedWorkout, val at: Instant)

data class Reminder(val workout: PlannedWorkout, val at: Instant)

/** A reminder missed by more than this (phone off) is no longer useful. */
val LATE_LIMIT: Duration = Duration.ofHours(1)

/**
 * The earliest reminder still to be shown; its time may already have passed, meaning "show it now".
 *
 * [handled] workouts were already shown. They are compared by date and time too, so a workout moved
 * after its reminder gets a new one. Regular and snoozed reminders due at or before [since] are gone.
 */
fun nextReminder(
    now: Instant,
    zone: ZoneId,
    rules: List<ScheduleRule>,
    overrides: List<ScheduleOverride>,
    snooze: Snooze?,
    handled: Set<PlannedWorkout>,
    since: Instant,
): Reminder? {
    val floor = maxOf(minOf(since, now), now - LATE_LIMIT)
    val today = now.atZone(zone).toLocalDate()
    // Past the last rule start and override the weeks are all alike, so two more of them are enough.
    val lastChange = (rules.map { it.validFrom } + overrides.flatMap { listOfNotNull(it.originalDate, it.movedTo) } + today).max()
    val plan = Scheduler.plan(today.minusDays(2), lastChange.plusDays(15), rules, overrides)

    val regular = plan.values.asSequence()
        .filter { it !in handled }
        .map { Reminder(it, it.date.atTime(it.time).atZone(zone).toInstant()) }
        .firstOrNull { it.at > floor }
    // A snooze dies with its workout: skipped, moved or rescheduled since.
    val snoozed = snooze
        ?.takeIf { it.at > floor && plan[it.workout.date] == it.workout }
        ?.let { Reminder(it.workout, it.at) }
    return listOfNotNull(snoozed, regular).minByOrNull { it.at }
}

/** Identifies one occurrence in intents, notification tags and preferences. */
fun PlannedWorkout.toKey() = "$originalDate/$date/$time"

fun workoutFromKey(key: String): PlannedWorkout? = runCatching {
    val (original, date, time) = key.split("/")
    PlannedWorkout(LocalDate.parse(date), LocalTime.parse(time), LocalDate.parse(original))
}.getOrNull()
