package app.liftlog.workout

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.ui.Motion
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.SecondaryButton

@Composable
fun AnimatedVisibilityScope.EntrySheet(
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
        draft.transcript == null -> "Log sets"
        else -> "Check and save"
    }
    val missing = draft.missing(catalog)
    // Complaints wait for the first try at saving; keyed so the next voice note starts clean.
    var tried by rememberSaveable(draft.noteId) { mutableStateOf(false) }
    val scroll = rememberScrollState()
    Sheet(title, onClose) {
        Column(
            Modifier.weight(1f, fill = false).animateContentSize(Motion.arrive()).verticalScroll(scroll)
                .padding(horizontal = ScreenPadding).padding(bottom = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (draft.transcript != null) Muted("You said: \"${draft.transcript}\"")
            if (draft.nothingToCorrect && !draft.isEmpty) Muted("There is no earlier set to change, so that part was left out")
            draft.correction?.let { CorrectionEditor(it, tried, onEdit) }
            draft.exercises.forEachIndexed { i, ex ->
                key(ex.key) {
                    if (i > 0 || draft.correction != null) HorizontalDivider(Modifier.padding(vertical = 8.dp))
                    ExerciseEditor(
                        ex, catalog.find { it.id == ex.exerciseId }, tried,
                        // Removing the only one would leave an empty sheet; closing does that better.
                        removable = draft.exercises.size > 1 || draft.correction != null,
                        onEdit, onPick,
                    )
                }
            }
            if (!draft.isEmpty && !draft.isSetEdit) TextButton(
                { onPick(PickerTarget.NewExercise) }, Modifier.fillMaxWidth().heightIn(min = 48.dp),
            ) { Text("Add another exercise") }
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
            val line = when {
                // Only needed when the marked field may be scrolled out of sight.
                tried && missing.isNotEmpty() && scroll.maxValue > 0 -> missing[0] + if (missing.size > 1) ", and ${missing.size - 1} more to fix" else ""
                saveFailed -> "Couldn't save. Try again"
                else -> null
            }
            if (line != null) Text(
                line, Modifier.padding(bottom = 8.dp),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                textAlign = TextAlign.Center,
            )
            PrimaryButton("Save", { if (missing.isEmpty()) onSave() else tried = true }, enabled = !saving)
            if (draft.isSetEdit) TextButton(onDelete, Modifier.heightIn(min = 48.dp), enabled = !saving) {
                Text("Delete set", color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun CorrectionEditor(correction: DraftCorrection, tried: Boolean, onEdit: (Draft.() -> Draft) -> Unit) {
    Text(correction.exerciseName, style = MaterialTheme.typography.titleMedium)
    val old = formatSet(correction.target.values)
    val new = formatSet(correction.row.toParsed(correction.kind))
    if (old == new) Muted(old) else Text(
        "$old → $new",
        Modifier.semantics { contentDescription = "Was $old, now $new" },
        style = MaterialTheme.typography.bodyMedium,
    )
    FieldLabels(correction.kind, numbered = false, removable = false)
    SetFields(correction.row, correction.kind, flagged = tried, onEdit)
    if (tried) correction.row.problem(correction.kind, fromVoice = false)?.let { Flag(it) }
}

@Composable
private fun ExerciseEditor(
    ex: DraftExercise,
    def: ExerciseDef?,
    tried: Boolean,
    removable: Boolean,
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
        if (removable) IconButton({ onEdit { removeExercise(ex.key) } }) {
            Icon(
                Icons.Outlined.DeleteOutline, contentDescription = "Remove ${def?.name ?: "exercise"}",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    ex.notes().forEach { Flag(it) }
    if (ex.prefilled) Muted("Filled in from last time")

    val manySets = ex.sets.size > 1
    if (ex.sets.isNotEmpty()) FieldLabels(kind, numbered = true, removable = manySets)
    ex.sets.forEachIndexed { i, set ->
        key(set.key) {
            // Anything not heard is marked at once; blanks the user has yet to fill are not mistakes.
            SetFields(
                set, kind, flagged = tried || ex.fromVoice, onEdit, number = i + 1,
                onRemove = if (manySets) ({ onEdit { removeSet(ex.key, set.key) } }) else null,
            )
        }
    }
    // Said once per exercise: the fields themselves show which sets are meant.
    if (tried || ex.fromVoice) ex.sets.mapNotNull { it.problem(kind, ex.fromVoice) }.distinct().forEach { Flag(it) }
    ex.sets.mapNotNull { it.hint(kind, ex.fromVoice) }.distinct().forEach { Muted(it) }
    SecondaryButton("Add set", { onEdit { addSet(ex.key) } }, Modifier.padding(top = 4.dp), icon = Icons.Outlined.Add)
}

private val NumberColumn = 20.dp
private val RemoveColumn = 40.dp
private val ColumnGap = 8.dp

private fun weightLabel(kind: ExerciseKind) = if (kind == ExerciseKind.WEIGHT_REPS) "kg" else "Extra kg"
private fun amountLabel(kind: ExerciseKind) = if (kind == ExerciseKind.DURATION) "Seconds" else "Reps"

/** Column headings, laid out like [SetFields] below them. */
@Composable
private fun FieldLabels(kind: ExerciseKind, numbered: Boolean, removable: Boolean) =
    Row(Modifier.clearAndSetSemantics { }, horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
        if (numbered) Spacer(Modifier.width(NumberColumn))
        Muted(weightLabel(kind), Modifier.weight(1f), TextAlign.Center)
        Muted(amountLabel(kind), Modifier.weight(1f), TextAlign.Center)
        if (removable) Spacer(Modifier.width(RemoveColumn))
    }

@Composable
private fun SetFields(
    set: DraftSet,
    kind: ExerciseKind,
    flagged: Boolean,
    onEdit: (Draft.() -> Draft) -> Unit,
    number: Int? = null,
    onRemove: (() -> Unit)? = null,
) = Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(ColumnGap)) {
    val amount = if (kind == ExerciseKind.DURATION) SetField.Seconds else SetField.Reps
    val suffix = number?.let { ", set $it" }.orEmpty()
    if (number != null) Muted("$number", Modifier.width(NumberColumn), TextAlign.Center)
    NumberField(set, SetField.Weight, weightLabel(kind) + suffix, flagged && set.badWeight, onEdit, Modifier.weight(1f))
    NumberField(set, amount, amountLabel(kind) + suffix, flagged && set.lacksAmount(kind), onEdit, Modifier.weight(1f))
    if (onRemove != null) Box(
        Modifier.size(RemoveColumn, 48.dp).clip(CircleShape).clickable(role = Role.Button, onClick = onRemove),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            Icons.Outlined.Close, contentDescription = "Remove set $number", Modifier.size(20.dp),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun NumberField(
    set: DraftSet,
    field: SetField,
    label: String,
    invalid: Boolean,
    onEdit: (Draft.() -> Draft) -> Unit,
    modifier: Modifier,
) {
    val text = set.get(field)
    var typed by remember { mutableStateOf(TextFieldValue(text)) }
    // Steppers change the number too; the field then follows.
    val value = if (typed.text == text) typed else TextFieldValue(text, TextRange(text.length))
    val interactions = remember { MutableInteractionSource() }
    val focused by interactions.collectIsFocusedAsState()
    // Typing replaces the old number instead of adding digits to it.
    LaunchedEffect(focused) { if (focused) typed = TextFieldValue(text, TextRange(0, text.length)) }

    val colors = MaterialTheme.colorScheme
    val border = if (invalid) colors.error else if (focused) colors.primary else Color.Transparent
    // Past this the digits outgrow the field on small screens and vanish; the rest of the app scales on.
    val digits = MaterialTheme.typography.titleMedium.let {
        it.copy(fontSize = it.fontSize * minOf(1f, MAX_DIGIT_SCALE / LocalDensity.current.fontScale))
    }
    BoxWithConstraints(modifier) { Row(
        Modifier.clip(MaterialTheme.shapes.medium).background(colors.surfaceContainerHighest)
            .border(1.5.dp, border, MaterialTheme.shapes.medium),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Gives up button width before number width.
        val stepper = if (this@BoxWithConstraints.maxWidth < 130.dp) 32.dp else 40.dp
        Stepper(Icons.Outlined.Remove, "Less, $label", stepper) { onEdit { editSet(set.key) { it.step(field, up = false) } } }
        BasicTextField(
            value,
            { new ->
                typed = new
                if (new.text != text) onEdit { editSet(set.key) { it.with(field, new.text) } }
            },
            Modifier.weight(1f).semantics { contentDescription = label },
            textStyle = digits.copy(color = LocalContentColor.current, textAlign = TextAlign.Center),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (field == SetField.Weight) KeyboardType.Decimal else KeyboardType.Number,
                imeAction = ImeAction.Next,
            ),
            singleLine = true,
            interactionSource = interactions,
            cursorBrush = SolidColor(colors.primary),
            decorationBox = { inner ->
                Box(Modifier.heightIn(min = 52.dp), contentAlignment = Alignment.Center) {
                    // Not a dash: between two steppers that looks like another minus button.
                    if (text.isEmpty()) Text("0", style = digits, color = colors.outline)
                    inner()
                }
            },
        )
        Stepper(Icons.Outlined.Add, "More, $label", stepper) { onEdit { editSet(set.key) { it.step(field, up = true) } } }
    } }
}

private const val MAX_DIGIT_SCALE = 1.1f

/** Narrower than an icon button so that "102.5" still fits between two of them on a 360dp screen. */
@Composable
private fun Stepper(icon: ImageVector, label: String, width: Dp, onClick: () -> Unit) = Box(
    Modifier.size(width, 52.dp).clickable(role = Role.Button, onClick = onClick),
    contentAlignment = Alignment.Center,
) { Icon(icon, contentDescription = label, Modifier.size(18.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant) }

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
