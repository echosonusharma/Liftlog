package app.liftlog.progress

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.EmojiEvents
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.liftlog.container
import app.liftlog.core.stats.AxisTicks
import app.liftlog.core.stats.DayStats
import app.liftlog.core.stats.Metric
import app.liftlog.core.stats.MetricPoint
import app.liftlog.core.stats.Record
import app.liftlog.ui.CardGap
import app.liftlog.ui.CardHeader
import app.liftlog.ui.Choice
import app.liftlog.ui.LiftCard
import app.liftlog.ui.ScreenHeader
import app.liftlog.ui.ScreenPadding
import app.liftlog.ui.StatValue
import app.liftlog.ui.theme.Hue
import java.time.LocalDate

@Composable
fun ExerciseProgressScreen(exerciseId: Long, onBack: () -> Unit) {
    val container = LocalContext.current.container
    val model = viewModel(key = "exercise-$exerciseId") { ExerciseProgressViewModel(container, exerciseId) }
    val state by model.state.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(state?.name.orEmpty(), onBack)
        val loaded = state ?: return@Column
        if (loaded.days.isEmpty()) {
            Muted("No finished workouts with this exercise yet.", Modifier.padding(ScreenPadding))
            return@Column
        }
        LazyColumn(
            contentPadding = PaddingValues(
                start = ScreenPadding, end = ScreenPadding,
                bottom = ScreenPadding + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding(),
            ),
            verticalArrangement = Arrangement.spacedBy(CardGap),
        ) {
            if (loaded.series.isNotEmpty()) {
                item { RecordsCard(loaded.records) }
                item { TrendChartCard(loaded.series) }
            }
            item { Text("History", Modifier.padding(top = 12.dp), style = MaterialTheme.typography.titleLarge) }
            items(loaded.days, key = { it.date.toEpochDay() }) { HistoryCard(it) }
        }
    }
}

@Composable
private fun RecordsCard(records: List<Record>) {
    LiftCard {
        CardHeader(Icons.Outlined.EmojiEvents, MaterialTheme.colorScheme.primary, "Records")
        Spacer(Modifier.height(8.dp))
        records.forEach { record ->
            Row(Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                    Text(record.metric.recordLabel(), style = MaterialTheme.typography.titleSmall)
                    Muted(record.date.long())
                }
                record.metric.figure(record.value).let { StatValue(it.value, it.unit) }
            }
        }
    }
}

@Composable
private fun TrendChartCard(series: Map<Metric, List<MetricPoint>>) {
    val metrics = series.keys.toList()
    var chosen by rememberSaveable { mutableStateOf(metrics.first()) }
    // Kept as a date, so switching metric stays on the same workout.
    var inspected by remember { mutableStateOf<LocalDate?>(null) }
    val metric = if (chosen in series) chosen else metrics.first()
    val points = series.getValue(metric)
    val selected = points.indexOfFirst { it.date == inspected }.takeIf { it >= 0 } ?: points.lastIndex
    val point = points[selected]
    val ticks = remember(points, metric) { ticks(metric, points) }

    LiftCard {
        CardHeader(Icons.AutoMirrored.Outlined.ShowChart, Hue.Violet, metric.label(), point.date.long()) {
            metric.figure(point.value).let { StatValue(it.value, it.unit) }
        }
        Spacer(Modifier.height(16.dp))
        if (metrics.size > 1) {
            Choice(metrics, metric, { it.label() }, { chosen = it })
            Spacer(Modifier.height(16.dp))
        }
        DateLine(
            points = points,
            ticks = ticks,
            tickLabel = metric::tick,
            selected = selected,
            onSelect = { inspected = points[it].date },
            description = describe(metric, points),
        )
        Muted(metric.explanation(), Modifier.padding(top = 12.dp))
    }
}

private fun ticks(metric: Metric, points: List<MetricPoint>): List<Double> {
    val min = points.minOf { it.value }
    val max = points.maxOf { it.value }
    return when (metric) {
        Metric.DURATION -> AxisTicks.aroundSeconds(min, max)
        Metric.TOP_WEIGHT, Metric.EST_1RM -> AxisTicks.around(min, max, minStep = 0.5)
        else -> AxisTicks.around(min, max)
    }
}

private fun describe(metric: Metric, points: List<MetricPoint>): String {
    val first = points.first()
    val last = points.last()
    val latest = "${metric.label()} chart. Latest ${metric.figure(last.value)} on ${last.date.long()}."
    if (points.size == 1) return latest
    return "$latest First ${metric.figure(first.value)} on ${first.date.long()}. ${points.size} workouts, " +
        "lowest ${metric.figure(points.minOf { it.value })}, highest ${metric.figure(points.maxOf { it.value })}."
}

@Composable
private fun HistoryCard(day: DayStats) {
    LiftCard {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(day.date.long(), style = MaterialTheme.typography.titleSmall)
            day.volume?.let { Muted("Volume ${Metric.VOLUME.figure(it)}") }
        }
        Text(day.sets.joinToString("  ·  ") { it.text() }, Modifier.padding(top = 6.dp), style = MaterialTheme.typography.bodyMedium)
    }
}
