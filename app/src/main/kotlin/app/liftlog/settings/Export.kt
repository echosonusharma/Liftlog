package app.liftlog.settings

import app.liftlog.core.ExerciseDef
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.data.SessionWithSets
import app.liftlog.data.VoiceNoteEntity
import java.math.BigDecimal
import java.time.Instant

data class ExportData(
    val exercises: List<ExerciseDef>,
    val rules: List<ScheduleRule>,
    val overrides: List<ScheduleOverride>,
    val sessions: List<SessionWithSets>,
    val notes: List<VoiceNoteEntity> = emptyList(),
)

/** Everything needed to restore. Bump "version" when the shape changes, so an import can tell. */
fun exportJson(data: ExportData, exportedAt: Instant): String {
    val notes = data.notes.groupBy { it.sessionId }
    return toJson(
        mapOf(
            "format" to "liftlog",
            "version" to 1,
            "exportedAt" to exportedAt,
            "exercises" to data.exercises.map {
                mapOf("id" to it.id, "name" to it.name, "aliases" to it.aliases, "muscleGroup" to it.muscleGroup, "kind" to it.kind)
            },
            "schedule" to mapOf(
                "rules" to data.rules.map {
                    mapOf("dayOfWeek" to it.dayOfWeek, "time" to it.time, "validFrom" to it.validFrom, "validTo" to it.validTo)
                },
                "overrides" to data.overrides.map {
                    mapOf("originalDate" to it.originalDate, "movedTo" to it.movedTo, "time" to it.time)
                },
            ),
            "sessions" to data.sessions.map { (session, sets) ->
                mapOf(
                    "id" to session.id,
                    "date" to session.date,
                    "startedAt" to session.startedAt,
                    "endedAt" to session.endedAt,
                    "sets" to sets.sortedBy { it.id }.map {
                        mapOf(
                            "id" to it.id, "exerciseId" to it.exerciseId, "reps" to it.reps,
                            "weightKg" to it.weightKg, "durationSec" to it.durationSec, "loggedAt" to it.loggedAt,
                        )
                    },
                    "voiceNotes" to notes[session.id].orEmpty().map {
                        mapOf("id" to it.id, "transcript" to it.transcript, "accepted" to it.accepted, "createdAt" to it.createdAt)
                    },
                )
            },
        ),
    )
}

/** One row per set, numbered per exercise within a session. Missing values stay empty. */
fun exportCsv(data: ExportData): String {
    val names = data.exercises.associate { it.id to it.name }
    val rows = data.sessions.flatMap { (session, sets) ->
        val counts = mutableMapOf<Long, Int>()
        sets.sortedBy { it.id }.map {
            val number = counts.merge(it.exerciseId, 1, Int::plus)
            listOf(session.date, names[it.exerciseId], number, it.reps, it.weightKg?.plain(), it.durationSec)
        }
    }
    val header = listOf("date", "exercise", "set", "reps", "weight_kg", "duration_s")
    return (listOf(header) + rows).joinToString("") { row -> row.joinToString(",", postfix = "\r\n", transform = ::csvField) }
}

private fun Double.plain() = BigDecimal.valueOf(this).stripTrailingZeros().toPlainString()

internal fun csvField(value: Any?): String {
    val text = value?.toString().orEmpty()
    return if (text.any { it in ",\"\r\n" }) "\"${text.replace("\"", "\"\"")}\"" else text
}

/** Hand-written because org.json is only a stub in JVM tests. Dates and enums become strings. */
internal fun toJson(value: Any?): String = when (value) {
    null -> "null"
    is Boolean, is Int, is Long -> value.toString()
    is Double -> value.also { require(it.isFinite()) { "JSON has no $it" } }.toString()
    is Map<*, *> -> value.entries.joinToString(",", "{", "}") { (k, v) -> "${toJson(k.toString())}:${toJson(v)}" }
    is List<*> -> value.joinToString(",", "[", "]", transform = ::toJson)
    else -> value.toString().asIterable().joinToString("", "\"", "\"") { c ->
        when {
            c == '"' || c == '\\' -> "\\$c"
            c < ' ' -> "\\u%04x".format(c.code)
            else -> c.toString()
        }
    }
}
