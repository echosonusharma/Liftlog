package app.liftlog

import android.app.Application
import android.content.Context
import app.liftlog.data.LiftDatabase
import app.liftlog.data.ScheduleRepository
import app.liftlog.data.WorkoutRepository

class AppContainer(context: Context) {
    private val db by lazy { LiftDatabase.open(context.applicationContext) }
    val schedule by lazy { ScheduleRepository(db.schedule()) }
    val workouts by lazy { WorkoutRepository(db.workouts()) }
}

class LiftApp : Application() {
    val container by lazy { AppContainer(this) }
}

val Context.container: AppContainer get() = (applicationContext as LiftApp).container
