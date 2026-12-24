package app.liftlog.day

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import java.time.Duration

/** Consecutive sets with the same values, shown as one line. */
data class SetRun(val sets: List<SetEntity>)

data class ExerciseLog(val exerciseId: Long, val name: String, val kind: ExerciseKind?, val runs: List<SetRun>) {
    val setCount: Int get() = runs.sumOf { it.sets.size }
}

data class DaySummary(val exercises: List<String>, val sets: Int, val volumeKg: Double, val duration: Duration)

/** Exercises in the order they were first performed; returning to one later adds to its group. */
fun groupByExercise(sets: List<SetEntity>, exercises: Map<Long, ExerciseDef>): List<ExerciseLog> =
    sets.sortedWith(compareBy({ it.loggedAt }, { it.id })).groupBy { it.exerciseId }.map { (id, own) ->
        ExerciseLog(id, exercises[id]?.name ?: "Unknown exercise", exercises[id]?.kind, collapse(own))
    }

private fun collapse(sets: List<SetEntity>): List<SetRun> = buildList {
    sets.forEach { set ->
        val last = lastOrNull()
        if (last != null && last.sets.first().sameValues(set)) set(lastIndex, SetRun(last.sets + set))
        else add(SetRun(listOf(set)))
    }
}

private fun SetEntity.sameValues(o: SetEntity) =
    reps == o.reps && weightKg == o.weightKg && durationSec == o.durationSec

/** Sets without both a weight and reps have no volume. */
fun volumeKg(sets: List<SetEntity>): Double = sets.sumOf { (it.weightKg ?: 0.0) * (it.reps ?: 0) }

/** Null when nothing was finished. */
fun summarize(sessions: List<SessionWithSets>, exercises: Map<Long, ExerciseDef>): DaySummary? {
    val finished = sessions.filter { it.session.endedAt != null }
    if (finished.isEmpty()) return null
    val sets = finished.flatMap { it.sets }
    return DaySummary(
        exercises = groupByExercise(sets, exercises).map { it.name },
        sets = sets.size,
        volumeKg = volumeKg(sets),
        duration = finished.fold(Duration.ZERO) { sum, s -> sum + Duration.between(s.session.startedAt, s.session.endedAt) },
    )
}

/** "60 kg × 10", or "3 × 10 at 60 kg" for a run of equal sets. */
fun describe(run: SetRun): String {
    val set = run.sets.first()
    val n = run.sets.size
    val weight = set.weightKg?.let { "${formatKg(it)} kg" }
    val time = set.durationSec?.let(::formatSeconds)
    val reps = set.reps
    val at = weight?.let { " at $it" }.orEmpty()
    return when {
        reps != null && n > 1 -> "$n × $reps" + (if (weight == null) " reps" else at) + time?.let { ", $it" }.orEmpty()
        reps != null -> (if (weight == null) plural(reps, "rep") else "$weight × $reps") + time?.let { ", $it" }.orEmpty()
        time != null -> (if (n > 1) "$n × $time" else time) + at
        weight != null -> (if (n > 1) "$n sets$at" else weight) + ", reps missing"
        else -> (if (n > 1) "$n sets, " else "") + "no values"
    }
}

data class SetEdit(val reps: Int?, val weightKg: Double?, val durationSec: Int?)

sealed interface Field<out T> {
    data class Value<T>(val value: T?) : Field<T>
    data object Invalid : Field<Nothing>
}

private val wholeNumber = Regex("""\d{1,4}""")
private val decimalNumber = Regex("""\d{1,4}([.,]\d{1,3})?""")
private val minutesSeconds = Regex("""(\d{1,3}):([0-5]\d)""")

/** Blank means "not recorded", never zero. */
fun parseReps(text: String): Field<Int> = parse(text) { t ->
    t.takeIf(wholeNumber::matches)?.toInt()?.takeIf { it in 1..999 }
}

/** Accepts a decimal comma: numeric keyboards offer it in many locales. */
fun parseWeight(text: String): Field<Double> = parse(text) { t ->
    t.takeIf(decimalNumber::matches)?.replace(',', '.')?.toDouble()?.takeIf { it <= 1000 }
}

/** Seconds ("90") or minutes and seconds ("1:30"). */
fun parseSeconds(text: String): Field<Int> = parse(text) { t ->
    val clock = minutesSeconds.matchEntire(t)
    val seconds = if (clock != null) clock.groupValues[1].toInt() * 60 + clock.groupValues[2].toInt()
    else t.takeIf { it.length <= 5 && it.all { c -> c in '0'..'9' } }?.toInt()
    seconds?.takeIf { it in 1..86_400 }
}

private fun <T : Any> parse(text: String, read: (String) -> T?): Field<T> {
    val t = text.trim()
    if (t.isEmpty()) return Field.Value(null)
    return read(t)?.let { Field.Value(it) } ?: Field.Invalid
}

/** Null when a field is invalid or nothing is left to record. */
fun toSetEdit(reps: Field<Int>, weight: Field<Double>, seconds: Field<Int>): SetEdit? {
    if (reps !is Field.Value || weight !is Field.Value || seconds !is Field.Value) return null
    return SetEdit(reps.value, weight.value, seconds.value)
        .takeIf { it.reps != null || it.weightKg != null || it.durationSec != null }
}
