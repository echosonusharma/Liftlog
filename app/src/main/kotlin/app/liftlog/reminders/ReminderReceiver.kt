package app.liftlog.reminders

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import app.liftlog.container
import kotlinx.coroutines.launch

/** The alarm, the notification's Snooze and Skip, and system events that move or clear alarms. */
class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val container = context.container
        val workout = intent.reminderWorkout()
        val pending = goAsync()
        container.scope.launch {
            try {
                when (intent.action) {
                    ACTION_SNOOZE -> workout?.let { container.reminders.snooze(it) }
                    ACTION_SKIP -> workout?.let { container.reminders.skip(it) }
                    ACTION_ALARM,
                    Intent.ACTION_BOOT_COMPLETED,
                    Intent.ACTION_MY_PACKAGE_REPLACED,
                    Intent.ACTION_TIME_CHANGED,
                    Intent.ACTION_TIMEZONE_CHANGED -> container.reminders.sync(catchUp = true)
                }
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val ACTION_ALARM = "app.liftlog.REMINDER_ALARM"
        const val ACTION_SNOOZE = "app.liftlog.REMINDER_SNOOZE"
        const val ACTION_SKIP = "app.liftlog.REMINDER_SKIP"
    }
}
