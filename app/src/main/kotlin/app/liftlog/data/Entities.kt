package app.liftlog.data

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime

@Entity(tableName = "exercise")
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val aliases: List<String>,
    val muscleGroup: String,
    val kind: ExerciseKind,
) {
    fun toDef() = ExerciseDef(id, name, aliases, muscleGroup, kind)
}

@Entity(tableName = "schedule_rule")
data class ScheduleRuleEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val dayOfWeek: DayOfWeek,
    val time: LocalTime,
    val validFrom: LocalDate,
    val validTo: LocalDate?,
)

@Entity(tableName = "schedule_override")
data class ScheduleOverrideEntity(
    @PrimaryKey val originalDate: LocalDate,
    val movedTo: LocalDate?,
    val time: LocalTime?,
)

/** Active while [endedAt] is null; at most one session is active. */
@Entity(tableName = "session", indices = [Index("date")])
data class SessionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val date: LocalDate,
    val startedAt: Instant,
    val endedAt: Instant? = null,
)

@Entity(
    tableName = "set_entry",
    foreignKeys = [
        ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE),
        ForeignKey(ExerciseEntity::class, ["id"], ["exerciseId"], onDelete = ForeignKey.RESTRICT),
    ],
    indices = [Index("sessionId"), Index("exerciseId")],
)
data class SetEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val exerciseId: Long,
    val reps: Int?,
    val weightKg: Double?,
    val durationSec: Int?,
    val loggedAt: Instant,
)

/** Raw transcript, kept so entries can be re-parsed when the parser improves. */
@Entity(
    tableName = "voice_note",
    foreignKeys = [ForeignKey(SessionEntity::class, ["id"], ["sessionId"], onDelete = ForeignKey.CASCADE)],
    indices = [Index("sessionId")],
)
data class VoiceNoteEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val sessionId: Long,
    val transcript: String,
    /** True once the user saved what was parsed from it. */
    val accepted: Boolean,
    val createdAt: Instant,
)

data class SessionWithSets(
    @Embedded val session: SessionEntity,
    @Relation(parentColumn = "id", entityColumn = "sessionId") val sets: List<SetEntity>,
) {
    val lastActivity: Instant get() = sets.maxOfOrNull { it.loggedAt } ?: session.startedAt

    /** Judged by activity, not date, so a workout across midnight carries on. */
    fun isForgotten(now: Instant): Boolean = Duration.between(lastActivity, now) > FORGOTTEN_AFTER

    private companion object {
        val FORGOTTEN_AFTER: Duration = Duration.ofHours(4)
    }
}

/** A set from a finished session, joined with its date. */
data class DatedSet(@Embedded val set: SetEntity, val date: LocalDate)
