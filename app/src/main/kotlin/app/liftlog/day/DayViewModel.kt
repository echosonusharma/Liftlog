package app.liftlog.day

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.liftlog.AppContainer
import app.liftlog.core.ExerciseDef
import app.liftlog.core.schedule.DayState
import app.liftlog.core.schedule.Scheduler
import app.liftlog.data.SessionEntity
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import java.time.LocalDate
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class DayUiState(
    val book: PlanBook,
    val state: DayState,
    val finished: List<SessionWithSets>,
    val active: SessionEntity?,
    val exercises: Map<Long, ExerciseDef>,
)

@OptIn(ExperimentalCoroutinesApi::class)
class DayViewModel(private val date: LocalDate, container: AppContainer) : ViewModel() {
    private val schedule = container.schedule
    private val workouts = container.workouts
    private val today = MutableStateFlow(LocalDate.now())

    val editor = PlanEditor(schedule, viewModelScope)

    private val book: Flow<PlanBook> = today.flatMapLatest { day ->
        combine(schedule.rules, schedule.overrides, workouts.sessions(day, day)) { rules, overrides, sessions ->
            PlanBook(day, rules, overrides, doneToday = sessions.any { it.endedAt != null })
        }
    }

    /** Null until the first load. */
    val state: StateFlow<DayUiState?> = combine(
        book, workouts.sessionsOn(date), workouts.active, workouts.exercises,
    ) { book, sessions, active, exercises ->
        val finished = sessions.filter { it.session.endedAt != null }
        DayUiState(
            book = book,
            state = Scheduler.state(date, book.today, planned = book.plannedOn(date) != null, done = finished.isNotEmpty()),
            finished = finished,
            active = active?.session,
            exercises = exercises.associateBy { it.id },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onToday(day: LocalDate) { today.value = day }

    fun updateSet(set: SetEntity, edit: SetEdit) {
        viewModelScope.launch {
            workouts.updateSet(set.copy(reps = edit.reps, weightKg = edit.weightKg, durationSec = edit.durationSec))
        }
    }

    fun deleteSet(set: SetEntity) { viewModelScope.launch { workouts.deleteSet(set.id) } }

    fun deleteSession(session: SessionEntity) { viewModelScope.launch { workouts.discard(session.id) } }

    companion object {
        fun factory(date: LocalDate, container: AppContainer) = viewModelFactory { initializer { DayViewModel(date, container) } }
    }
}
