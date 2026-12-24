package app.liftlog.calendar

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.liftlog.AppContainer
import app.liftlog.data.SessionEntity
import app.liftlog.day.DaySummary
import app.liftlog.day.PlanBook
import app.liftlog.day.PlanEditor
import app.liftlog.day.summarize
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update

data class CalendarPosition(val today: LocalDate, val selected: LocalDate, val monthView: Boolean = false)

data class CalendarData(val marks: Map<LocalDate, DayMark>, val book: PlanBook, val active: SessionEntity?)

data class CalendarUiState(
    val position: CalendarPosition,
    /** Null until the first load, so that "nothing planned" is never claimed too early. */
    val data: CalendarData? = null,
    /** Finished work and the date it belongs to; lags behind the selection for a moment. */
    val summary: Pair<LocalDate, DaySummary?>? = null,
)

@OptIn(ExperimentalCoroutinesApi::class)
class CalendarViewModel(container: AppContainer) : ViewModel() {
    private val schedule = container.schedule
    private val workouts = container.workouts
    private val position = LocalDate.now().let { MutableStateFlow(CalendarPosition(today = it, selected = it)) }

    val editor = PlanEditor(schedule, viewModelScope)

    // State flows keep their last value while the screen is away, so returning never blanks it.
    private val data: StateFlow<CalendarData?> = position
        .map { it.today to YearMonth.from(it.selected) }.distinctUntilChanged()
        .flatMapLatest { (today, month) ->
            val range = windowAround(month)
            combine(
                schedule.rules, schedule.overrides,
                workouts.sessions(range.start, range.endInclusive), workouts.sessions(today, today), workouts.active,
            ) { rules, overrides, sessions, todays, active ->
                val book = PlanBook(today, rules, overrides, doneToday = todays.any { it.endedAt != null })
                CalendarData(dayMarks(range, book, sessions), book, active?.session)
            }
        }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val summary: StateFlow<Pair<LocalDate, DaySummary?>?> = position.map { it.selected }.distinctUntilChanged()
        .flatMapLatest { date ->
            combine(workouts.sessionsOn(date), workouts.exercises) { sessions, exercises ->
                date to summarize(sessions, exercises.associateBy { it.id })
            }
        }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    val state: StateFlow<CalendarUiState> = combine(position, data, summary, ::CalendarUiState)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), CalendarUiState(position.value))

    /** A selection resting on today moves along when the date changes. */
    fun onToday(today: LocalDate) = position.update {
        it.copy(today = today, selected = if (it.selected == it.today) today else it.selected)
    }

    fun select(date: LocalDate) = position.update { it.copy(selected = date) }
    fun showWeek(start: LocalDate) = position.update { it.copy(selected = selectInWeek(start, it.selected, it.today)) }
    fun showMonth(month: YearMonth) = position.update { it.copy(selected = selectInMonth(month, it.selected, it.today)) }
    fun toggleMonthView() = position.update { it.copy(monthView = !it.monthView) }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory { initializer { CalendarViewModel(container) } }
    }
}
