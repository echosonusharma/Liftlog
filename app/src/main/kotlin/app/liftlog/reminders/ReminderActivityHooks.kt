package app.liftlog.reminders

import android.Manifest
import android.app.Activity
import android.app.Application
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import app.liftlog.MainActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** The parts of reminders that need the activity, kept out of it. */
class ReminderActivityHooks : Application.ActivityLifecycleCallbacks {
    private var resumed: Activity? = null

    /** Called when a schedule was just saved: the moment a reminder first makes sense. */
    suspend fun askForNotifications() = withContext(Dispatchers.Main) {
        val activity = resumed ?: return@withContext
        val permission = Manifest.permission.POST_NOTIFICATIONS
        val granted = activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED
        // A rationale is due only after a refusal. Settings offers it again; don't nag here.
        if (granted || activity.shouldShowRequestPermissionRationale(permission)) return@withContext
        activity.requestPermissions(arrayOf(permission), 1)
    }

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (savedInstanceState == null) dismissStarted(activity, activity.intent)
        (activity as? ComponentActivity)?.addOnNewIntentListener { dismissStarted(activity, it) }
    }

    /** Unlike a tap on the notification itself, a tap on an action leaves it on screen. */
    private fun dismissStarted(activity: Activity, intent: Intent?) {
        if (intent?.action != MainActivity.ACTION_START_WORKOUT) return
        intent.reminderWorkout()?.let { ReminderNotifications(activity.applicationContext).dismiss(it) }
    }

    override fun onActivityResumed(activity: Activity) { resumed = activity }
    override fun onActivityPaused(activity: Activity) { if (resumed === activity) resumed = null }
    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
