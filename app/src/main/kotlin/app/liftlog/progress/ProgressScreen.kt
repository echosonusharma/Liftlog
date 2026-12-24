package app.liftlog.progress

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BarChart
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material.icons.outlined.EventAvailable
import androidx.compose.material.icons.outlined.FitnessCenter
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.container
import app.liftlog.core.stats.AxisTicks
import app.liftlog.core.stats.DurationStats
import app.liftlog.core.stats.ExerciseTrend
import app.liftlog.core.stats.ProgressStats
import app.liftlog.core.stats.ProgressSummary
import app.liftlog.core.stats.RecentRecord
import app.liftlog.core.stats.WeekStats
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.Choice
import app.liftlog.ui.LiftCard
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.StatValue
import app.liftlog.ui.theme.Hue

private const val MAX_RECORDS = 5

@Composable
fun ProgressScreen(onOpenExercise: (Long) -> Unit) {
    val container = LocalContext.current.container
    val model = viewModel { ProgressViewModel(container) }
    val state by model.state.collectAsStateWithLifecycle()
    val range by model.range.collectAsStateWithLifecycle()
    LifecycleResumeEffect(model) {
        model.refreshToday()
        onPauseOrDispose {}
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Progress")
        val loaded = state ?: return@Column
        val summary = loaded.summary
        if (summary == null) {
            Muted("Finish a workout to see your progress here.", Modifier.padding(ScreenPadding))
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(start = ScreenPadding, end = ScreenPadding, bottom = ScreenPadding),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            item { Choice(Range.entries, range, { it.label }, { model.range.value = it }) }
            item { AdherenceCard(summary) }
            item { SessionsCard(summary) }
            item { VolumeCard(summary) }
            summary.duration?.let { item { DurationCard(it) } }
            if (summary.records.isNotEmpty()) item { RecordsCard(summary.records, onOpenExercise) }
            item {
                Column(Modifier.padding(top = 12.dp)) {
                    Text("Exercises", style = MaterialTheme.typography.titleLarge)
                    Muted(
                        if (summary.exercises.isEmpty()) "No exercises logged in this period."
                        else "Latest top set and change over ${loaded.range.label}",
                    )
                }
            }
            items(summary.exercises, key = { it.exercise.id }) { TrendCard(it) { onOpenExercise(it.exercise.id) } }
        }
    }
}

@Composable
internal fun Muted(text: String, modifier: Modifier = Modifier) =
    Text(text, modifier, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

@Composable
private fun AdherenceCard(summary: ProgressSummary) {
    val weeks = summary.weeks
    var selected by remember(weeks.map { it.start }) { mutableStateOf<Int?>(null) }
    val week = selected?.let(weeks::get)
    val planned = week?.planned ?: summary.planned
    val done = week?.done ?: summary.done
    val extra = week?.extra ?: summary.extra
    LiftCard {
        CardHeader(
            Icons.Outlined.EventAvailable, Hue.Mint, "Planned vs done",
            supporting = week?.label() ?: "Planned days up to today",
        ) {
            // Rounded down, so 100% always means nothing was missed.
            if (planned > 0) StatValue("${done * 100 / planned}", "%")
        }
        Spacer(Modifier.height(16.dp))
        if (summary.planned == 0) {
            Muted("No workouts were planned in this period.")
        } else {
            WeekBars(
                weeks = weeks.map { it.start },
                values = weeks.map { it.done.toDouble() },
                targets = weeks.map { it.planned.toDouble() },
                ticks = AxisTicks.fromZero(weeks.maxOf { it.planned }.toDouble()),
                tickLabel = { number(it) },
                selected = selected,
                onSelect = { selected = it },
                description = "Planned and done workouts per week. ${summary.done} of ${summary.planned} planned workouts done " +
                    "in ${plural(weeks.size, "week")}.",
            )
            Spacer(Modifier.height(16.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                LegendKey(MaterialTheme.colorScheme.primary, "Done $done")
                LegendKey(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f), "Planned $planned")
            }
        }
        if (extra > 0) Muted("${plural(extra, "extra workout")} on unplanned days, not counted", Modifier.padding(top = 8.dp))
        Row(Modifier.padding(top = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).padding(end = 12.dp)) {
                Text("Streak", style = MaterialTheme.typography.titleSmall)
                Muted("Weeks with every planned workout done")
            }
            StatValue("${summary.streakWeeks}", if (summary.streakWeeks == 1) "week" else "weeks")
        }
    }
}

@Composable
private fun LegendKey(color: Color, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(10.dp).clip(CircleShape).background(color))
        Muted(text)
    }
}

@Composable
private fun SessionsCard(summary: ProgressSummary) = WeeklyCard(
    icon = Icons.Outlined.BarChart,
    tint = Hue.Sky,
    title = "Sessions per week",
    weeks = summary.weeks,
    value = { it.sessions.toDouble() },
    average = summary.averageSessions,
    figure = { value, isAverage -> number(value, if (isAverage) 1 else 0) },
    unit = null,
    empty = "No workouts in this period.",
)

@Composable
private fun VolumeCard(summary: ProgressSummary) = WeeklyCard(
    icon = Icons.Outlined.FitnessCenter,
    tint = Hue.Violet,
    title = "Weekly volume",
    weeks = summary.weeks,
    value = { it.volume },
    average = summary.averageVolume,
    figure = { value, _ -> number(value) },
    unit = "kg",
    empty = "No sets with weight and reps in this period.",
)

/** Weekly bars whose header shows the average, or the tapped week. */
@Composable
private fun WeeklyCard(
    icon: ImageVector,
    tint: Color,
    title: String,
    weeks: List<WeekStats>,
    value: (WeekStats) -> Double,
    average: Double?,
    figure: (value: Double, isAverage: Boolean) -> String,
    unit: String?,
    empty: String,
) {
    var selected by remember(weeks.map { it.start }) { mutableStateOf<Int?>(null) }
    val values = weeks.map(value)
    val peak = values.max()
    val week = selected?.let(weeks::get)
    LiftCard {
        CardHeader(
            icon, tint, title,
            supporting = when {
                peak == 0.0 -> null
                week != null -> week.label()
                average != null -> "Average of full weeks"
                else -> "This week"
            },
        ) {
            if (peak > 0) {
                if (week == null && average != null) StatValue(figure(average, true), unit)
                else StatValue(figure(value(week ?: weeks.last()), false), unit)
            }
        }
        Spacer(Modifier.height(16.dp))
        if (peak == 0.0) {
            Muted(empty)
            return@LiftCard
        }
        val suffix = unit?.let { " $it" }.orEmpty()
        WeekBars(
            weeks = weeks.map { it.start },
            values = values,
            ticks = AxisTicks.fromZero(peak),
            tickLabel = { number(it) },
            selected = selected,
            onSelect = { selected = it },
            description = "$title over ${plural(weeks.size, "week")}. This week ${figure(values.last(), false)}$suffix. " +
                "Highest ${figure(peak, false)}$suffix in the week of ${weeks[values.indexOf(peak)].start.long()}.",
        )
    }
}

private fun WeekStats.label() = "Week of ${start.long()}"

@Composable
private fun DurationCard(duration: DurationStats) {
    val limit = ProgressStats.LONGEST_PLAUSIBLE_SESSION.toHours()
    LiftCard {
        CardHeader(
            Icons.Outlined.Timer, Hue.Rose, "Average duration",
            supporting = "Median session" +
                if (duration.ignored > 0) ", ${duration.ignored} left out (zero or over $limit h)" else "",
        ) { sessionLength(duration.typical).let { StatValue(it.value, it.unit) } }
    }
}

@Composable
private fun RecordsCard(records: List<RecentRecord>, onOpen: (Long) -> Unit) {
    LiftCard {
        CardHeader(Icons.Outlined.EmojiEvents, MaterialTheme.colorScheme.primary, "Recent records", "Beat an earlier best")
        Spacer(Modifier.height(8.dp))
        records.take(MAX_RECORDS).forEach { (exercise, record) ->
            Row(
                Modifier.fillMaxWidth().clip(MaterialTheme.shapes.small).clickable { onOpen(exercise.id) }
                    .heightIn(min = 48.dp).padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(exercise.name, style = MaterialTheme.typography.titleSmall)
                    Muted("${record.metric.recordLabel()}, ${record.date.short()}")
                }
                record.metric.figure(record.value).let { StatValue(it.value, it.unit, style = MaterialTheme.typography.titleMedium) }
            }
        }
    }
}

@Composable
private fun TrendCard(trend: ExerciseTrend, onClick: () -> Unit) {
    LiftCard(onClick = onClick) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Column(Modifier.weight(1f)) {
                Text(trend.exercise.name, style = MaterialTheme.typography.titleMedium)
                Muted("${trend.latestTopSet?.text().orEmpty()}, ${trend.lastDate.short()}")
            }
            Column(horizontalAlignment = Alignment.End, verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Sparkline(trend.points, Modifier.size(72.dp, 28.dp))
                trend.change?.let { Text(trend.metric.change(it), style = MaterialTheme.typography.labelMedium) }
            }
        }
    }
}
