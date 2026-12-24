package app.liftlog.reminders

import android.content.Context
import androidx.core.content.edit
import app.liftlog.core.schedule.PlannedWorkout
import java.time.Instant

data class ReminderState(
    /** When reminders were last brought up to date; null before the first time. */
    val since: Instant?,
    val handled: Set<PlannedWorkout>,
    val snooze: Snooze?,
)

class ReminderStateStore(context: Context) {
    private val prefs = context.getSharedPreferences("reminders", Context.MODE_PRIVATE)

    fun read() = ReminderState(
        since = prefs.getLong("since", -1).takeIf { it >= 0 }?.let(Instant::ofEpochMilli),
        handled = prefs.getStringSet("handled", null).orEmpty().mapNotNull(::workoutFromKey).toSet(),
        snooze = prefs.getString("snooze", null)?.let(::workoutFromKey)
            ?.let { Snooze(it, Instant.ofEpochMilli(prefs.getLong("snoozeAt", 0))) },
    )

    // Committed, because the process may be killed as soon as the broadcast finishes.
    fun write(state: ReminderState) = prefs.edit(commit = true) {
        putLong("since", state.since?.toEpochMilli() ?: -1)
        putStringSet("handled", state.handled.map { it.toKey() }.toSet())
        putString("snooze", state.snooze?.workout?.toKey())
        putLong("snoozeAt", state.snooze?.at?.toEpochMilli() ?: 0)
    }
}
