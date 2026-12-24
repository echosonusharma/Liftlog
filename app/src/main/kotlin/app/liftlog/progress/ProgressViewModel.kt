package app.liftlog.progress

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.liftlog.AppContainer
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.schedule.Scheduler
import app.liftlog.core.stats.DayStats
import app.liftlog.core.stats.ExerciseStats
import app.liftlog.core.stats.LoggedSession
import app.liftlog.core.stats.LoggedSet
import app.liftlog.core.stats.Metric
import app.liftlog.core.stats.MetricPoint
import app.liftlog.core.stats.ProgressStats
import app.liftlog.core.stats.ProgressSummary
import app.liftlog.core.stats.Record
import app.liftlog.data.DatedSet
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn

internal enum class Range(val label: String, val weeks: Int) {
    Month("4 weeks", 4), Quarter("12 weeks", 12), Year("1 year", 52)
}

/** A null [summary] means no workout was ever finished; "still loading" is a null state instead. */
internal data class ProgressState(val range: Range, val today: LocalDate, val summary: ProgressSummary?)

private fun DatedSet.toLogged() = LoggedSet(set.exerciseId, date, set.reps, set.weightKg, set.durationSec)

// Long enough to survive rotation and opening an exercise, short enough not to recompute during a workout.
private val whileVisible = SharingStarted.WhileSubscribed(5_000)

internal class ProgressViewModel(container: AppContainer) : ViewModel() {
    private class History(
        val sets: List<LoggedSet>,
        val sessions: List<LoggedSession>,
        val exercises: List<ExerciseDef>,
    )

    val range = MutableStateFlow(Range.Quarter)
    private val today = MutableStateFlow(LocalDate.now())

    private val history: Flow<History> = combine(
        container.workouts.finishedSets,
        container.workouts.sessions(LocalDate.ofEpochDay(0), LocalDate.of(9999, 12, 31)),
        container.workouts.exercises,
    ) { sets, sessions, exercises ->
        History(
            sets.map { it.toLogged() },
            sessions.mapNotNull { s -> s.endedAt?.let { LoggedSession(s.date, s.startedAt, it) } },
            exercises,
        )
    }

    private val planned: Flow<Set<LocalDate>> =
        combine(container.schedule.rules, container.schedule.overrides, today) { rules, overrides, today ->
            val from = rules.minOfOrNull { it.validFrom } ?: return@combine emptySet()
            Scheduler.plan(from, ProgressStats.weekStart(today).plusDays(6), rules, overrides).keys.toSet()
        }

    val state: StateFlow<ProgressState?> = combine(history, planned, range, today) { h, planned, range, today ->
        ProgressState(range, today, ProgressStats.summary(range.weeks, today, planned, h.sessions, h.sets, h.exercises))
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, whileVisible, null)

    fun refreshToday() {
        today.value = LocalDate.now()
    }
}

internal data class ExerciseState(
    val name: String,
    val days: List<DayStats>,
    val series: Map<Metric, List<MetricPoint>>,
    val records: List<Record>,
)

internal class ExerciseProgressViewModel(container: AppContainer, exerciseId: Long) : ViewModel() {
    val state: StateFlow<ExerciseState?> = combine(
        container.workouts.exercises.map { list -> list.find { it.id == exerciseId } },
        container.workouts.finishedSets,
    ) { exercise, sets ->
        val days = ExerciseStats.days(sets.filter { it.set.exerciseId == exerciseId }.map { it.toLogged() })
        val metrics = ExerciseStats.metrics(exercise?.kind ?: ExerciseKind.WEIGHT_REPS, days)
        ExerciseState(
            name = exercise?.name.orEmpty(),
            days = days.asReversed(),
            series = metrics.associateWith { ExerciseStats.series(days, it) },
            records = metrics.mapNotNull { ExerciseStats.record(days, it) },
        )
    }.conflate().flowOn(Dispatchers.Default).stateIn(viewModelScope, whileVisible, null)
}
