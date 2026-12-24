package app.liftlog.core

enum class ExerciseKind { WEIGHT_REPS, BODYWEIGHT, DURATION }

data class ExerciseDef(
    val id: Long,
    val name: String,
    val aliases: List<String> = emptyList(),
    val muscleGroup: String,
    val kind: ExerciseKind = ExerciseKind.WEIGHT_REPS,
)
