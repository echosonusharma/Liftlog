package app.liftlog.day

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DatePickerState
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialog
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.ui.SecondaryButton
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import java.util.Locale

@Composable
fun MoveWorkoutDialog(
    workout: PlannedWorkout,
    book: PlanBook,
    is24Hour: Boolean,
    onMove: (LocalDate, LocalTime) -> Unit,
    onDismiss: () -> Unit,
) {
    var date by remember { mutableStateOf(workout.date) }
    var time by remember { mutableStateOf(workout.time) }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Move workout") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                PickerButton("Date: ${shortDate(date)}") { pickDate = true }
                PickerButton("Time: ${formatTime(time, is24Hour)}") { pickTime = true }
                Text("Only this workout changes. Days that already have one can't be picked.", style = MaterialTheme.typography.bodySmall)
            }
        },
        confirmButton = {
            TextButton({ onMove(date, time) }, enabled = date != workout.date || time != workout.time) { Text("Move") }
        },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
    if (pickDate) MoveDatePicker(workout, date, book, onPick = { date = it; pickDate = false }, onDismiss = { pickDate = false })
    if (pickTime) LiftTimePicker("Workout time", time, is24Hour, onPick = { time = it; pickTime = false }, onDismiss = { pickTime = false })
}

@Composable
private fun PickerButton(text: String, onClick: () -> Unit) =
    SecondaryButton(text, onClick)

// The Material date picker speaks UTC midnights, independent of the device's zone.
private fun LocalDate.toPickerMillis() = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
private fun Long.toPickerDate() = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun MoveDatePicker(
    workout: PlannedWorkout,
    selected: LocalDate,
    book: PlanBook,
    onPick: (LocalDate) -> Unit,
    onDismiss: () -> Unit,
) {
    val years = book.today.year..maxOf(book.today.year, workout.date.year) + 1
    val state = remember(workout, book) {
        DatePickerState(
            // Weeks start on Monday, as in the app's own calendar, whatever the phone's region.
            locale = Locale.UK,
            initialSelectedDateMillis = selected.toPickerMillis(),
            yearRange = years,
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = book.canMoveTo(workout, utcTimeMillis.toPickerDate())
                override fun isSelectableYear(year: Int) = year in years
            },
        )
    }
    val picked = state.selectedDateMillis?.toPickerDate()?.takeIf { book.canMoveTo(workout, it) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ picked?.let(onPick) }, enabled = picked != null) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) {
        DatePicker(state, Modifier.verticalScroll(rememberScrollState()), title = null, headline = null, showModeToggle = false)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LiftTimePicker(title: String, time: LocalTime, is24Hour: Boolean, onPick: (LocalTime) -> Unit, onDismiss: () -> Unit) {
    val state = rememberTimePickerState(time.hour, time.minute, is24Hour)
    TimePickerDialog(
        onDismissRequest = onDismiss,
        title = { Text(title, Modifier.padding(bottom = 20.dp), style = MaterialTheme.typography.titleMedium) },
        confirmButton = { TextButton({ onPick(LocalTime.of(state.hour, state.minute)) }) { Text("OK") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    ) { TimePicker(state) }
}

/** For actions that cannot be undone. */
@Composable
fun ConfirmDialog(title: String, text: String, confirm: String, dismiss: String = "Cancel", onConfirm: () -> Unit, onDismiss: () -> Unit) =
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = { TextButton(onConfirm) { Text(confirm, color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
    )
