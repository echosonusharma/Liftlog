package app.liftlog.day

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Hotel
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.liftlog.core.schedule.DayState
import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.data.SessionEntity
import app.liftlog.ui.CardHeader
import app.liftlog.ui.LiftCard
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.StatValue
import app.liftlog.ui.theme.Hue
import java.time.LocalDate

/** The running workout is reachable from today even if it was started before midnight. */
fun SessionEntity.showsOn(date: LocalDate, today: LocalDate): Boolean = date == today || date == this.date

/** Whatever is on [date] apart from finished work: a running, planned, missed, moved or skipped workout, or rest. */
@Composable
fun PlanCard(
    date: LocalDate,
    book: PlanBook,
    state: DayState,
    active: SessionEntity?,
    editor: PlanEditor,
    onStart: () -> Unit,
    onClick: (() -> Unit)? = null,
) {
    if (active != null && active.showsOn(date, book.today)) {
        ActiveCard(active, onStart)
        return
    }
    val is24Hour = rememberIs24Hour()
    val planned = book.plannedOn(date)
    var moving by remember(date) { mutableStateOf<PlannedWorkout?>(null) }

    LiftCard(onClick = onClick) {
        val open: @Composable () -> Unit = { if (onClick != null) OpenDayIcon() }
        when {
            planned != null && state == DayState.MISSED -> CardHeader(
                Icons.Outlined.Close, MaterialTheme.colorScheme.onSurfaceVariant, "Missed",
                "Planned for ${formatTime(planned.time, is24Hour)}", trailing = { open() },
            )
            planned != null -> {
                CardHeader(
                    Icons.Outlined.FitnessCenter, Hue.Violet, "Workout planned",
                    if (planned.originalDate != date) "Moved from ${shortDate(planned.originalDate)}" else null,
                    trailing = { open() },
                )
                StatValue(
                    formatTime(planned.time, is24Hour), modifier = Modifier.padding(top = 16.dp),
                )
                if (date == book.today) PrimaryButton("Start workout", onStart, Modifier.padding(top = 16.dp))
                FlowRow(Modifier.fillMaxWidth().padding(top = 8.dp)) {
                    TextButton({ moving = planned }) { Text("Move") }
                    TextButton({ editor.skip(book, planned) }) { Text("Skip") }
                    if (planned.originalDate != date && book.canRestore(planned.originalDate)) {
                        TextButton({ editor.restore(book, planned.originalDate) }) { Text("Move back") }
                    }
                }
            }
            else -> CardHeader(
                Icons.Outlined.Hotel, Hue.Sky,
                if (book.changeOn(date) == DayChange.Skipped) "Skipped" else if (date < book.today) "No workout" else "Rest day",
                trailing = { open() },
            )
        }
        ChangeNote(date, book, editor)
        if (planned == null && date == book.today) {
            OutlinedButton(onStart, Modifier.fillMaxWidth().padding(top = 16.dp).heightIn(min = 48.dp)) { Text("Start a workout") }
        }
    }

    moving?.let { workout ->
        MoveWorkoutDialog(
            workout, book, is24Hour,
            onMove = { to, time -> editor.move(book, workout, to, time); moving = null },
            onDismiss = { moving = null },
        )
    }
}

@Composable
private fun ChangeNote(date: LocalDate, book: PlanBook, editor: PlanEditor) {
    val change = book.changeOn(date) ?: return
    Column(Modifier.padding(top = 8.dp)) {
        val note = when (change) {
            DayChange.Skipped -> null
            is DayChange.MovedAway -> "Moved to ${shortDate(change.to)}"
            DayChange.NewTime -> "Time changed for this day only"
        }
        if (note != null) Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        if (book.canRestore(date)) TextButton({ editor.restore(book, date) }) {
            Text(
                when (change) {
                    DayChange.Skipped -> "Restore workout"
                    is DayChange.MovedAway -> "Move back"
                    DayChange.NewTime -> "Use usual time"
                },
            )
        }
    }
}

@Composable
private fun ActiveCard(active: SessionEntity, onResume: () -> Unit) = LiftCard {
    CardHeader(Icons.Outlined.Timer, Hue.Mint, "Workout in progress")
    StatValue(formatElapsed(rememberElapsed(active.startedAt)), modifier = Modifier.padding(top = 16.dp))
    PrimaryButton("Resume workout", onResume, Modifier.padding(top = 16.dp))
}

@Composable
fun OpenDayIcon() = Icon(
    Icons.AutoMirrored.Outlined.KeyboardArrowRight, contentDescription = "Open day",
    tint = MaterialTheme.colorScheme.onSurfaceVariant,
)

/** Shows each schedule change once, with undo. */
@Composable
fun PlanNotices(editor: PlanEditor, host: SnackbarHostState) {
    val notice by editor.notice.collectAsStateWithLifecycle()
    LaunchedEffect(notice) {
        val shown = notice ?: return@LaunchedEffect
        val result = host.showSnackbar(shown.message, actionLabel = "Undo", duration = SnackbarDuration.Long)
        if (result == SnackbarResult.ActionPerformed) editor.undo(shown)
        editor.noticeShown(shown)
    }
}
