package app.liftlog.core.parse

import app.liftlog.core.ExerciseDef

class WorkoutParser(private val exercises: List<ExerciseDef>) {
    /** [contextExerciseId] is the last logged exercise, used when the speaker gives numbers only. */
    fun parse(transcript: String, contextExerciseId: Long? = null): ParsedUtterance =
        ParsedUtterance(transcript)
}
