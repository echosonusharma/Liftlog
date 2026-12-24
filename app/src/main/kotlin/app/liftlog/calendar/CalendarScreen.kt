package app.liftlog.calendar

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.ExpandLess
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flag
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.container
import app.liftlog.core.schedule.DayState
import app.liftlog.day.DaySummary
import app.liftlog.day.OnToday
import app.liftlog.day.OpenDayIcon
import app.liftlog.day.PlanCard
import app.liftlog.day.PlanNotices
import app.liftlog.day.SummaryStats
import app.liftlog.day.longDate
import app.liftlog.day.plural
import app.liftlog.day.rememberIs24Hour
import app.liftlog.day.shortDate
import app.liftlog.day.showsOn
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.LiftCard
import app.liftlog.ui.Motion
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.SecondaryButton
import app.liftlog.ui.StatValue
import app.liftlog.ui.theme.Hue
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.coroutines.flow.drop

private val monthTitle = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH)

@Composable
fun CalendarScreen(onOpenDay: (LocalDate) -> Unit, onOpenWorkout: () -> Unit, onEditSchedule: () -> Unit) {
    val container = LocalContext.current.container
    val vm = viewModel<CalendarViewModel>(factory = CalendarViewModel.factory(container))
    val state by vm.state.collectAsStateWithLifecycle()
    val snackbar = remember { SnackbarHostState() }
    OnToday(vm::onToday)
    PlanNotices(vm.editor, snackbar)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            CalendarHeader(state.position, onToday = { vm.select(state.position.today) }, onToggle = vm::toggleMonthView)
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                CalendarPager(state, vm)
                Column(
                    Modifier.padding(start = ScreenPadding, end = ScreenPadding, top = CardGap, bottom = ScreenPadding),
                    verticalArrangement = Arrangement.spacedBy(CardGap),
                ) { Cards(state, vm, onOpenDay, onOpenWorkout, onEditSchedule) }
            }
        }
        SnackbarHost(snackbar, Modifier.align(Alignment.BottomCenter))
    }
}

@Composable
private fun CalendarHeader(position: CalendarPosition, onToday: () -> Unit, onToggle: () -> Unit) =
    ScreenHeader(monthTitle.format(position.selected)) {
        if (position.selected != position.today) TextButton(onToday) { Text("Today") }
        IconButton(onToggle) {
            if (position.monthView) Icon(Icons.Outlined.ExpandLess, contentDescription = "Show week")
            else Icon(Icons.Outlined.ExpandMore, contentDescription = "Show month")
        }
    }

@Composable
private fun CalendarPager(state: CalendarUiState, vm: CalendarViewModel) {
    val (today, selected, monthView) = state.position
    val is24Hour = rememberIs24Hour()
    val marks = state.data?.marks.orEmpty()
    // With the 4dp around each chip this lines up with the cards, and leaves 48dp per day at 360dp.
    Column(Modifier.fillMaxWidth().padding(horizontal = 12.dp).animateContentSize(Motion.arrive())) {
        if (monthView) {
            val pager = rememberPagerState(MonthPages.of(selected)) { MonthPages.COUNT }
            SyncPager(pager, MonthPages.of(selected)) { vm.showMonth(MonthPages.month(it)) }
            WeekdayRow(Modifier.padding(bottom = 4.dp))
            HorizontalPager(pager, verticalAlignment = Alignment.Top) { page ->
                val month = MonthPages.month(page)
                val weeks = remember(month) { monthGrid(month) }
                Column {
                    weeks.forEach { week ->
                        Row {
                            week.forEach { date ->
                                if (date == null) Spacer(Modifier.weight(1f))
                                else DayCell(date, marks[date], today, date == selected, is24Hour, showWeekday = false, vm::select)
                            }
                        }
                    }
                }
            }
        } else {
            val pager = rememberPagerState(WeekPages.of(selected)) { WeekPages.COUNT }
            SyncPager(pager, WeekPages.of(selected)) { vm.showWeek(WeekPages.start(it)) }
            HorizontalPager(pager) { page ->
                val start = WeekPages.start(page)
                Row {
                    (0L..6L).forEach {
                        val date = start.plusDays(it)
                        DayCell(date, marks[date], today, date == selected, is24Hour, showWeekday = true, vm::select)
                    }
                }
            }
        }
    }
}

/** Two-way link between the pager and the selected date's page. */
@Composable
private fun SyncPager(pager: PagerState, target: Int, onSettled: (Int) -> Unit) {
    val settled by rememberUpdatedState(onSettled)
    LaunchedEffect(pager) {
        // The first value is where the pager started, not a swipe.
        snapshotFlow { pager.settledPage }.drop(1).collect { settled(it) }
    }
    LaunchedEffect(pager, target) {
        // After a swipe the pager is already there; scrolling again would fight the finger.
        if (pager.settledPage != target) pager.animateScrollToPage(target, animationSpec = Motion.arrive())
    }
}

@Composable
private fun Cards(
    state: CalendarUiState,
    vm: CalendarViewModel,
    onOpenDay: (LocalDate) -> Unit,
    onOpenWorkout: () -> Unit,
    onEditSchedule: () -> Unit,
) {
    val data = state.data ?: return
    val (today, selected) = state.position
    val mark = data.marks[selected] ?: return
    val hasSchedule = data.book.hasSchedule
    val running = data.active?.showsOn(selected, today) == true
    val hasContent = running || mark.state != DayState.REST

    if (hasSchedule || hasContent) {
        Text(
            if (selected == today) "Today, ${longDate(selected, today)}" else longDate(selected, today),
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (running || mark.state != DayState.DONE) {
            PlanCard(selected, data.book, mark.state, data.active, vm.editor, onOpenWorkout, onClick = { onOpenDay(selected) })
        }
        if (mark.state == DayState.DONE) {
            DoneCard(state.summary?.takeIf { it.first == selected }?.second) { onOpenDay(selected) }
        }
    }
    if (!hasSchedule) NoScheduleCard(onEditSchedule, onStart = onOpenWorkout.takeIf { !hasContent && selected == today })

    val progress = weekProgress(selected.weekStart(), data.marks)
    if (progress != null && (hasSchedule || progress.days.isNotEmpty())) WeekCard(selected.weekStart(), today, progress)
}

@Composable
private fun NoScheduleCard(onEditSchedule: () -> Unit, onStart: (() -> Unit)?) = LiftCard {
    CardHeader(Icons.Outlined.CalendarMonth, Hue.Sky, "Set your workout days", "Pick the days and times you want to train. They repeat every week.")
    PrimaryButton("Set workout days", onEditSchedule, Modifier.padding(top = 16.dp))
    if (onStart != null) {
        SecondaryButton("Start a workout now", onStart, Modifier.padding(top = 8.dp))
    }
}

/** [summary] arrives just after the selection; the card is laid out without it so nothing jumps. */
@Composable
private fun DoneCard(summary: DaySummary?, onClick: () -> Unit) = LiftCard(onClick = onClick) {
    CardHeader(Icons.Outlined.Check, MaterialTheme.colorScheme.primary, "Workout done", summary?.let { plural(it.exercises.size, "exercise") } ?: "") {
        OpenDayIcon()
    }
    Text(
        summary?.exercises?.joinToString(", ")?.ifEmpty { "No sets logged" }.orEmpty(),
        Modifier.padding(top = 12.dp), maxLines = 3, overflow = TextOverflow.Ellipsis,
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    if (summary != null) SummaryStats(summary.sets, summary.volumeKg, summary.duration, Modifier.padding(top = 12.dp))
}

@Composable
private fun WeekCard(weekStart: LocalDate, today: LocalDate, progress: WeekProgress) = LiftCard {
    CardHeader(
        Icons.Outlined.Flag, Hue.Rose,
        if (weekStart == today.weekStart()) "This week" else "Week of ${shortDate(weekStart)}",
        describeProgress(progress),
    )
    if (progress.planned > 0) {
        StatValue("${progress.plannedDone} of ${progress.planned}", "planned workouts done", Modifier.padding(top = 16.dp))
    } else if (progress.extra > 0) {
        StatValue("${progress.extra}", if (progress.extra == 1) "workout done" else "workouts done", Modifier.padding(top = 16.dp))
    }
    if (progress.days.isNotEmpty()) Row(
        // The figures above say the same in words.
        Modifier.fillMaxWidth().padding(top = 16.dp).clearAndSetSemantics {},
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) { progress.days.forEach { (date, state) -> Segment(date, state, Modifier.weight(1f)) } }
}

@Composable
private fun Segment(date: LocalDate, state: DayState, modifier: Modifier) = Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.extraSmall
    Box(
        Modifier.fillMaxWidth().height(28.dp).clip(shape)
            .background(if (state == DayState.DONE) colors.primary else if (state == DayState.MISSED) colors.surfaceContainerHighest else Color.Transparent)
            .then(if (state == DayState.PLANNED) Modifier.border(1.5.dp, colors.primary, shape) else Modifier),
        contentAlignment = Alignment.Center,
    ) { StateMark(state, if (state == DayState.DONE) colors.onPrimary else colors.onSurfaceVariant) }
    Text(
        date.dayOfWeek.shortName(), Modifier.padding(top = 4.dp), maxLines = 1, softWrap = false,
        style = MaterialTheme.typography.labelSmall, color = colors.onSurfaceVariant,
    )
}
