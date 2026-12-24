package app.liftlog.core.parse

/** Null means the speaker did not say it. Never fill in a guess. */
data class ParsedSet(
    val reps: Int? = null,
    val weightKg: Double? = null,
    val durationSec: Int? = null,
)

enum class ParseIssue { UNKNOWN_EXERCISE, MISSING_REPS, MISSING_SETS, AMBIGUOUS_NUMBERS, FUZZY_MATCH }

data class ParsedExercise(
    /** Null when nothing in the catalog matched well enough. */
    val exerciseId: Long?,
    val spokenName: String,
    /** One element per performed set; "3 sets of 10" gives three equal elements. */
    val sets: List<ParsedSet>,
    val issues: Set<ParseIssue> = emptySet(),
)

/** "last set was 8 reps": non-null fields replace the most recently logged set's values. */
data class SetCorrection(val change: ParsedSet)

data class ParsedUtterance(
    val transcript: String,
    val exercises: List<ParsedExercise> = emptyList(),
    val correction: SetCorrection? = null,
) {
    val isEmpty get() = exercises.isEmpty() && correction == null
}
