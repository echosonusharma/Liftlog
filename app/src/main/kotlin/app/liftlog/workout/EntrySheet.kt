package app.liftlog.workout

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.ScreenPadding

@Composable
fun EntrySheet(
    draft: Draft,
    catalog: List<ExerciseDef>,
    saving: Boolean,
    saveFailed: Boolean,
    canSpeak: Boolean,
    onEdit: (Draft.() -> Draft) -> Unit,
    onPick: (PickerTarget) -> Unit,
    onDelete: () -> Unit,
    onTryAgain: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    val title = when {
        draft.isSetEdit -> "Edit set"
        draft.isEmpty && draft.nothingToCorrect -> "No set to change yet"
        draft.isEmpty && draft.transcript != null -> "No exercise found"
        else -> "Check and save"
    }
    Sheet(title, onClose) {
        Column(
            Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState())
                .padding(horizontal = ScreenPadding).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (draft.transcript != null) Muted("You said: \"${draft.transcript}\"")
            if (draft.nothingToCorrect && !draft.isEmpty) Muted("There is no earlier set to change, so that part was left out")
            draft.correction?.let { CorrectionEditor(it, onEdit) }
            draft.exercises.forEachIndexed { i, ex ->
                key(ex.key) {
                    if (i > 0 || draft.correction != null) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    ExerciseEditor(ex, catalog.find { it.id == ex.exerciseId }, onEdit, onPick)
                }
            }
            if (!draft.isEmpty && !draft.isSetEdit) TextButton({ onPick(PickerTarget.NewExercise) }, Modifier.heightIn(min = 48.dp)) {
                Text("Add another exercise")
            }
        }
        Column(
            Modifier.fillMaxWidth().padding(horizontal = ScreenPadding, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (draft.isEmpty) {
                if (canSpeak && draft.transcript != null) {
                    PrimaryButton("Try again", onTryAgain)
                    TextButton({ onPick(PickerTarget.NewExercise) }, Modifier.heightIn(min = 48.dp)) { Text("Enter manually") }
                } else {
                    PrimaryButton("Enter manually", { onPick(PickerTarget.NewExercise) })
                }
                return@Column
            }
            val missing = draft.missing(catalog)
            val line = when {
                missing.isNotEmpty() -> missing[0] + if (missing.size > 1) ", and ${missing.size - 1} more to fix" else ""
                saveFailed -> "Couldn't save. Try again"
                else -> null
            }
            if (line != null) Text(
                line, Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            PrimaryButton("Save", onSave, enabled = missing.isEmpty() && !saving)
            if (draft.isSetEdit) TextButton(onDelete, Modifier.heightIn(min = 48.dp), enabled = !saving) {
                Text("Delete set", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CorrectionEditor(correction: DraftCorrection, onEdit: (Draft.() -> Draft) -> Unit) {
    Text(correction.exerciseName, style = MaterialTheme.typography.titleMedium)
    val old = formatSet(correction.target.values)
    val new = formatSet(correction.row.toParsed(correction.kind))
    if (old == new) Muted(old) else Text(
        "$old → $new",
        Modifier.semantics { contentDescription = "Was $old, now $new" },
        style = MaterialTheme.typography.bodyMedium,
    )
    SetFields(correction.row, correction.kind, fromVoice = false, onEdit)
}

@Composable
private fun ExerciseEditor(
    ex: DraftExercise,
    def: ExerciseDef?,
    onEdit: (Draft.() -> Draft) -> Unit,
    onPick: (PickerTarget) -> Unit,
) {
    val kind = ex.kind(def)
    Row(verticalAlignment = Alignment.CenterVertically) {
        Row(
            Modifier.weight(1f).clip(MaterialTheme.shapes.small)
                .clickable(onClickLabel = "Change exercise") { onPick(PickerTarget.Change(ex.key)) }
                .heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                def?.name ?: "Choose exercise",
                Modifier.weight(1f, fill = false),
                style = MaterialTheme.typography.titleMedium,
                color = if (def == null) MaterialTheme.colorScheme.error else Color.Unspecified,
            )
            Icon(Icons.Outlined.ExpandMore, contentDescription = null, Modifier.padding(horizontal = 4.dp))
        }
        IconButton({ onEdit { removeExercise(ex.key) } }) {
            Icon(Icons.Outlined.DeleteOutline, contentDescription = "Remove ${def?.name ?: "exercise"}")
        }
    }
    ex.notes().forEach { Flag(it) }
    if (ex.prefilled) Muted("Filled in from last time")
    ex.sets.forEachIndexed { i, set ->
        key(set.key) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Muted("Set ${i + 1}", Modifier.weight(1f))
                IconButton({ onEdit { removeSet(ex.key, set.key) } }) {
                    Icon(Icons.Outlined.Remove, contentDescription = "Remove set ${i + 1}")
                }
            }
            SetFields(set, kind, ex.fromVoice, onEdit)
        }
    }
    TextButton({ onEdit { addSet(ex.key) } }, Modifier.heightIn(min = 48.dp)) {
        Icon(Icons.Outlined.Add, contentDescription = null, Modifier.padding(end = 8.dp))
        Text("Add set")
    }
}

@Composable
private fun SetFields(set: DraftSet, kind: ExerciseKind, fromVoice: Boolean, onEdit: (Draft.() -> Draft) -> Unit) {
    val amount = if (kind == ExerciseKind.DURATION) SetField.Seconds else SetField.Reps
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        NumberField(set, SetField.Weight, if (kind == ExerciseKind.WEIGHT_REPS) "kg" else "Extra kg", onEdit, Modifier.weight(1f))
        NumberField(set, amount, if (amount == SetField.Seconds) "Seconds" else "Reps", onEdit, Modifier.weight(1f))
    }
    set.problem(kind, fromVoice)?.let { Flag(it) }
    set.hint(kind, fromVoice)?.let { Muted(it) }
}

/** Two of these fit side by side on a 360dp screen: 48dp per stepper leaves about 64dp for the number. */
@Composable
private fun NumberField(set: DraftSet, field: SetField, label: String, onEdit: (Draft.() -> Draft) -> Unit, modifier: Modifier) {
    Column(modifier) {
        Muted(label, Modifier.fillMaxWidth(), TextAlign.Center)
        Row(
            Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).background(MaterialTheme.colorScheme.surfaceContainerHighest),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton({ onEdit { editSet(set.key) { it.step(field, up = false) } } }) {
                Icon(Icons.Outlined.Remove, contentDescription = "Less, $label")
            }
            BasicTextField(
                set.get(field),
                { text -> onEdit { editSet(set.key) { it.with(field, text) } } },
                Modifier.weight(1f).semantics { contentDescription = label },
                textStyle = MaterialTheme.typography.titleMedium.copy(color = LocalContentColor.current, textAlign = TextAlign.Center),
                keyboardOptions = KeyboardOptions(
                    keyboardType = if (field == SetField.Weight) KeyboardType.Decimal else KeyboardType.Number,
                    imeAction = ImeAction.Next,
                ),
                singleLine = true,
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                decorationBox = { inner ->
                    Box(Modifier.heightIn(min = 48.dp), contentAlignment = Alignment.Center) {
                        if (set.get(field).isEmpty()) Muted("–")
                        inner()
                    }
                },
            )
            IconButton({ onEdit { editSet(set.key) { it.step(field, up = true) } } }) {
                Icon(Icons.Outlined.Add, contentDescription = "More, $label")
            }
        }
    }
}

@Composable
private fun Flag(text: String) =
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier, textAlign: TextAlign? = null) = Text(
    text, modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = textAlign,
)
