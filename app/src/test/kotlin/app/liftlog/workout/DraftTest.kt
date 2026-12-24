package app.liftlog.workout

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParseIssue
import app.liftlog.core.parse.ParsedExercise
import app.liftlog.core.parse.ParsedSet
import app.liftlog.core.parse.ParsedUtterance
import app.liftlog.core.parse.SetCorrection
import app.liftlog.data.SetEntity
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DraftTest {
    private val catalog = listOf(
        ExerciseDef(1, "Bench Press", listOf("bench"), "Chest"),
        ExerciseDef(2, "Squat", listOf("back squat"), "Legs"),
        ExerciseDef(3, "Plank", emptyList(), "Core", ExerciseKind.DURATION),
    )
    private fun logged(reps: Int?, kg: Double?, exercise: Long = 1, sec: Int? = null) =
        SetEntity(7, 1, exercise, reps, kg, sec, Instant.EPOCH)
    private fun voice(vararg ex: ParsedExercise) = draftFromUtterance(ParsedUtterance("said", ex.toList()), 5, null, catalog)

    @Test fun `complete entry can be saved as heard`() {
        val d = voice(ParsedExercise(1, "bench", List(3) { ParsedSet(10, 60.0) }))
        assertEquals(emptyList<String>(), d.missing(catalog))
        assertEquals(List(3) { ParsedSet(10, 60.0) }, d.exercises[0].sets.map { it.toParsed(ExerciseKind.WEIGHT_REPS) })
    }

    @Test fun `missing reps are flagged and block saving until entered`() {
        val d = voice(ParsedExercise(1, "bench", listOf(ParsedSet(weightKg = 60.0)), setOf(ParseIssue.MISSING_REPS)))
        val row = d.exercises[0].sets[0]
        assertEquals("Reps not heard", row.problem(ExerciseKind.WEIGHT_REPS, true))
        assertEquals(listOf("Add reps to Bench Press, set 1"), d.missing(catalog))
        assertEquals(emptyList<String>(), d.editSet(row.key) { it.with(SetField.Reps, "8") }.missing(catalog))
    }

    @Test fun `unknown exercise with no numbers gives an empty row to fill`() {
        val d = voice(ParsedExercise(null, "bent press", emptyList(), setOf(ParseIssue.UNKNOWN_EXERCISE)))
        assertEquals(listOf("Choose an exercise for \"bent press\"", "Add reps to bent press, set 1"), d.missing(catalog))
        val chosen = d.changeExercise(d.exercises[0].key, 1, listOf(logged(10, 60.0)))
        assertEquals("heard rows are never filled from history", "", chosen.exercises[0].sets[0].reps)
        assertEquals(emptyList<String>(), chosen.exercises[0].notes())
    }

    @Test fun `missing weight is a hint, not a blocker`() {
        val d = voice(ParsedExercise(1, "bench", listOf(ParsedSet(10))))
        assertEquals("Weight not heard", d.exercises[0].sets[0].hint(ExerciseKind.WEIGHT_REPS, true))
        assertTrue(d.missing(catalog).isEmpty())
    }

    @Test fun `timed exercise needs a time`() {
        val d = voice(ParsedExercise(3, "plank", listOf(ParsedSet(reps = 45))))
        assertEquals(listOf("Add time to Plank, set 1"), d.missing(catalog))
        val fixed = d.editSet(d.exercises[0].sets[0].key) { it.with(SetField.Seconds, "45") }
        assertEquals(ParsedSet(durationSec = 45), fixed.exercises[0].sets[0].toParsed(ExerciseKind.DURATION))
    }

    @Test fun `decimals accept point and comma`() {
        val row = DraftSet(1)
        assertEquals(62.5, row.with(SetField.Weight, "62,5").copy(reps = "1").toParsed(ExerciseKind.WEIGHT_REPS).weightKg!!, 0.0)
        assertEquals("62.", row.with(SetField.Weight, "62.").weight)
        assertEquals("62.55", row.with(SetField.Weight, "6x2.5.55").weight)
        assertEquals("Check the weight", row.copy(weight = ",", reps = "5").problem(ExerciseKind.WEIGHT_REPS, false))
        assertNull(row.copy(weight = "0").toParsed(ExerciseKind.WEIGHT_REPS).weightKg)
    }

    @Test fun `steppers start from empty and stop at the lowest value`() {
        val row = DraftSet(1)
        assertEquals("2.5", row.step(SetField.Weight, true).weight)
        assertEquals("", row.step(SetField.Reps, false).reps)
        assertEquals("1", row.copy(reps = "1").step(SetField.Reps, false).reps)
        assertEquals("65", row.copy(weight = "62,5").step(SetField.Weight, true).weight)
        assertEquals("0", row.copy(weight = "1").step(SetField.Weight, false).weight)
    }

    @Test fun `manual entry is filled from last time until changed`() {
        val last = listOf(logged(10, 60.0), logged(8, 60.0))
        val d = Draft().addExercise(1, last)
        assertTrue(d.exercises[0].prefilled)
        assertEquals(listOf("10", "8"), d.exercises[0].sets.map { it.reps })
        assertFalse(d.hasUnsavedWork())

        val key = d.exercises[0].key
        val swapped = d.changeExercise(key, 2, emptyList())
        assertFalse(swapped.exercises[0].prefilled)
        assertEquals(listOf(""), swapped.exercises[0].sets.map { it.reps })

        val typed = d.editSet(d.exercises[0].sets[0].key) { it.with(SetField.Reps, "12") }
        assertTrue(typed.hasUnsavedWork())
        assertEquals(listOf("12", "8"), typed.changeExercise(key, 2, emptyList()).exercises[0].sets.map { it.reps })
    }

    @Test fun `added set copies the one above with its own key`() {
        val d = Draft().addExercise(1, listOf(logged(10, 60.0)))
        val more = d.addSet(d.exercises[0].key)
        val sets = more.exercises[0].sets
        assertEquals(listOf("10", "10"), sets.map { it.reps })
        assertEquals(2, sets.map { it.key }.distinct().size)
        val none = sets.fold(more) { acc, s -> acc.removeSet(d.exercises[0].key, s.key) }
        assertEquals(listOf("Add a set to Bench Press"), none.missing(catalog))
    }

    @Test fun `correction replaces only what was said`() {
        val said = ParsedUtterance("last set was 8", correction = SetCorrection(ParsedSet(reps = 8)))
        val d = draftFromUtterance(said, 5, logged(10, 60.0), catalog)
        assertEquals(logged(8, 60.0), d.correction!!.applied())
        assertTrue(d.missing(catalog).isEmpty())
        assertTrue(d.hasUnsavedWork())
    }

    @Test fun `correction with nothing logged is reported`() {
        val said = ParsedUtterance("last set was 8", correction = SetCorrection(ParsedSet(reps = 8)))
        val d = draftFromUtterance(said, 5, null, catalog)
        assertTrue(d.isEmpty && d.nothingToCorrect)
        assertEquals(listOf("Add an exercise"), d.missing(catalog))
    }

    @Test fun `editing a logged set counts as unsaved only when changed`() {
        val d = draftForSet(logged(10, 60.0), catalog[0])
        assertTrue(d.isSetEdit)
        assertFalse(d.hasUnsavedWork())
        assertTrue(d.editSet(d.correction!!.row.key) { it.step(SetField.Reps, true) }.hasUnsavedWork())
    }

    @Test fun `manual entry after an unrecognised note leaves the note unaccepted`() {
        assertNull(voice().addExercise(1, emptyList()).noteId)
        assertEquals(5L, voice(ParsedExercise(1, "bench", listOf(ParsedSet(5)))).addExercise(2, emptyList()).noteId)
    }

    @Test fun `search matches names and aliases in any word order`() {
        assertEquals(mapOf("Chest" to listOf(catalog[0])), searchExercises(catalog, "press BENCH"))
        assertEquals(setOf("Legs"), searchExercises(catalog, "back sq").keys)
        assertEquals(listOf("Chest", "Core", "Legs"), searchExercises(catalog, "").keys.toList())
    }
}
