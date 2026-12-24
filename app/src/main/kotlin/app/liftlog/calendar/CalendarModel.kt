package app.liftlog.calendar

import app.liftlog.core.schedule.DayState
import app.liftlog.core.schedule.Scheduler
import app.liftlog.data.SessionEntity
import app.liftlog.day.PlanBook
import app.liftlog.day.formatTime
import app.liftlog.day.longDate
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.temporal.ChronoUnit
import java.time.temporal.TemporalAdjusters

fun LocalDate.weekStart(): LocalDate = with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

/**
 * Pagers need a finite page count, so pages are counted from a fixed point about a thousand
 * years either side of now. A fixed point keeps a saved page valid when today changes.
 */
object WeekPages {
    private val origin = LocalDate.of(2024, 1, 1)
    private const val CENTER = 50_000
    const val COUNT = CENTER * 2
    fun of(date: LocalDate): Int = CENTER + ChronoUnit.WEEKS.between(origin, date.weekStart()).toInt()
    fun start(page: Int): LocalDate = origin.plusWeeks((page - CENTER).toLong())
}

object MonthPages {
    private val origin = YearMonth.of(2024, 1)
    private const val CENTER = 12_000
    const val COUNT = CENTER * 2
    fun of(date: LocalDate): Int = CENTER + ChronoUnit.MONTHS.between(origin, YearMonth.from(date)).toInt()
    fun month(page: Int): YearMonth = origin.plusMonths((page - CENTER).toLong())
}

/** Monday-first rows; null pads the days that belong to neighbouring months. */
fun monthGrid(month: YearMonth): List<List<LocalDate?>> {
    val padding = month.atDay(1).dayOfWeek.value - 1
    val cells = List<LocalDate?>(padding) { null } + (1..month.lengthOfMonth()).map(month::atDay)
    return cells.chunked(7).map { week -> week + List(7 - week.size) { null } }
}

/** Selection follows the visible week, so the card below always describes a date on screen. */
fun selectInWeek(weekStart: LocalDate, selected: LocalDate, today: LocalDate): LocalDate = when (weekStart) {
    selected.weekStart() -> selected
    today.weekStart() -> today
    else -> weekStart.with(TemporalAdjusters.nextOrSame(selected.dayOfWeek))
}

fun selectInMonth(month: YearMonth, selected: LocalDate, today: LocalDate): LocalDate = when (month) {
    YearMonth.from(selected) -> selected
    YearMonth.from(today) -> today
    else -> month.atDay(selected.dayOfMonth.coerceAtMost(month.lengthOfMonth()))
}

/** A neighbouring month each side, so a swipe lands on dates that already have their state. */
fun windowAround(month: YearMonth): ClosedRange<LocalDate> =
    month.minusMonths(1).atDay(1).weekStart()..month.plusMonths(1).atEndOfMonth().weekStart().plusDays(6)

data class DayMark(val state: DayState, val plannedAt: LocalTime?)

fun dayMarks(range: ClosedRange<LocalDate>, book: PlanBook, sessions: List<SessionEntity>): Map<LocalDate, DayMark> {
    val planned = Scheduler.plan(range.start, range.endInclusive, book.rules, book.overrides)
    val done = sessions.filter { it.endedAt != null }.map { it.date }.toSet()
    val active = sessions.filter { it.endedAt == null }.map { it.date }.toSet()
    return generateSequence(range.start) { it.plusDays(1) }.takeWhile { it <= range.endInclusive }.associateWith { date ->
        val state = Scheduler.state(date, book.today, planned = date in planned, done = date in done)
        // A workout still running past midnight has not been missed.
        DayMark(if (state == DayState.MISSED && date in active) DayState.PLANNED else state, planned[date]?.time)
    }
}

fun describeDay(date: LocalDate, today: LocalDate, mark: DayMark?, is24Hour: Boolean): String = listOfNotNull(
    longDate(date, today),
    "today".takeIf { date == today },
    when (mark?.state) {
        DayState.DONE -> "workout done"
        DayState.PLANNED -> "workout planned" + mark.plannedAt?.let { " at ${formatTime(it, is24Hour)}" }.orEmpty()
        DayState.MISSED -> "workout missed"
        DayState.REST -> "rest day"
        null -> null
    },
).joinToString(", ")

data class WeekProgress(
    /** One entry per date with a planned or finished workout, in date order. */
    val days: List<Pair<LocalDate, DayState>>,
    val planned: Int,
    /** Planned dates that were trained; workouts on other dates count as [extra]. */
    val plannedDone: Int,
    val missed: Int,
    val extra: Int,
) {
    val toGo: Int get() = planned - plannedDone - missed
}

/** Null while the week is not fully loaded: a partial count would be wrong. */
fun weekProgress(weekStart: LocalDate, marks: Map<LocalDate, DayMark>): WeekProgress? {
    val days = (0L..6L).map { offset ->
        val date = weekStart.plusDays(offset)
        date to (marks[date] ?: return null)
    }
    return WeekProgress(
        days = days.filter { it.second.state != DayState.REST }.map { (date, mark) -> date to mark.state },
        planned = days.count { it.second.plannedAt != null },
        plannedDone = days.count { it.second.plannedAt != null && it.second.state == DayState.DONE },
        missed = days.count { it.second.state == DayState.MISSED },
        extra = days.count { it.second.plannedAt == null && it.second.state == DayState.DONE },
    )
}

fun describeProgress(progress: WeekProgress): String = listOfNotNull(
    progress.missed.takeIf { it > 0 }?.let { "$it missed" },
    progress.toGo.takeIf { it > 0 }?.let { "$it to go" },
    progress.extra.takeIf { it > 0 }?.let { if (progress.planned > 0) "$it extra" else "$it unplanned" },
).joinToString(", ").ifEmpty { if (progress.planned > 0) "All planned workouts done" else "Nothing planned" }
