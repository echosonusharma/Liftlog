package app.liftlog.day

import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.data.ScheduleRepository
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** A change that was just made; [previous] is what undo puts back. */
data class PlanNotice(val message: String, val originalDate: LocalDate, val previous: ScheduleOverride?)

/** One-off schedule changes with undo, shared by the calendar and day view models. */
class PlanEditor(private val schedule: ScheduleRepository, private val scope: CoroutineScope) {
    private val _notice = MutableStateFlow<PlanNotice?>(null)
    val notice: StateFlow<PlanNotice?> = _notice.asStateFlow()

    fun move(book: PlanBook, workout: PlannedWorkout, to: LocalDate, time: LocalTime) {
        if (!book.canMoveTo(workout, to)) return
        val message = if (to == workout.date) "Time changed" else "Moved to ${shortDate(to)}"
        change(book, workout.originalDate, message) {
            // Back to the usual slot: drop the override instead of storing one that changes nothing.
            if (to == workout.originalDate && time == book.usualTime(to)) schedule.restore(to)
            else schedule.move(workout.originalDate, to, time)
        }
    }

    fun skip(book: PlanBook, workout: PlannedWorkout) =
        change(book, workout.originalDate, "Workout skipped") { schedule.skip(workout.originalDate) }

    fun restore(book: PlanBook, originalDate: LocalDate) {
        if (book.canRestore(originalDate)) change(book, originalDate, "Workout restored") { schedule.restore(originalDate) }
    }

    fun undo(notice: PlanNotice) {
        scope.launch {
            val previous = notice.previous
            val movedTo = previous?.movedTo
            when {
                previous == null -> schedule.restore(notice.originalDate)
                movedTo == null -> schedule.skip(notice.originalDate)
                else -> schedule.move(notice.originalDate, movedTo, previous.time)
            }
        }
    }

    fun noticeShown(notice: PlanNotice) {
        _notice.compareAndSet(notice, null)
    }

    private fun change(book: PlanBook, originalDate: LocalDate, message: String, apply: suspend () -> Unit) {
        scope.launch {
            apply()
            _notice.value = PlanNotice(message, originalDate, book.overrideOf(originalDate))
        }
    }
}
