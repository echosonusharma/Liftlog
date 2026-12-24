package app.liftlog.data

import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ForgottenSessionTest {
    private val start = Instant.parse("2026-12-21T22:30:00Z")
    private fun session(vararg setsAfterMinutes: Long) = SessionWithSets(
        SessionEntity(1, LocalDate.of(2026, 12, 21), start),
        setsAfterMinutes.map { SetEntity(it, 1, 1, 8, 60.0, null, start.plus(Duration.ofMinutes(it))) },
    )

    @Test fun recentActivityKeepsItOpenAcrossMidnight() {
        assertFalse(session().isForgotten(start.plus(Duration.ofHours(3))))
        assertFalse(session(10, 200).isForgotten(start.plus(Duration.ofHours(5))))
    }

    @Test fun hoursWithoutActivityMeanForgotten() {
        assertTrue(session().isForgotten(start.plus(Duration.ofHours(5))))
        assertTrue(session(40).isForgotten(start.plus(Duration.ofDays(2))))
    }
}
