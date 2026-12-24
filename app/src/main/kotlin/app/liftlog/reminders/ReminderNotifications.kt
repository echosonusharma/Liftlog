package app.liftlog.reminders

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.net.Uri
import android.text.format.DateFormat
import app.liftlog.MainActivity
import app.liftlog.R
import app.liftlog.core.schedule.PlannedWorkout
import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

private const val REMINDER_ID = 1

class ReminderNotifications(private val context: Context) {
    private val manager = context.getSystemService(NotificationManager::class.java)

    fun show(workout: PlannedWorkout, now: Instant, zone: ZoneId) {
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "Workout reminders", NotificationManager.IMPORTANCE_HIGH),
        )
        // Start and Skip mean today's workout, so the reminder must not linger into later days.
        val midnight = workout.date.plusDays(1).atStartOfDay(zone).toInstant()
        val lifetime = maxOf(Duration.between(now, midnight), Duration.ofHours(1))

        val open = Intent(context, MainActivity::class.java).setAction(Intent.ACTION_MAIN)
        val start = Intent(context, MainActivity::class.java).setAction(MainActivity.ACTION_START_WORKOUT)
        val notification = Notification.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(context.getColor(R.color.plate))
            .setCategory(Notification.CATEGORY_REMINDER)
            .setContentTitle("Workout at ${timeFormatter(context).format(workout.time)}")
            .setContentIntent(activity(open, workout))
            .setAutoCancel(true)
            .setTimeoutAfter(lifetime.toMillis())
            .addAction(action("Start", activity(start, workout)))
            .addAction(action("Snooze", broadcast(ReminderReceiver.ACTION_SNOOZE, workout)))
            .addAction(action("Skip", broadcast(ReminderReceiver.ACTION_SKIP, workout)))
            .build()
        manager.notify(workout.toKey(), REMINDER_ID, notification)
    }

    fun dismiss(workout: PlannedWorkout) = manager.cancel(workout.toKey(), REMINDER_ID)

    fun shown(): List<PlannedWorkout> = manager.activeNotifications
        .filter { it.id == REMINDER_ID }
        .mapNotNull { it.tag?.let(::workoutFromKey) }

    private fun action(title: String, intent: PendingIntent) = Notification.Action.Builder(null as Icon?, title, intent).build()

    // The occurrence goes in the data Uri because extras do not tell PendingIntents apart.
    private fun activity(intent: Intent, workout: PlannedWorkout) = PendingIntent.getActivity(
        context, 0,
        intent.setData(workout.toUri()).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(action: String, workout: PlannedWorkout) = PendingIntent.getBroadcast(
        context, 0,
        Intent(context, ReminderReceiver::class.java).setAction(action).setData(workout.toUri()),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val CHANNEL = "reminders"
    }
}

private fun PlannedWorkout.toUri(): Uri = Uri.parse("liftlog://reminder/${toKey()}")

fun Intent.reminderWorkout(): PlannedWorkout? = data?.path?.removePrefix("/")?.let(::workoutFromKey)

/** Follows the phone's 12/24-hour setting. */
fun timeFormatter(context: Context): DateTimeFormatter =
    DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(context)) "HH:mm" else "h:mm a")
