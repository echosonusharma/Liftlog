package app.liftlog.day

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.container
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.schedule.DayState
import app.liftlog.data.SessionEntity
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.LiftCard
import app.liftlog.ui.RowCardBottom
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.SecondaryButton
import app.liftlog.ui.StatValue
import java.time.Duration
import java.time.LocalDate
import java.time.ZoneId

@Composable
fun DayScreen(date: LocalDate, onBack: () -> Unit, onOpenWorkout: () -> Unit) {
    val container = LocalContext.current.container
    val vm = viewModel<DayViewModel>(key = "day-$date", factory = DayViewModel.factory(date, container))
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    OnToday(vm::onToday)
    PlanNotices(vm.editor, snackbar)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader(longDate(date, state?.book?.today ?: LocalDate.now()), onBack)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding()) {
                state?.let { DayContent(date, it, vm, onOpenWorkout) }
            }
        }
        SnackbarHost(snackbar, Modifier.navigationBarsPadding().align(Alignment.BottomCenter))
    }
}

@Composable
private fun DayContent(date: LocalDate, state: DayUiState, vm: DayViewModel, onOpenWorkout: () -> Unit) {
    var editing by remember { mutableStateOf<SetEntity?>(null) }
    var deletingSet by remember { mutableStateOf<SetEntity?>(null) }
    var deletingSession by remember { mutableStateOf<SessionWithSets?>(null) }
    val running = state.active?.showsOn(date, state.book.today) == true

    Column(
        Modifier.padding(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        if (running || state.state != DayState.DONE) {
            PlanCard(date, state.book, state.state, state.active, vm.editor, onOpenWorkout)
        }
        state.finished.forEach { session ->
            SessionCard(session, onDelete = { deletingSession = session })
            groupByExercise(session.sets, state.exercises).forEach { log -> ExerciseCard(log, onEdit = { editing = it }) }
        }
        if (state.state == DayState.DONE && date == state.book.today && !running) {
            SecondaryButton("Start another workout", onOpenWorkout)
        }
    }

    editing?.let { set ->
        EditSetDialog(
            set, state.exercises[set.exerciseId],
            onSave = { vm.updateSet(set, it); editing = null },
            onDelete = { deletingSet = set; editing = null },
            onDismiss = { editing = null },
        )
    }
    deletingSet?.let { set ->
        ConfirmDialog(
            "Delete this set?", "${describe(SetRun(listOf(set)))} will be removed. This can't be undone.", "Delete set",
            onConfirm = { vm.deleteSet(set); deletingSet = null }, onDismiss = { deletingSet = null },
        )
    }
    deletingSession?.let { session ->
        ConfirmDialog(
            "Delete this workout?", "${plural(session.sets.size, "set")} will be removed. This can't be undone.", "Delete workout",
            onConfirm = { vm.deleteSession(session.session); deletingSession = null }, onDismiss = { deletingSession = null },
        )
    }
}

@Composable
private fun SessionCard(session: SessionWithSets, onDelete: () -> Unit) = LiftCard {
    CardHeader(Icons.Outlined.Check, MaterialTheme.colorScheme.primary, "Workout done", timeRange(session.session)) {
        IconButton(onDelete) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Delete workout", tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    val duration = Duration.between(session.session.startedAt, session.session.endedAt)
    SummaryStats(session.sets.size, volumeKg(session.sets), duration, Modifier.padding(top = 16.dp))
    if (session.sets.isEmpty()) Text(
        "No sets logged.", Modifier.padding(top = 12.dp),
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun timeRange(session: SessionEntity): String {
    val is24Hour = rememberIs24Hour()
    val zone = ZoneId.systemDefault()
    return listOfNotNull(session.startedAt, session.endedAt).joinToString(" to ") {
        formatTime(it.atZone(zone).toLocalTime(), is24Hour)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SummaryStats(sets: Int, volumeKg: Double, duration: Duration, modifier: Modifier = Modifier) = FlowRow(
    modifier.fillMaxWidth(),
    horizontalArrangement = Arrangement.spacedBy(24.dp),
    verticalArrangement = Arrangement.spacedBy(12.dp),
) {
    Stat("Sets", sets.toString())
    if (volumeKg > 0) Stat("Volume", formatVolume(volumeKg), "kg")
    Stat("Duration", formatDuration(duration))
}

@Composable
private fun Stat(label: String, value: String, unit: String? = null) = Column {
    Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    StatValue(value, unit, style = MaterialTheme.typography.headlineSmall)
}

@Composable
private fun ExerciseCard(log: ExerciseLog, onEdit: (SetEntity) -> Unit) = LiftCard(bottomPadding = RowCardBottom) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 4.dp)) {
        Text(log.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Text(plural(log.setCount, "set"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    log.runs.forEachIndexed { index, run ->
        if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        if (run.sets.size == 1) SetRow(describe(run), Icons.Outlined.Edit, "Edit set") { onEdit(run.sets.first()) }
        else {
            var open by rememberSaveable(run.sets.first().id) { mutableStateOf(false) }
            SetRow(
                describe(run),
                if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore,
                if (open) "Hide single sets" else "Show single sets",
            ) { open = !open }
            if (open) run.sets.forEachIndexed { i, set ->
                SetRow("Set ${i + 1}: ${describe(SetRun(listOf(set)))}", Icons.Outlined.Edit, "Edit set", Modifier.padding(start = 16.dp)) { onEdit(set) }
            }
        }
    }
}

@Composable
private fun SetRow(text: String, icon: ImageVector, action: String, modifier: Modifier = Modifier, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = action, onClick = onClick).heightIn(min = 48.dp).then(modifier),
    verticalAlignment = Alignment.CenterVertically,
) {
    Text(text, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    Icon(icon, contentDescription = null, Modifier.size(20.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun EditSetDialog(
    set: SetEntity,
    exercise: ExerciseDef?,
    onSave: (SetEdit) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
) {
    var repsText by rememberSaveable { mutableStateOf(set.reps?.toString().orEmpty()) }
    val shownWeight = set.weightKg?.let(::formatKg).orEmpty()
    var weightText by rememberSaveable { mutableStateOf(shownWeight) }
    var secondsText by rememberSaveable { mutableStateOf(set.durationSec?.toString().orEmpty()) }
    val reps = parseReps(repsText)
    // The field shows a rounded weight; leaving it alone must not round what is stored.
    val weight = if (weightText == shownWeight) Field.Value(set.weightKg) else parseWeight(weightText)
    val seconds = parseSeconds(secondsText)
    val edit = toSetEdit(reps, weight, seconds)
    val timed = exercise?.kind == ExerciseKind.DURATION

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(exercise?.name ?: "Edit set") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                NumberField("Weight (kg)", weightText, weight is Field.Invalid, "Number up to 1000", KeyboardType.Decimal) { weightText = it }
                if (!timed || set.reps != null) {
                    NumberField("Reps", repsText, reps is Field.Invalid, "Whole number, 1 to 999", KeyboardType.Number) { repsText = it }
                }
                if (timed || set.durationSec != null) {
                    // A plain text keyboard, because number pads have no colon.
                    NumberField("Duration", secondsText, seconds is Field.Invalid, "Seconds or m:ss, like 90 or 1:30", KeyboardType.Text) { secondsText = it }
                }
                TextButton(onDelete, contentPadding = PaddingValues(0.dp)) { Text("Delete set", color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = { TextButton({ edit?.let(onSave) }, enabled = edit != null) { Text("Save") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun NumberField(label: String, text: String, invalid: Boolean, hint: String, keyboard: KeyboardType, onChange: (String) -> Unit) =
    OutlinedTextField(
        text, onChange, Modifier.fillMaxWidth(), label = { Text(label) }, singleLine = true, isError = invalid,
        supportingText = if (invalid) { { Text(hint) } } else null,
        keyboardOptions = KeyboardOptions(keyboardType = keyboard),
    )
