package app.liftlog.schedule

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.liftlog.AppContainer
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class ScheduleUiState(
    val saved: Map<DayOfWeek, LocalTime>,
    val draft: ScheduleDraft,
    /** One-off moves and skips from today on, which saving would drop. */
    val hasUpcomingChanges: Boolean,
    val closing: Boolean = false,
) {
    val changed: Boolean get() = draft.toWeekly() != saved
    val canSave: Boolean get() = changed && draft.days.isNotEmpty() && !closing
}

class ScheduleViewModel(container: AppContainer) : ViewModel() {
    private val schedule = container.schedule
    private val _state = MutableStateFlow<ScheduleUiState?>(null)

    /** Null until the saved schedule is read. */
    val state: StateFlow<ScheduleUiState?> = _state.asStateFlow()

    init {
        viewModelScope.launch {
            val weekly = schedule.weekly()
            val changes = hasUpcomingChanges(schedule.overrides.first(), LocalDate.now())
            _state.value = ScheduleUiState(weekly, ScheduleDraft.from(weekly), changes)
        }
    }

    fun edit(change: (ScheduleDraft) -> ScheduleDraft) = _state.update { it?.copy(draft = change(it.draft)) }

    fun save() {
        val current = _state.value?.takeIf { it.canSave } ?: return
        close { schedule.replaceWeekly(current.draft.toWeekly()) }
    }

    fun clear() = close {
        val today = LocalDate.now()
        val leftovers = leftoverMoves(schedule.overrides.first(), today)
        schedule.replaceWeekly(emptyMap(), today)
        leftovers.forEach { schedule.skip(it) }
    }

    private fun close(write: suspend () -> Unit) {
        viewModelScope.launch {
            write()
            _state.update { it?.copy(closing = true) }
        }
    }

    companion object {
        fun factory(container: AppContainer) = viewModelFactory { initializer { ScheduleViewModel(container) } }
    }
}
