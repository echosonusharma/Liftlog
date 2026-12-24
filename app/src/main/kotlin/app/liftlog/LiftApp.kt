package app.liftlog

import android.app.Application
import android.content.Context
import app.liftlog.data.LiftDatabase
import app.liftlog.data.ScheduleRepository
import app.liftlog.data.WorkoutRepository
import app.liftlog.reminders.ReminderActivityHooks
import app.liftlog.reminders.Reminders
import app.liftlog.settings.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class AppContainer(context: Context) {
    private val db by lazy { LiftDatabase.open(context.applicationContext) }
    val schedule by lazy { ScheduleRepository(db.schedule()) }
    val workouts by lazy { WorkoutRepository(db.workouts()) }
    val settings by lazy { SettingsStore(context.applicationContext) }
    val reminders by lazy { Reminders(context.applicationContext, schedule, workouts, settings) }

    /** For work that must outlive a screen or a broadcast. Never runs on the main thread. */
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
}

class LiftApp : Application() {
    val container by lazy { AppContainer(this) }

    override fun onCreate() {
        super.onCreate()
        val hooks = ReminderActivityHooks()
        registerActivityLifecycleCallbacks(hooks)
        container.scope.launch { container.reminders.watch(onScheduleSaved = hooks::askForNotifications) }
    }
}

val Context.container: AppContainer get() = (applicationContext as LiftApp).container
