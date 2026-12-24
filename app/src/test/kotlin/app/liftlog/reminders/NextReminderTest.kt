package app.liftlog.reminders

import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import java.time.DayOfWeek
import java.time.DayOfWeek.FRIDAY
import java.time.DayOfWeek.MONDAY
import java.time.DayOfWeek.SUNDAY
import java.time.DayOfWeek.WEDNESDAY
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NextReminderTest {
    private val berlin = ZoneId.of("Europe/Berlin")
    private val monday = LocalDate.of(2026, 12, 21)
    private val six = LocalTime.of(18, 0)
    private val rules = rules(six, MONDAY, WEDNESDAY, FRIDAY)
    private val mondayWorkout = PlannedWorkout(monday, six, monday)

    private fun rules(time: LocalTime, vararg days: DayOfWeek, from: LocalDate = LocalDate.of(2026, 1, 1)) =
        days.map { ScheduleRule(it, time, from) }

    private fun at(date: LocalDate, time: String, zone: ZoneId = berlin): Instant =
        LocalDateTime.of(date, LocalTime.parse(time)).atZone(zone).toInstant()

    private fun next(
        now: Instant,
        rules: List<ScheduleRule> = this.rules,
        overrides: List<ScheduleOverride> = emptyList(),
        snooze: Snooze? = null,
        handled: Set<PlannedWorkout> = emptySet(),
        since: Instant = now,
        zone: ZoneId = berlin,
    ) = nextReminder(now, zone, rules, overrides, snooze, handled, since)

    @Test fun noSchedule() = assertNull(next(at(monday, "12:00"), rules = emptyList()))

    @Test fun endedSchedule() =
        assertNull(next(at(monday, "12:00"), rules = rules.map { it.copy(validTo = monday.minusDays(1)) }))

    @Test fun laterToday() = assertEquals(Reminder(mondayWorkout, at(monday, "18:00")), next(at(monday, "12:00")))

    @Test fun todayAlreadyPassed() =
        assertEquals(at(monday.plusDays(2), "18:00"), next(at(monday, "18:30"))?.at)

    @Test fun missedWithinAnHourIsDueNow() {
        val now = at(monday, "18:59")
        assertEquals(Reminder(mondayWorkout, at(monday, "18:00")), next(now, since = at(monday, "09:00")))
    }

    @Test fun missedByMoreThanAnHourMovesOn() {
        val now = at(monday, "19:01")
        assertEquals(at(monday.plusDays(2), "18:00"), next(now, since = at(monday, "09:00"))?.at)
    }

    @Test fun missedJustBeforeMidnight() {
        val late = rules(LocalTime.of(23, 50), MONDAY)
        val now = at(monday.plusDays(1), "00:20")
        assertEquals(at(monday, "23:50"), next(now, late, since = at(monday, "20:00"))?.at)
    }

    @Test fun handledIsNotRepeated() {
        val now = at(monday, "18:00")
        assertEquals(
            at(monday.plusDays(2), "18:00"),
            next(now, handled = setOf(mondayWorkout), since = at(monday, "09:00"))?.at,
        )
    }

    @Test fun handledIsNotRepeatedAfterClockOrZoneMovesBack() {
        val london = ZoneId.of("Europe/London")
        val now = at(monday, "17:30", london)
        assertEquals(
            at(monday.plusDays(2), "18:00", london),
            next(now, handled = setOf(mondayWorkout), since = now + Duration.ofHours(1), zone = london)?.at,
        )
    }

    @Test fun lastSyncInTheFutureDoesNotSilenceReminders() =
        assertEquals(at(monday, "18:00"), next(at(monday, "17:00"), since = at(monday.plusDays(30), "12:00"))?.at)

    @Test fun movedAfterItsReminderGetsANewOne() {
        val moved = ScheduleOverride(monday, monday, LocalTime.of(20, 0))
        assertEquals(
            at(monday, "20:00"),
            next(at(monday, "18:30"), overrides = listOf(moved), handled = setOf(mondayWorkout))?.at,
        )
    }

    @Test fun movedToAnotherDay() {
        val tuesday = monday.plusDays(1)
        val r = next(at(monday, "12:00"), overrides = listOf(ScheduleOverride(monday, tuesday, LocalTime.of(7, 0))))
        assertEquals(Reminder(PlannedWorkout(tuesday, LocalTime.of(7, 0), monday), at(tuesday, "07:00")), r)
    }

    @Test fun skipped() =
        assertEquals(
            at(monday.plusDays(2), "18:00"),
            next(at(monday, "12:00"), overrides = listOf(ScheduleOverride(monday, null)))?.at,
        )

    @Test fun manySkippedWeeks() {
        val skips = (0L..9L).map { ScheduleOverride(monday.plusWeeks(it), null) }
        assertEquals(at(monday.plusWeeks(10), "18:00"), next(at(monday, "12:00"), rules(six, MONDAY), skips)?.at)
    }

    @Test fun scheduleStartingLater() {
        val start = monday.plusWeeks(8)
        assertEquals(at(start, "18:00"), next(at(monday, "12:00"), rules(six, MONDAY, from = start))?.at)
    }

    @Test fun snoozeComesFirstAndRegularFollows() {
        val now = at(monday, "18:01")
        val snooze = Snooze(mondayWorkout, at(monday, "18:11"))
        val handled = setOf(mondayWorkout)
        assertEquals(Reminder(mondayWorkout, snooze.at), next(now, snooze = snooze, handled = handled))
        assertEquals(at(monday.plusDays(2), "18:00"), next(snooze.at, handled = handled)?.at)
    }

    @Test fun regularDueBeforeSnoozeIsNotLost() {
        val early = rules(LocalTime.of(0, 5), MONDAY, DayOfWeek.TUESDAY)
        val first = PlannedWorkout(monday, LocalTime.of(0, 5), monday)
        val tuesday = monday.plusDays(1)
        val snooze = Snooze(first, at(tuesday, "00:20"))
        val handled = setOf(first)
        val regular = next(at(monday, "23:55"), early, snooze = snooze, handled = handled)!!
        assertEquals(at(tuesday, "00:05"), regular.at)
        assertEquals(snooze.at, next(regular.at, early, snooze = snooze, handled = handled + regular.workout)?.at)
    }

    @Test fun snoozeSurvivesALateBootOnlyWithinAnHour() {
        val snooze = Snooze(mondayWorkout, at(monday, "18:11"))
        val handled = setOf(mondayWorkout)
        val since = at(monday, "18:01")
        assertEquals(snooze.at, next(at(monday, "19:00"), snooze = snooze, handled = handled, since = since)?.at)
        assertEquals(
            at(monday.plusDays(2), "18:00"),
            next(at(monday, "19:12"), snooze = snooze, handled = handled, since = since)?.at,
        )
    }

    @Test fun snoozeIsDroppedWhenItsWorkoutIsSkipped() {
        val snooze = Snooze(mondayWorkout, at(monday, "18:11"))
        val r = next(
            at(monday, "18:05"), overrides = listOf(ScheduleOverride(monday, null)),
            snooze = snooze, handled = setOf(mondayWorkout),
        )
        assertEquals(at(monday.plusDays(2), "18:00"), r?.at)
    }

    @Test fun acrossTheYearBoundary() {
        val friday = LocalDate.of(2027, 1, 1)
        assertEquals(at(friday, "18:00"), next(at(LocalDate.of(2026, 12, 30), "19:00"))?.at)
    }

    @Test fun timeInsideTheSpringGapFiresOnceAfterIt() {
        val sunday = LocalDate.of(2026, 3, 29)
        val night = rules(LocalTime.of(2, 30), SUNDAY)
        val r = next(at(sunday, "00:00"), night)!!
        assertEquals(at(sunday, "03:30"), r.at)
        assertEquals(at(sunday.plusWeeks(1), "02:30"), next(r.at, night, handled = setOf(r.workout))?.at)
    }

    @Test fun wallClockTimeIsKeptAcrossDst() {
        val saturday = LocalDate.of(2026, 3, 28)
        val now = at(saturday, "18:00")
        val r = next(now, rules(six, SUNDAY))!!
        assertEquals(Duration.ofHours(23), Duration.between(now, r.at))
    }

    @Test fun repeatedAutumnHourFiresOnce() {
        val sunday = LocalDate.of(2026, 10, 25)
        val night = rules(LocalTime.of(2, 30), SUNDAY)
        val r = next(at(sunday, "00:00"), night)!!
        val secondHour = r.at + Duration.ofHours(1)
        assertEquals(at(sunday.plusWeeks(1), "02:30"), next(secondHour, night, handled = setOf(r.workout), since = r.at)?.at)
    }

    @Test fun keyRoundTrip() {
        val w = PlannedWorkout(monday.plusDays(1), LocalTime.of(7, 5), monday)
        assertEquals("2026-12-21/2026-12-22/07:05", w.toKey())
        assertEquals(w, workoutFromKey(w.toKey()))
        assertNull(workoutFromKey("nonsense"))
    }
}
