package app.liftlog.settings

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.data.SessionEntity
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import app.liftlog.data.VoiceNoteEntity
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Test

class ExportTest {
    private val day = LocalDate.of(2026, 12, 21)
    private val start = Instant.parse("2026-12-21T17:00:00Z")
    private fun set(id: Long, exercise: Long, reps: Int?, kg: Double?, sec: Int? = null) =
        SetEntity(id, 1, exercise, reps, kg, sec, start)

    private val data = ExportData(
        exercises = listOf(
            ExerciseDef(1, "Press, \"strict\"", listOf("ohp"), "Shoulders"),
            ExerciseDef(2, "Plank", emptyList(), "Core", ExerciseKind.DURATION),
        ),
        rules = listOf(ScheduleRule(DayOfWeek.MONDAY, LocalTime.of(18, 0), day)),
        overrides = listOf(ScheduleOverride(day, null)),
        sessions = listOf(
            SessionWithSets(SessionEntity(1, day, start), listOf(set(3, 1, 8, 62.5), set(1, 1, 10, 60.0), set(2, 2, null, null, 90))),
        ),
        notes = listOf(VoiceNoteEntity(7, 1, "bench 10 at 60", true, start)),
    )

    @Test fun csv() = assertEquals(
        "date,exercise,set,reps,weight_kg,duration_s\r\n" +
            "2026-12-21,\"Press, \"\"strict\"\"\",1,10,60,\r\n" +
            "2026-12-21,Plank,1,,,90\r\n" +
            "2026-12-21,\"Press, \"\"strict\"\"\",2,8,62.5,\r\n",
        exportCsv(data),
    )

    @Test fun csvFields() {
        assertEquals("", csvField(null))
        assertEquals("plain", csvField("plain"))
        assertEquals("\"two\nlines\"", csvField("two\nlines"))
    }

    @Test fun emptyExports() {
        val empty = ExportData(emptyList(), emptyList(), emptyList(), emptyList())
        assertEquals("date,exercise,set,reps,weight_kg,duration_s\r\n", exportCsv(empty))
        assertEquals(
            """{"format":"liftlog","version":1,"exportedAt":"2026-12-21T17:00:00Z","exercises":[],"schedule":{"rules":[],"overrides":[]},"sessions":[]}""",
            exportJson(empty, start),
        )
    }

    @Test fun json() = assertEquals(
        """{"format":"liftlog","version":1,"exportedAt":"2026-12-21T17:00:00Z",""" +
            """"exercises":[{"id":1,"name":"Press, \"strict\"","aliases":["ohp"],"muscleGroup":"Shoulders","kind":"WEIGHT_REPS"},""" +
            """{"id":2,"name":"Plank","aliases":[],"muscleGroup":"Core","kind":"DURATION"}],""" +
            """"schedule":{"rules":[{"dayOfWeek":"MONDAY","time":"18:00","validFrom":"2026-12-21","validTo":null}],""" +
            """"overrides":[{"originalDate":"2026-12-21","movedTo":null,"time":null}]},""" +
            """"sessions":[{"id":1,"date":"2026-12-21","startedAt":"2026-12-21T17:00:00Z","endedAt":null,"sets":[""" +
            """{"id":1,"exerciseId":1,"reps":10,"weightKg":60.0,"durationSec":null,"loggedAt":"2026-12-21T17:00:00Z"},""" +
            """{"id":2,"exerciseId":2,"reps":null,"weightKg":null,"durationSec":90,"loggedAt":"2026-12-21T17:00:00Z"},""" +
            """{"id":3,"exerciseId":1,"reps":8,"weightKg":62.5,"durationSec":null,"loggedAt":"2026-12-21T17:00:00Z"}],""" +
            """"voiceNotes":[{"id":7,"transcript":"bench 10 at 60","accepted":true,"createdAt":"2026-12-21T17:00:00Z"}]}]}""",
        exportJson(data, start),
    )

    @Test fun jsonEscapes() = assertEquals("\"a\\\\b\\u000a\\u0001é\"", toJson("a\\b\n\u0001é"))
}
