package app.liftlog.workout

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.liftlog.container
import app.liftlog.data.SetEntity
import app.liftlog.day.formatVolume
import app.liftlog.speech.AndroidSpeechInput
import app.liftlog.speech.SpeechState
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.LiftCard
import app.liftlog.ui.Motion
import app.liftlog.ui.RowCardBottom
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.rememberLast
import app.liftlog.ui.theme.Hue
import java.time.Duration
import java.time.Instant
import kotlinx.coroutines.delay

private enum class Ask { Finish, Discard, CloseEntry }

@Composable
fun WorkoutScreen(onClose: () -> Unit) {
    val context = LocalContext.current
    val app = context.applicationContext
    val vm: WorkoutViewModel = viewModel(
        factory = viewModelFactory { initializer { WorkoutViewModel(app.container.workouts, AndroidSpeechInput(app)) } },
    )
    val workout by vm.workout.collectAsStateWithLifecycle()
    val closed by vm.closed.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val picker by vm.picker.collectAsStateWithLifecycle()
    val model by vm.speech.model.collectAsStateWithLifecycle()
    var ask by rememberSaveable { mutableStateOf<Ask?>(null) }

    // Popping twice would also close the screen underneath.
    var left by remember { mutableStateOf(false) }
    val leave = {
        if (!left) {
            left = true
            onClose()
        }
    }
    LaunchedEffect(closed) { if (closed) leave() }

    val activity = LocalActivity.current
    fun micGranted() = context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
    var micBlocked by rememberSaveable { mutableStateOf(false) }
    val askForMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        // Android stops showing its dialog after repeated refusals; only settings can undo that.
        micBlocked = !granted && activity?.shouldShowRequestPermissionRationale(Manifest.permission.RECORD_AUDIO) == false
        // Without permission this reports why listening can't start.
        vm.startListening()
    }
    val speak = { if (micGranted()) vm.startListening() else askForMic.launch(Manifest.permission.RECORD_AUDIO) }

    LifecycleStartEffect(vm) {
        if (micGranted()) micBlocked = false
        vm.speech.onForeground()
        onStopOrDispose { if (activity?.isChangingConfigurations != true) vm.speech.onBackground() }
    }
    DebugTranscripts(vm::onTranscript)

    val sheetOpen = draft != null || picker != null
    Box(Modifier.fillMaxSize()) {
        // Screen readers would otherwise wander into the content behind the sheet.
        Column(Modifier.fillMaxSize().statusBarsPadding().then(if (sheetOpen) Modifier.clearAndSetSemantics { } else Modifier)) {
            ScreenHeader("Workout", onBack = leave) {
                TextButton({ ask = if (workout?.exercises.isNullOrEmpty()) Ask.Discard else Ask.Finish }, enabled = workout != null) {
                    Text("Finish")
                }
                MoreMenu(onDiscard = { ask = Ask.Discard })
            }
            ElapsedTime(workout?.startedAt)
            // Built only once loaded, so the first cards are simply there instead of fading in one by one.
            workout?.let { LoggedExercises(it.exercises, vm::openSet, Modifier.weight(1f)) } ?: Spacer(Modifier.weight(1f))
            VoiceBarHost(
                vm, micBlocked, onSpeak = speak,
                onOpenSettings = {
                    context.startActivity(
                        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
                    )
                },
            )
        }

        AnimatedVisibility(draft != null, enter = EnterTransition.None, exit = ExitTransition.None) {
            val d = rememberLast(draft) ?: return@AnimatedVisibility
            val saving by vm.saving.collectAsStateWithLifecycle()
            val saveFailed by vm.saveFailed.collectAsStateWithLifecycle()
            val close = { if (d.hasUnsavedWork()) ask = Ask.CloseEntry else vm.closeDraft() }
            BackHandler(draft != null) { close() }
            Box(if (picker != null) Modifier.clearAndSetSemantics { } else Modifier) {
                EntrySheet(
                    d, catalog, saving, saveFailed,
                    canSpeak = model.canListen,
                    onEdit = vm::editDraft,
                    onPick = vm::openPicker,
                    onDelete = { d.correction?.let { vm.deleteSet(it.target) } },
                    onTryAgain = {
                        vm.tryAgain()
                        speak()
                    },
                    onSave = vm::save,
                    onClose = close,
                )
            }
        }
        AnimatedVisibility(picker != null, enter = EnterTransition.None, exit = ExitTransition.None) {
            val target = rememberLast(picker) ?: return@AnimatedVisibility
            val heard = (target as? PickerTarget.Change)?.let { t -> draft?.exercises?.find { it.key == t.exerciseKey } }
            ExercisePicker(
                catalog,
                heardName = heard?.takeIf { it.exerciseId == null }?.spokenName.orEmpty(),
                onChoose = vm::choose,
                onCreate = vm::createExercise,
                onClose = vm::closePicker,
            )
        }
    }

    when (ask) {
        Ask.Finish -> workout?.let { FinishDialog(it, onFinish = vm::finish, onDismiss = { ask = null }) }
        Ask.Discard -> {
            val sets = workout?.sets?.size ?: 0
            ConfirmDialog(
                title = if (sets == 0) "Nothing logged yet" else "Discard workout?",
                text = if (sets == 0) "Discard this workout, or keep going?" else "${count(sets, "set")} will be deleted. This can't be undone.",
                confirm = "Discard", dismiss = "Keep going",
                onConfirm = vm::discard, onDismiss = { ask = null },
            )
        }
        Ask.CloseEntry -> if (draft != null) ConfirmDialog(
            title = "Discard this entry?",
            text = "It hasn't been saved to your workout.",
            confirm = "Discard", dismiss = "Keep editing",
            onConfirm = vm::closeDraft, onDismiss = { ask = null },
        )
        null -> Unit
    }
}

/** Collects the speech state here because the audio level changes many times a second. */
@Composable
private fun VoiceBarHost(vm: WorkoutViewModel, micBlocked: Boolean, onSpeak: () -> Unit, onOpenSettings: () -> Unit) {
    val state by vm.speech.state.collectAsStateWithLifecycle()
    val model by vm.speech.model.collectAsStateWithLifecycle()
    val listening = state is SpeechState.Listening
    val view = LocalView.current
    DisposableEffect(view, listening) {
        view.keepScreenOn = listening
        onDispose { view.keepScreenOn = false }
    }
    VoiceBar(
        state, model, micBlocked,
        onMic = { if (listening) vm.speech.stop() else onSpeak() },
        onDownload = vm.speech::downloadModel,
        onOpenSettings = onOpenSettings,
        onAddExercise = { vm.openPicker(PickerTarget.NewExercise) },
    )
}

@Composable
private fun MoreMenu(onDiscard: () -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton({ open = true }) { Icon(Icons.Outlined.MoreVert, contentDescription = "More options") }
        DropdownMenu(open, { open = false }) {
            DropdownMenuItem({ Text("Discard workout") }, {
                open = false
                onDiscard()
            })
        }
    }
}

/** Holds its own clock so that a tick redraws only this text. */
@Composable
private fun ElapsedTime(startedAt: Instant?) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    var elapsed by remember(startedAt) { mutableStateOf(startedAt?.let { Duration.between(it, Instant.now()) } ?: Duration.ZERO) }
    LaunchedEffect(startedAt, lifecycle) {
        if (startedAt == null) return@LaunchedEffect
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                elapsed = Duration.between(startedAt, Instant.now())
                // Sleeping to the next whole second keeps ticks even instead of drifting.
                delay(1000L - Math.floorMod(elapsed.toMillis(), 1000L))
            }
        }
    }
    // Blank until the start is known: a running workout must not flash 0:00.
    Text(if (startedAt == null) " " else formatElapsed(elapsed), Modifier.padding(horizontal = ScreenPadding), style = MaterialTheme.typography.displayLarge, maxLines = 1)
}

@Composable
private fun LoggedExercises(exercises: List<LoggedExercise>, onOpenSet: (SetEntity) -> Unit, modifier: Modifier) {
    LazyColumn(
        modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = ScreenPadding, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(CardGap),
    ) {
        if (exercises.isEmpty()) item { Muted("Nothing logged yet. Your sets will show up here.") }
        items(exercises, key = { it.def.id }) { ex ->
            LiftCard(Modifier.animateItem(Motion.arrive(), Motion.arrive(), Motion.leave()), bottomPadding = RowCardBottom) {
                CardHeader(
                    Icons.Outlined.FitnessCenter, Hue.Violet, ex.def.name,
                    supporting = if (ex.last.isEmpty()) null else "Last time: ${formatSets(ex.last)}",
                )
                Spacer(Modifier.height(4.dp))
                groupSets(ex.sets).forEach { SetGroupRows(it, onOpenSet) }
            }
        }
    }
}

@Composable
private fun SetGroupRows(group: SetGroup, onOpenSet: (SetEntity) -> Unit) {
    var expanded by rememberSaveable(group.sets[0].id) { mutableStateOf(false) }
    if (group.sets.size == 1) {
        SetRow("Set ${group.firstNumber}", group.label, "Edit set", { onOpenSet(group.sets[0]) })
        return
    }
    val last = group.firstNumber + group.sets.size - 1
    SetRow("Sets ${group.firstNumber}–$last", group.label, if (expanded) "Collapse" else "Show each set", { expanded = !expanded }) {
        Icon(if (expanded) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, contentDescription = null)
    }
    if (expanded) group.sets.forEachIndexed { i, set ->
        SetRow("Set ${group.firstNumber + i}", formatSet(set.values), "Edit set", { onOpenSet(set) }, Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun SetRow(
    name: String,
    value: String,
    clickLabel: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) = Row(
    Modifier.fillMaxWidth().clickable(onClickLabel = clickLabel, onClick = onClick).heightIn(min = 48.dp).then(modifier),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) {
    Muted(name)
    Text(value, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
    trailing()
}

@Composable
private fun FinishDialog(workout: WorkoutUi, onFinish: () -> Unit, onDismiss: () -> Unit) {
    val duration = remember { Duration.between(workout.startedAt, Instant.now()) }
    val volume = volumeKg(workout.sets)
    ConfirmDialog(
        title = "Finish workout?",
        text = listOfNotNull(
            formatDuration(duration),
            count(workout.exercises.size, "exercise"),
            count(workout.sets.size, "set"),
            if (volume > 0) "${formatVolume(volume)} kg volume" else null,
        ).joinToString("\n"),
        confirm = "Finish", dismiss = "Keep going", destructive = false,
        onConfirm = onFinish, onDismiss = onDismiss,
    )
}

@Composable
private fun ConfirmDialog(
    title: String,
    text: String,
    confirm: String,
    dismiss: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    destructive: Boolean = true,
) = AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text(title) },
    text = { Text(text) },
    confirmButton = {
        TextButton({
            onDismiss()
            onConfirm()
        }) { Text(confirm, color = if (destructive) MaterialTheme.colorScheme.error else Color.Unspecified) }
    },
    dismissButton = { TextButton(onDismiss) { Text(dismiss) } },
)
