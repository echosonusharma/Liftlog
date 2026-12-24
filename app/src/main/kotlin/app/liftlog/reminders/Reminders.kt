package app.liftlog.reminders

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.core.schedule.Scheduler
import app.liftlog.data.ScheduleRepository
import app.liftlog.data.WorkoutRepository
import app.liftlog.settings.SettingsStore
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/** Keeps exactly one system alarm set, for the next reminder, and shows the ones that are due. */
class Reminders(
    private val context: Context,
    private val schedule: ScheduleRepository,
    private val workouts: WorkoutRepository,
    private val settings: SettingsStore,
) {
    private val store = ReminderStateStore(context)
    private val notifications = ReminderNotifications(context)
    private val lock = Mutex()

    private data class Watched(
        val rules: List<ScheduleRule>,
        val overrides: List<ScheduleOverride>,
        val activeSession: Long?,
        val on: Boolean,
    )

    /** Syncs now and after every relevant change, for as long as the process lives. */
    suspend fun watch(onScheduleSaved: suspend () -> Unit) {
        var previous: Watched? = null
        combine(
            schedule.rules,
            schedule.overrides,
            workouts.active.map { it?.session?.id },
            settings.settings.map { it.reminders },
            ::Watched,
        ).distinctUntilChanged().collect { current ->
            val before = previous
            previous = current
            val scheduled = sync(catchUp = before == null)
            if (scheduled && before != null && before.rules != current.rules) onScheduleSaved()
        }
    }

    /**
     * Shows what is due and sets the alarm for what comes next. True if an alarm is set.
     *
     * [catchUp] also shows reminders missed while the phone was off. It is false after an edit:
     * choosing a time earlier today is not a missed reminder.
     */
    suspend fun sync(catchUp: Boolean): Boolean = lock.withLock {
        val now = Instant.now()
        val zone = ZoneId.systemDefault()
        val today = now.atZone(zone).toLocalDate()
        val rules = schedule.rules.first()
        val overrides = schedule.overrides.first()

        notifications.shown().forEach {
            val planned = Scheduler.plan(it.date, it.date, rules, overrides)[it.date] == it
            if (!planned || trained(it, today)) notifications.dismiss(it)
        }

        val saved = store.read()
        var state = saved.copy(
            // Kept past the day itself so a clock or zone change cannot repeat a reminder.
            handled = saved.handled.filter { it.date in today.minusDays(2)..today.plusDays(2) }.toSet(),
        )
        if (!settings.current().reminders) {
            store.write(state.copy(since = now, snooze = null))
            setAlarm(null)
            return@withLock false
        }

        val lastSync = saved.since ?: now
        // An alarm can be due but not delivered yet while an edit is being synced; a minute covers it.
        val since = if (catchUp) lastSync else maxOf(lastSync, now - Duration.ofMinutes(1))
        var next = nextReminder(now, zone, rules, overrides, state.snooze, state.handled, since)
        while (next != null && next.at <= now) {
            val due = next.workout
            if (!trained(due, today)) notifications.show(due, now, zone)
            state = state.copy(
                handled = state.handled + due,
                snooze = state.snooze.takeIf { it?.workout != due },
            )
            next = nextReminder(now, zone, rules, overrides, state.snooze, state.handled, since)
        }
        // Alarm first: if the process dies in between, the worst case is a repeated reminder.
        setAlarm(next?.at)
        store.write(state.copy(since = now))
        next != null
    }

    suspend fun snooze(workout: PlannedWorkout) {
        lock.withLock {
            val state = store.read()
            val at = Instant.now() + Duration.ofMinutes(settings.current().snoozeMinutes.toLong())
            store.write(state.copy(handled = state.handled + workout, snooze = Snooze(workout, at)))
            notifications.dismiss(workout)
        }
        sync(catchUp = true)
    }

    suspend fun skip(workout: PlannedWorkout) {
        notifications.dismiss(workout)
        schedule.skip(workout.originalDate)
        sync(catchUp = true)
    }

    /** A snooze can run past midnight, so a session on the day it ends up on counts as well. */
    private suspend fun trained(workout: PlannedWorkout, today: LocalDate) =
        workouts.sessions(workout.date, maxOf(workout.date, today)).first().isNotEmpty()

    private fun setAlarm(at: Instant?) {
        val alarms = context.getSystemService(AlarmManager::class.java)
        // One identity for the only alarm there is: setting it replaces the previous one.
        val intent = PendingIntent.getBroadcast(
            context, 0,
            Intent(context, ReminderReceiver::class.java).setAction(ReminderReceiver.ACTION_ALARM),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        // Not setAlarmClock: that would put a permanent alarm icon in the status bar.
        if (at == null) alarms.cancel(intent)
        else alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at.toEpochMilli(), intent)
    }
}
