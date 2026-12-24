package app.liftlog.workout

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.ScreenPadding

private const val OTHER_GROUP = "Other"

/** [heardName] is offered as the name of a new exercise when the search box is empty. */
@Composable
fun AnimatedVisibilityScope.ExercisePicker(
    catalog: List<ExerciseDef>,
    heardName: String,
    onChoose: (Long) -> Unit,
    onCreate: (name: String, muscleGroup: String, kind: ExerciseKind) -> Unit,
    onClose: () -> Unit,
) {
    var creating by rememberSaveable { mutableStateOf(false) }
    var query by rememberSaveable { mutableStateOf("") }
    val suggested = query.ifBlank { heardName }.trim()

    BackHandler(transition.targetState == EnterExitState.Visible) { if (creating) creating = false else onClose() }
    Sheet(if (creating) "Create exercise" else "Choose exercise", onClose = { if (creating) creating = false else onClose() }) {
        if (creating) CreateExercise(suggested, catalog, onCreate)
        else {
            OutlinedTextField(
                query, { query = it },
                Modifier.fillMaxWidth().padding(horizontal = ScreenPadding),
                label = { Text("Search") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
            )
            val groups = remember(catalog, query) { searchExercises(catalog, query) }
            LazyColumn(Modifier.weight(1f).padding(top = 8.dp)) {
                if (findByName(catalog, suggested) == null) item(key = "create") {
                    PickerRow(onClick = { creating = true }) {
                        Icon(Icons.Outlined.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Text(if (suggested.isEmpty()) "Create exercise" else "Create \"$suggested\"", color = MaterialTheme.colorScheme.primary)
                    }
                }
                groups.forEach { (group, exercises) ->
                    item(key = "group $group") {
                        Muted(group, Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 12.dp).semantics { heading() })
                    }
                    items(exercises, key = { it.id }) { ex ->
                        PickerRow(onClick = { onChoose(ex.id) }) { Text(ex.name) }
                    }
                }
            }
        }
    }
}

@Composable
private fun PickerRow(onClick: () -> Unit, content: @Composable () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 48.dp).padding(horizontal = ScreenPadding, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
    horizontalArrangement = Arrangement.spacedBy(12.dp),
) { content() }

@Composable
private fun ColumnScope.CreateExercise(
    suggested: String,
    catalog: List<ExerciseDef>,
    onCreate: (String, String, ExerciseKind) -> Unit,
) {
    val groups = remember(catalog) { (catalog.map { it.muscleGroup } + OTHER_GROUP).distinct().sorted() }
    var name by rememberSaveable { mutableStateOf(suggested.replaceFirstChar { it.uppercase() }) }
    var kind by rememberSaveable { mutableStateOf(ExerciseKind.WEIGHT_REPS) }
    var group by rememberSaveable { mutableStateOf<String?>(null) }
    val exists = findByName(catalog, name) != null

    Column(
        Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()).padding(horizontal = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        OutlinedTextField(
            name, { name = it }, Modifier.fillMaxWidth(),
            label = { Text("Name") },
            singleLine = true,
            isError = exists,
            supportingText = if (exists) ({ Text("You already have this exercise") }) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
        )
        Text("Logged as", style = MaterialTheme.typography.titleSmall)
        Chips(ExerciseKind.entries, kind, ::kindLabel) { kind = it }
        Text("Muscle group", style = MaterialTheme.typography.titleSmall)
        Chips(groups, group, { it }) { group = it }
    }
    PrimaryButton(
        "Create exercise",
        { group?.let { onCreate(name.trim(), it, kind) } },
        Modifier.padding(horizontal = ScreenPadding, vertical = 8.dp),
        enabled = name.isNotBlank() && !exists && group != null,
    )
}

@Composable
private fun <T> Chips(options: List<T>, selected: T?, label: (T) -> String, onSelect: (T) -> Unit) {
    // Chips reserve a 48dp touch area themselves, so rows need no extra spacing.
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { FilterChip(it == selected, { onSelect(it) }, { Text(label(it)) }) }
    }
}

private fun kindLabel(kind: ExerciseKind) = when (kind) {
    ExerciseKind.WEIGHT_REPS -> "Weight and reps"
    ExerciseKind.BODYWEIGHT -> "Bodyweight"
    ExerciseKind.DURATION -> "Time"
}
