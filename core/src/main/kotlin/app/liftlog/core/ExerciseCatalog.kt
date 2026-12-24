package app.liftlog.core

/** Seeded into the database on first launch. Ids are permanent: never renumber, only append. */
object ExerciseCatalog {
    val defaults: List<ExerciseDef> = listOf(
        ExerciseDef(1, "Bench Press", listOf("bench", "flat bench"), "Chest"),
        ExerciseDef(2, "Squat", listOf("back squat", "squats"), "Legs"),
        ExerciseDef(3, "Deadlift", listOf("dead lift", "deadlifts"), "Back"),
        ExerciseDef(4, "Pull Up", listOf("pullups", "pull ups"), "Back", ExerciseKind.BODYWEIGHT),
        ExerciseDef(5, "Plank", listOf("planks"), "Core", ExerciseKind.DURATION),
    )
}
