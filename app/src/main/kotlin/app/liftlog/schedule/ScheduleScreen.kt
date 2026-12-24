package app.liftlog.schedule

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.calendar.shortName
import app.liftlog.container
import app.liftlog.day.ConfirmDialog
import app.liftlog.day.LiftTimePicker
import app.liftlog.day.formatTime
import app.liftlog.day.plural
import app.liftlog.day.rememberIs24Hour
import app.liftlog.ui.CardGap
import app.liftlog.ui.LiftCard
import app.liftlog.ui.Motion
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.RowCardBottom
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.TextStyle
import java.util.Locale

private fun DayOfWeek.fullName(): String = getDisplayName(TextStyle.FULL, Locale.ENGLISH)

@Composable
fun ScheduleScreen(onClose: () -> Unit) {
    val container = LocalContext.current.container
    val vm = viewModel<ScheduleViewModel>(factory = ScheduleViewModel.factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    var confirmDiscard by rememberSaveable { mutableStateOf(false) }
    val closing = state?.closing == true
    val unsaved = state?.changed == true && !closing

    LaunchedEffect(closing) { if (closing) onClose() }
    BackHandler(enabled = unsaved) { confirmDiscard = true }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Workout days", onBack = { if (unsaved) confirmDiscard = true else onClose() })
        state?.let { ScheduleForm(it, vm) }
    }
    if (confirmDiscard) ConfirmDialog(
        "Discard changes?", "Your new workout days haven't been saved.", "Discard", dismiss = "Keep editing",
        onConfirm = { confirmDiscard = false; onClose() }, onDismiss = { confirmDiscard = false },
    )
}

@Composable
private fun ScheduleForm(state: ScheduleUiState, vm: ScheduleViewModel) {
    val draft = state.draft
    var confirmClear by rememberSaveable { mutableStateOf(false) }

    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = ScreenPadding),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        SectionTitle("Days per week")
        ChoiceRow(Modifier.selectableGroup()) {
            (1..7).forEach { count ->
                val selected = draft.days.size == count
                Choice(
                    count.toString(), selected, plural(count, "day") + " per week",
                    Modifier.selectable(selected, role = Role.RadioButton) { vm.edit { it.withCount(count) } },
                )
            }
        }
        SectionTitle("On these days")
        ChoiceRow {
            DayOfWeek.entries.forEach { day ->
                val selected = day in draft.days
                Choice(
                    day.shortName(), selected, day.fullName(),
                    Modifier.toggleable(selected, role = Role.Checkbox) { vm.edit { it.toggle(day) } },
                )
            }
        }
        Column(Modifier.padding(horizontal = ScreenPadding), verticalArrangement = Arrangement.spacedBy(CardGap)) {
            if (draft.days.isEmpty()) Muted("Pick how many days you want to train, or choose the weekdays yourself.")
            else TimesCard(draft, vm)

            PrimaryButton("Save", vm::save, Modifier.padding(top = 4.dp), enabled = state.canSave)
            Muted("Applies from today. Past days stay as they are.")
            if (state.hasUpcomingChanges) Muted("Workouts you moved or skipped from today on go back to the weekly schedule.")
            if (state.saved.isNotEmpty()) TextButton({ confirmClear = true }, Modifier.align(Alignment.CenterHorizontally)) {
                Text("Clear schedule", color = MaterialTheme.colorScheme.error)
            }
        }
    }
    if (confirmClear) ConfirmDialog(
        "Clear schedule?", "No workouts will be planned from today on. Finished workouts are kept.", "Clear schedule",
        onConfirm = { confirmClear = false; vm.clear() }, onDismiss = { confirmClear = false },
    )
}

@Composable
private fun TimesCard(draft: ScheduleDraft, vm: ScheduleViewModel) = LiftCard(bottomPadding = RowCardBottom) {
    val is24Hour = rememberIs24Hour()
    var pickCommon by rememberSaveable { mutableStateOf(false) }
    var pickDay by rememberSaveable { mutableStateOf<DayOfWeek?>(null) }

    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp)
            .toggleable(draft.sameTime, role = Role.Switch) { on -> vm.edit { it.withSameTime(on) } },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text("Same time for all", Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
        Switch(draft.sameTime, onCheckedChange = null)
    }
    if (draft.sameTime) TimeRow("Time", draft.commonTime, is24Hour) { pickCommon = true }
    else draft.sortedDays.forEach { day -> TimeRow(day.fullName(), draft.timeOf(day), is24Hour) { pickDay = day } }

    if (pickCommon) LiftTimePicker(
        "Workout time", draft.commonTime, is24Hour,
        onPick = { time -> vm.edit { it.withCommonTime(time) }; pickCommon = false }, onDismiss = { pickCommon = false },
    )
    pickDay?.let { day ->
        LiftTimePicker(
            "${day.fullName()} time", draft.timeOf(day), is24Hour,
            onPick = { time -> vm.edit { it.withTime(day, time) }; pickDay = null }, onDismiss = { pickDay = null },
        )
    }
}

@Composable
private fun TimeRow(label: String, time: LocalTime, is24Hour: Boolean, onClick: () -> Unit) {
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    Row(
        Modifier.fillMaxWidth().clickable(onClickLabel = "Change time", onClick = onClick).heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        Text(formatTime(time, is24Hour), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
    }
}

@Composable
private fun SectionTitle(text: String) =
    Text(text, Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = 8.dp), style = MaterialTheme.typography.titleMedium)

@Composable
private fun Muted(text: String) =
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)

// Same margins as the calendar strip: seven 48dp targets need nearly the full width.
@Composable
private fun ChoiceRow(modifier: Modifier = Modifier, content: @Composable RowScope.() -> Unit) =
    Row(modifier.fillMaxWidth().padding(horizontal = 12.dp), content = content)

@Composable
private fun RowScope.Choice(label: String, selected: Boolean, description: String, interaction: Modifier) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimary else colors.onSurface
    val fill by animateColorAsState(if (selected) colors.primary else colors.surfaceContainer, Motion.leave(), label = "choice")
    Box(
        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).then(interaction)
            .semantics { contentDescription = description }.padding(4.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(min = 60.dp).clip(MaterialTheme.shapes.small)
                .background(fill)
                .padding(vertical = 8.dp).clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        ) {
            Text(label, maxLines = 1, softWrap = false, style = MaterialTheme.typography.labelMedium, color = content)
            Box(Modifier.size(14.dp)) { if (selected) Icon(Icons.Outlined.Check, contentDescription = null, tint = content) }
        }
    }
}
