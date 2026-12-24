package app.liftlog.workout

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParseIssue
import app.liftlog.core.parse.ParsedSet
import app.liftlog.core.parse.ParsedUtterance
import app.liftlog.data.SetEntity

/** Fields hold what was typed, so half-written numbers like "62." survive editing. */
data class DraftSet(val key: Int, val weight: String = "", val reps: String = "", val seconds: String = "")

data class DraftExercise(
    val key: Int,
    val exerciseId: Long?,
    val spokenName: String = "",
    val sets: List<DraftSet> = emptyList(),
    val issues: Set<ParseIssue> = emptySet(),
    val fromVoice: Boolean = false,
    /** Values were copied from the last time this exercise was done. */
    val prefilled: Boolean = false,
    val touched: Boolean = false,
)

/** A change to a set that is already logged, from a spoken correction or a tap on the set. */
data class DraftCorrection(
    val target: SetEntity,
    val exerciseName: String,
    val kind: ExerciseKind,
    val row: DraftSet,
)

/** Everything on the entry sheet. Nothing here is logged until the user saves. */
data class Draft(
    val exercises: List<DraftExercise> = emptyList(),
    val correction: DraftCorrection? = null,
    val transcript: String? = null,
    val noteId: Long? = null,
    /** The speaker asked to change the last set, but there is none. */
    val nothingToCorrect: Boolean = false,
    val nextKey: Int = 1,
) {
    val isEmpty get() = exercises.isEmpty() && correction == null
    val isSetEdit get() = correction != null && transcript == null
}

enum class SetField { Weight, Reps, Seconds }

fun DraftSet.get(field: SetField) = when (field) {
    SetField.Weight -> weight
    SetField.Reps -> reps
    SetField.Seconds -> seconds
}

fun DraftSet.with(field: SetField, input: String) = when (field) {
    SetField.Weight -> copy(weight = cleanDecimal(input))
    SetField.Reps -> copy(reps = cleanInteger(input, 3))
    SetField.Seconds -> copy(seconds = cleanInteger(input, 5))
}

fun DraftSet.step(field: SetField, up: Boolean): DraftSet {
    val size = when (field) {
        SetField.Weight -> 2.5
        SetField.Reps -> 1.0
        SetField.Seconds -> 5.0
    }
    val now = parseDecimal(get(field))
    if (now == null && !up) return this
    val lowest = if (field == SetField.Weight) 0.0 else 1.0
    val next = ((now ?: 0.0) + if (up) size else -size).coerceAtLeast(lowest)
    return with(field, formatKg(next))
}

/** Keyboards offer "." or "," depending on locale, so both count as the decimal point. */
fun parseDecimal(text: String): Double? = text.replace(',', '.').toDoubleOrNull()

private fun cleanInteger(input: String, length: Int) = input.filter { it in '0'..'9' }.take(length)

private fun cleanDecimal(input: String): String {
    val allowed = input.filter { it in '0'..'9' || it == '.' || it == ',' }
    val point = allowed.indexOfFirst { it == '.' || it == ',' }
    if (point < 0) return allowed.take(4)
    return allowed.take(point).take(4) + allowed[point] + allowed.drop(point + 1).filter { it.isDigit() }.take(2)
}

private fun ParsedSet.toDraft(key: Int) = DraftSet(
    key,
    weight = weightKg?.let(::formatKg).orEmpty(),
    reps = reps?.toString().orEmpty(),
    seconds = durationSec?.toString().orEmpty(),
)

fun DraftSet.toParsed(kind: ExerciseKind) = ParsedSet(
    reps = if (kind == ExerciseKind.DURATION) null else reps.toIntOrNull(),
    // Zero added weight and no weight are the same thing.
    weightKg = parseDecimal(weight)?.takeIf { it > 0 },
    durationSec = if (kind == ExerciseKind.DURATION) seconds.toIntOrNull() else null,
)

// Building drafts

fun draftFromUtterance(
    utterance: ParsedUtterance,
    noteId: Long?,
    lastSet: SetEntity?,
    catalog: List<ExerciseDef>,
): Draft {
    var key = 1
    val exercises = utterance.exercises.map { parsed ->
        DraftExercise(
            key = key++,
            exerciseId = parsed.exerciseId?.takeIf { id -> catalog.any { it.id == id } },
            spokenName = parsed.spokenName,
            // An empty row gives the user somewhere to type what was not heard.
            sets = parsed.sets.ifEmpty { listOf(ParsedSet()) }.map { it.toDraft(key++) },
            issues = parsed.issues,
            fromVoice = true,
        )
    }
    val change = utterance.correction?.change
    val def = lastSet?.let { set -> catalog.find { it.id == set.exerciseId } }
    val correction = if (change != null && lastSet != null && def != null) {
        val merged = ParsedSet(
            reps = change.reps ?: lastSet.reps,
            weightKg = change.weightKg ?: lastSet.weightKg,
            durationSec = change.durationSec ?: lastSet.durationSec,
        )
        DraftCorrection(lastSet, def.name, def.kind, merged.toDraft(key++))
    } else null
    return Draft(
        exercises, correction, utterance.transcript, noteId,
        nothingToCorrect = change != null && correction == null, nextKey = key,
    )
}

fun draftForSet(set: SetEntity, def: ExerciseDef) =
    Draft(correction = DraftCorrection(set, def.name, def.kind, set.values.toDraft(1)), nextKey = 2)

// Editing drafts

private fun Draft.editExercise(key: Int, change: (DraftExercise) -> DraftExercise) =
    copy(exercises = exercises.map { if (it.key == key) change(it) else it })

private fun Draft.fill(ex: DraftExercise, last: List<SetEntity>): Draft {
    var key = nextKey
    val rows = last.map { it.values }.ifEmpty { listOf(ParsedSet()) }.map { it.toDraft(key++) }
    val filled = ex.copy(sets = rows, prefilled = last.isNotEmpty())
    val list = if (exercises.any { it.key == ex.key }) exercises.map { if (it.key == ex.key) filled else it } else exercises + filled
    return copy(exercises = list, nextKey = key)
}

/** Adds an exercise by hand, starting from [last], the previous performance. */
fun Draft.addExercise(id: Long, last: List<SetEntity>): Draft {
    // Entered by hand because the note gave nothing usable: the note stays unaccepted for later re-parsing.
    val base = if (isEmpty) copy(noteId = null, nothingToCorrect = false) else this
    return base.copy(nextKey = nextKey + 1).fill(DraftExercise(nextKey, id), last)
}

/** Heard or typed numbers are kept; only an untouched prefill is swapped for the new exercise's own. */
fun Draft.changeExercise(key: Int, id: Long, last: List<SetEntity>): Draft {
    val ex = exercises.find { it.key == key } ?: return this
    val changed = ex.copy(exerciseId = id, issues = ex.issues - ParseIssue.UNKNOWN_EXERCISE - ParseIssue.FUZZY_MATCH)
    if (ex.exerciseId == id) return editExercise(key) { changed }
    return if (ex.fromVoice || ex.touched) editExercise(key) { changed.copy(prefilled = false) } else fill(changed, last)
}

fun Draft.removeExercise(key: Int) = copy(exercises = exercises.filterNot { it.key == key })

fun Draft.addSet(exerciseKey: Int) = editExercise(exerciseKey) { ex ->
    val row = ex.sets.lastOrNull()?.copy(key = nextKey) ?: DraftSet(nextKey)
    ex.copy(sets = ex.sets + row, issues = ex.issues - ParseIssue.MISSING_SETS, touched = true)
}.copy(nextKey = nextKey + 1)

fun Draft.removeSet(exerciseKey: Int, setKey: Int) = editExercise(exerciseKey) { ex ->
    ex.copy(sets = ex.sets.filterNot { it.key == setKey }, issues = ex.issues - ParseIssue.MISSING_SETS, touched = true)
}

/** Keys are unique across the draft, so this also reaches the correction row. */
fun Draft.editSet(setKey: Int, change: (DraftSet) -> DraftSet) = copy(
    exercises = exercises.map { ex ->
        if (ex.sets.none { it.key == setKey }) ex
        else ex.copy(
            sets = ex.sets.map { if (it.key == setKey) change(it) else it },
            issues = ex.issues - ParseIssue.AMBIGUOUS_NUMBERS,
            touched = true,
        )
    },
    correction = correction?.let { if (it.row.key == setKey) it.copy(row = change(it.row)) else it },
)

// Checking drafts

/** With no exercise chosen yet, the heard numbers decide which fields to show. */
fun DraftExercise.kind(def: ExerciseDef?): ExerciseKind = def?.kind
    ?: if (sets.any { it.seconds.isNotEmpty() } && sets.all { it.reps.isEmpty() }) ExerciseKind.DURATION else ExerciseKind.WEIGHT_REPS

private fun DraftSet.lacksAmount(kind: ExerciseKind) =
    ((if (kind == ExerciseKind.DURATION) seconds else reps).toIntOrNull() ?: 0) < 1

private val DraftSet.badWeight get() = weight.isNotEmpty() && parseDecimal(weight) == null

/** What stops this row from being saved, in words; null when it is fine. */
fun DraftSet.problem(kind: ExerciseKind, fromVoice: Boolean): String? = when {
    lacksAmount(kind) && kind == ExerciseKind.DURATION -> if (fromVoice && seconds.isEmpty()) "Time not heard" else "Enter the time"
    lacksAmount(kind) -> if (fromVoice && reps.isEmpty()) "Reps not heard" else "Enter the reps"
    badWeight -> "Check the weight"
    else -> null
}

/** Worth a look, but does not block saving. */
fun DraftSet.hint(kind: ExerciseKind, fromVoice: Boolean): String? = when {
    kind == ExerciseKind.DURATION && reps.isNotEmpty() -> "Heard $reps reps, but this exercise is logged by time"
    kind != ExerciseKind.DURATION && seconds.isNotEmpty() -> "Heard $seconds seconds, but this exercise is logged by reps"
    fromVoice && kind == ExerciseKind.WEIGHT_REPS && weight.isEmpty() -> "Weight not heard"
    else -> null
}

fun DraftExercise.notes(): List<String> = buildList {
    if (exerciseId == null) add(if (spokenName.isBlank()) "Exercise not heard" else "Heard \"$spokenName\", which isn't in your exercises")
    else if (ParseIssue.FUZZY_MATCH in issues) add("Heard \"$spokenName\". Check this is the right exercise")
    if (ParseIssue.AMBIGUOUS_NUMBERS in issues) add("Numbers were unclear. Check them")
    if (ParseIssue.MISSING_SETS in issues) add("Number of sets not heard")
}

/** Everything still needed before saving, in screen order. Empty means it can be saved. */
fun Draft.missing(catalog: List<ExerciseDef>): List<String> = buildList {
    correction?.let { c ->
        if (c.row.lacksAmount(c.kind)) add(if (c.kind == ExerciseKind.DURATION) "Add the time" else "Add the reps")
        if (c.row.badWeight) add("Check the weight")
    }
    exercises.forEach { ex ->
        val def = catalog.find { it.id == ex.exerciseId }
        if (def == null) add(if (ex.spokenName.isBlank()) "Choose an exercise" else "Choose an exercise for \"${ex.spokenName}\"")
        val name = def?.name ?: ex.spokenName.ifBlank { "the exercise" }
        val kind = ex.kind(def)
        if (ex.sets.isEmpty()) add("Add a set to $name")
        ex.sets.forEachIndexed { i, set ->
            if (set.lacksAmount(kind)) add("Add ${if (kind == ExerciseKind.DURATION) "time" else "reps"} to $name, set ${i + 1}")
            if (set.badWeight) add("Check the weight of $name, set ${i + 1}")
        }
    }
    if (this@missing.isEmpty) add("Add an exercise")
}

/** True when closing the sheet would throw away something the user said or typed. */
fun Draft.hasUnsavedWork(): Boolean =
    exercises.size > 1 || exercises.any { it.fromVoice || it.touched } ||
        correction?.let { transcript != null || it.row.toParsed(it.kind) != draftForRow(it).toParsed(it.kind) } == true

private fun draftForRow(c: DraftCorrection) = c.target.values.toDraft(c.row.key)

fun DraftCorrection.applied(): SetEntity {
    val v = row.toParsed(kind)
    return target.copy(reps = v.reps, weightKg = v.weightKg, durationSec = v.durationSec)
}

// Picker

/** Every typed word must appear in the name or an alias, so "press bench" still finds Bench Press. */
fun searchExercises(catalog: List<ExerciseDef>, query: String): Map<String, List<ExerciseDef>> {
    val words = query.lowercase().split(' ', '-').filter { it.isNotBlank() }
    return catalog
        .filter { e -> (e.aliases + e.name).map { it.lowercase() }.any { name -> words.all { it in name } } }
        .sortedWith(compareBy({ it.muscleGroup }, { it.name }))
        .groupBy { it.muscleGroup }
}

fun findByName(catalog: List<ExerciseDef>, name: String) = catalog.find { it.name.equals(name.trim(), ignoreCase = true) }
