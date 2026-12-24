package app.liftlog.day

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import java.time.LocalDate

@Composable
fun DayScreen(date: LocalDate, onBack: () -> Unit, onOpenWorkout: () -> Unit) {
    Text("DayScreen")
}
