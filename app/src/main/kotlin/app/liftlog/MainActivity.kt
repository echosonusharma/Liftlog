package app.liftlog

import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import app.liftlog.ui.LiftNavigation
import app.liftlog.ui.theme.LiftTheme

class MainActivity : ComponentActivity() {
    private var startWorkout by mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bars = SystemBarStyle.dark(Color.TRANSPARENT)
        enableEdgeToEdge(bars, bars)
        // On recreation the old intent is redelivered; the user already acted on it.
        if (savedInstanceState == null) readIntent(intent)
        setContent {
            LiftTheme { LiftNavigation(startWorkout, onStartWorkoutHandled = { startWorkout = false }) }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readIntent(intent)
    }

    private fun readIntent(intent: Intent) {
        if (intent.action == ACTION_START_WORKOUT) startWorkout = true
    }

    companion object {
        /** Opens the workout screen, starting or resuming today's session. */
        const val ACTION_START_WORKOUT = "app.liftlog.START_WORKOUT"
    }
}
