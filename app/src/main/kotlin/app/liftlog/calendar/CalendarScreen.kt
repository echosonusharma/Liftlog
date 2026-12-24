package app.liftlog.calendar

import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import java.time.LocalDate

@Composable
fun CalendarScreen(onOpenDay: (LocalDate) -> Unit, onOpenWorkout: () -> Unit, onEditSchedule: () -> Unit) {
    Text("CalendarScreen")
}
