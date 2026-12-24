package app.liftlog.data

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParsedSet
import app.liftlog.core.schedule.PlannedWorkout
import app.liftlog.core.schedule.ScheduleOverride
import app.liftlog.core.schedule.ScheduleRule
import app.liftlog.core.schedule.Scheduler
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class ScheduleRepository(private val dao: ScheduleDao) {
    val rules: Flow<List<ScheduleRule>> = dao.rules().map { list ->
        list.map { ScheduleRule(it.dayOfWeek, it.time, it.validFrom, it.validTo) }
    }
    val overrides: Flow<List<ScheduleOverride>> = dao.overrides().map { list ->
        list.map { ScheduleOverride(it.originalDate, it.movedTo, it.time) }
    }

    fun planned(from: LocalDate, to: LocalDate): Flow<Map<LocalDate, PlannedWorkout>> =
        combine(rules, overrides) { r, o -> Scheduler.plan(from, to, r, o) }

    /** Weekday to time as it applies on [date]; empty when no schedule is set. */
    suspend fun weekly(date: LocalDate = LocalDate.now()): Map<DayOfWeek, LocalTime> = rules.first()
        .filter { it.validFrom <= date && (it.validTo == null || it.validTo!! >= date) }
        .associate { it.dayOfWeek to it.time }

    /** Applies from [from] onwards; earlier dates keep the schedule they had. */
    suspend fun replaceWeekly(days: Map<DayOfWeek, LocalTime>, from: LocalDate = LocalDate.now()) =
        dao.replaceFrom(from, days.map { (d, t) -> ScheduleRuleEntity(dayOfWeek = d, time = t, validFrom = from, validTo = null) })

    suspend fun move(originalDate: LocalDate, to: LocalDate, time: LocalTime?) =
        dao.upsertOverride(ScheduleOverrideEntity(originalDate, to, time))

    suspend fun skip(originalDate: LocalDate) = dao.upsertOverride(ScheduleOverrideEntity(originalDate, null, null))

    suspend fun restore(originalDate: LocalDate) = dao.deleteOverride(originalDate)
}

class WorkoutRepository(private val dao: WorkoutDao) {
    val exercises: Flow<List<ExerciseDef>> = dao.exercises().map { list -> list.map { it.toDef() } }
    val active: Flow<SessionWithSets?> = dao.active()
    val finishedSets: Flow<List<DatedSet>> = dao.finishedSets()

    fun sessions(from: LocalDate, to: LocalDate): Flow<List<SessionEntity>> = dao.sessions(from, to)
    fun sessionsOn(date: LocalDate): Flow<List<SessionWithSets>> = dao.sessionsOn(date)
    suspend fun allSessions(): List<SessionWithSets> = dao.allSessions()

    /** Sets from the most recent finished session containing the exercise. */
    suspend fun lastPerformance(exerciseId: Long): List<SetEntity> = dao.lastPerformance(exerciseId)

    suspend fun allNotes(): List<VoiceNoteEntity> = dao.allNotes()

    /** Resumes the active session. One left unfinished for hours is closed at its last set first. */
    suspend fun startOrResume(date: LocalDate = LocalDate.now()): Long = dao.startOrResume(date, Instant.now())
    suspend fun finish(sessionId: Long) = dao.endSession(sessionId, Instant.now())
    suspend fun discard(sessionId: Long) = dao.deleteSession(sessionId)

    suspend fun addSets(sessionId: Long, exerciseId: Long, sets: List<ParsedSet>) = dao.insertSets(
        sets.map { SetEntity(0, sessionId, exerciseId, it.reps, it.weightKg, it.durationSec, Instant.now()) },
    )
    suspend fun updateSet(set: SetEntity) = dao.updateSet(set)
    suspend fun deleteSet(id: Long) = dao.deleteSet(id)

    suspend fun addExercise(name: String, muscleGroup: String, kind: ExerciseKind): Long =
        dao.insertExercise(ExerciseEntity(name = name.trim(), aliases = emptyList(), muscleGroup = muscleGroup, kind = kind))

    suspend fun saveNote(sessionId: Long, transcript: String): Long =
        dao.insertNote(VoiceNoteEntity(sessionId = sessionId, transcript = transcript, accepted = false, createdAt = Instant.now()))
    suspend fun acceptNote(id: Long) = dao.acceptNote(id)
}
