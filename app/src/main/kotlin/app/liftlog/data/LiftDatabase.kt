package app.liftlog.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.Upsert
import androidx.sqlite.db.SupportSQLiteDatabase
import app.liftlog.core.ExerciseCatalog
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import kotlinx.coroutines.flow.Flow

class Converters {
    @TypeConverter fun dateToLong(v: LocalDate?): Long? = v?.toEpochDay()
    @TypeConverter fun longToDate(v: Long?): LocalDate? = v?.let(LocalDate::ofEpochDay)
    @TypeConverter fun timeToInt(v: LocalTime?): Int? = v?.toSecondOfDay()
    @TypeConverter fun intToTime(v: Int?): LocalTime? = v?.let { LocalTime.ofSecondOfDay(it.toLong()) }
    @TypeConverter fun instantToLong(v: Instant?): Long? = v?.toEpochMilli()
    @TypeConverter fun longToInstant(v: Long?): Instant? = v?.let(Instant::ofEpochMilli)
    @TypeConverter fun dowToInt(v: DayOfWeek): Int = v.value
    @TypeConverter fun intToDow(v: Int): DayOfWeek = DayOfWeek.of(v)
    @TypeConverter fun listToString(v: List<String>): String = v.joinToString("|")
    @TypeConverter fun stringToList(v: String): List<String> = v.split("|").filter { it.isNotBlank() }
}

@Dao
interface ScheduleDao {
    @Query("SELECT * FROM schedule_rule ORDER BY validFrom, dayOfWeek") fun rules(): Flow<List<ScheduleRuleEntity>>
    @Query("SELECT * FROM schedule_override") fun overrides(): Flow<List<ScheduleOverrideEntity>>
    @Query("DELETE FROM schedule_rule WHERE validFrom >= :from") suspend fun deleteRulesFrom(from: LocalDate)
    @Query("UPDATE schedule_rule SET validTo = :last WHERE validTo IS NULL OR validTo > :last")
    suspend fun closeRules(last: LocalDate)
    /** Keeps a later workout that was moved to a day already gone by: that is history. */
    @Query("DELETE FROM schedule_override WHERE originalDate >= :from AND (movedTo IS NULL OR movedTo >= :from)")
    suspend fun deleteOverridesFrom(from: LocalDate)
    /** (epochDay + 3) % 7 + 1 is the ISO weekday; day 0 was a Thursday. */
    @Query("UPDATE schedule_override SET movedTo = NULL WHERE movedTo >= :from AND (movedTo + 3) % 7 + 1 IN (:isoDays)")
    suspend fun skipMovesOnto(isoDays: List<Int>, from: LocalDate)
    @Insert suspend fun insertRules(rules: List<ScheduleRuleEntity>)
    @Upsert suspend fun upsertOverride(o: ScheduleOverrideEntity)
    @Query("DELETE FROM schedule_override WHERE originalDate = :date") suspend fun deleteOverride(date: LocalDate)

    @Transaction
    suspend fun replaceFrom(from: LocalDate, rules: List<ScheduleRuleEntity>) {
        deleteRulesFrom(from)
        closeRules(from.minusDays(1))
        deleteOverridesFrom(from)
        insertRules(rules)
        // The regular workout wins that date; left as is, the moved one would resurface when it is skipped.
        skipMovesOnto(rules.map { it.dayOfWeek.value }, from)
    }
}

@Dao
interface WorkoutDao {
    @Query("SELECT * FROM exercise ORDER BY name") fun exercises(): Flow<List<ExerciseEntity>>
    @Insert suspend fun insertExercise(e: ExerciseEntity): Long
    @Query("SELECT * FROM session WHERE date BETWEEN :from AND :to ORDER BY startedAt")
    fun sessions(from: LocalDate, to: LocalDate): Flow<List<SessionEntity>>
    @Transaction @Query("SELECT * FROM session WHERE date = :date ORDER BY startedAt")
    fun sessionsOn(date: LocalDate): Flow<List<SessionWithSets>>
    @Transaction @Query("SELECT * FROM session WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    fun active(): Flow<SessionWithSets?>
    @Transaction @Query("SELECT * FROM session WHERE endedAt IS NULL ORDER BY startedAt DESC LIMIT 1")
    suspend fun activeNow(): SessionWithSets?
    @Query("SELECT * FROM voice_note ORDER BY id") suspend fun allNotes(): List<VoiceNoteEntity>
    @Transaction @Query("SELECT * FROM session ORDER BY startedAt") suspend fun allSessions(): List<SessionWithSets>
    @Query("SELECT s.*, x.date AS date FROM set_entry s JOIN session x ON x.id = s.sessionId WHERE x.endedAt IS NOT NULL ORDER BY s.loggedAt, s.id")
    fun finishedSets(): Flow<List<DatedSet>>
    @Query("SELECT s.* FROM set_entry s JOIN session x ON x.id = s.sessionId WHERE s.exerciseId = :exerciseId AND x.endedAt IS NOT NULL AND x.id = (SELECT x2.id FROM session x2 JOIN set_entry s2 ON s2.sessionId = x2.id WHERE s2.exerciseId = :exerciseId AND x2.endedAt IS NOT NULL ORDER BY x2.startedAt DESC LIMIT 1) ORDER BY s.id")
    suspend fun lastPerformance(exerciseId: Long): List<SetEntity>
    @Insert suspend fun insertSession(s: SessionEntity): Long
    @Query("UPDATE session SET endedAt = :at WHERE id = :id") suspend fun endSession(id: Long, at: Instant)
    @Query("DELETE FROM session WHERE id = :id") suspend fun deleteSession(id: Long)
    @Insert suspend fun insertSets(sets: List<SetEntity>)
    @Update suspend fun updateSet(set: SetEntity)
    @Query("DELETE FROM set_entry WHERE id = :id") suspend fun deleteSet(id: Long)
    @Insert suspend fun insertNote(n: VoiceNoteEntity): Long
    @Query("UPDATE voice_note SET accepted = 1 WHERE id = :id") suspend fun acceptNote(id: Long)

    @Transaction
    suspend fun startOrResume(date: LocalDate, at: Instant): Long {
        val active = activeNow()
        if (active != null) {
            if (!active.isForgotten(at)) return active.session.id
            if (active.sets.isEmpty()) deleteSession(active.session.id) else endSession(active.session.id, active.lastActivity)
        }
        return insertSession(SessionEntity(date = date, startedAt = at))
    }
}

@Database(
    entities = [
        ExerciseEntity::class, ScheduleRuleEntity::class, ScheduleOverrideEntity::class,
        SessionEntity::class, SetEntity::class, VoiceNoteEntity::class,
    ],
    version = 1,
)
@TypeConverters(Converters::class)
abstract class LiftDatabase : RoomDatabase() {
    abstract fun schedule(): ScheduleDao
    abstract fun workouts(): WorkoutDao

    companion object {
        fun open(context: Context): LiftDatabase =
            Room.databaseBuilder(context, LiftDatabase::class.java, "liftlog.db")
                .addCallback(object : Callback() {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        val converters = Converters()
                        ExerciseCatalog.defaults.forEach {
                            db.execSQL(
                                "INSERT INTO exercise (id, name, aliases, muscleGroup, kind) VALUES (?, ?, ?, ?, ?)",
                                arrayOf<Any>(it.id, it.name, converters.listToString(it.aliases), it.muscleGroup, it.kind.name),
                            )
                        }
                    }
                })
                .build()
    }
}
