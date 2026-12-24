package app.liftlog.core.parse

import app.liftlog.core.ExerciseCatalog
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParseIssue.*
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WorkoutParserTest {
    private val parser = WorkoutParser(ExerciseCatalog.defaults)
    private val bench = id("Bench Press")

    private fun id(name: String) = ExerciseCatalog.defaults.single { it.name == name }.id

    private class Ex(val name: String?, val spoken: String?, val sets: List<ParsedSet>, val issues: Set<ParseIssue>)
    private class Case(val said: String, val context: String?, val correction: ParsedSet?, val exercises: List<Ex>)

    private fun s(reps: Int?, kg: Double? = null, sec: Int? = null) = ParsedSet(reps, kg, sec)
    private fun t(sec: Int?) = ParsedSet(durationSec = sec)
    private operator fun Int.times(set: ParsedSet) = List(this) { set }
    private fun ex(name: String, sets: List<ParsedSet>, vararg issues: ParseIssue) = Ex(name, null, sets, issues.toSet())
    private fun unknown(spoken: String, sets: List<ParsedSet>, vararg issues: ParseIssue) =
        Ex(null, spoken, sets, issues.toSet() + UNKNOWN_EXERCISE)
    private fun says(said: String, vararg e: Ex, context: String? = null) = Case(said, context, null, e.toList())
    private fun fixes(said: String, change: ParsedSet, context: String? = "Bench Press") = Case(said, context, change, emptyList())

    private fun check(vararg cases: Case) {
        val failures = cases.mapNotNull { c ->
            val got = parser.parse(c.said, c.context?.let(::id))
            val want = ParsedUtterance(
                c.said,
                c.exercises.mapIndexed { i, e ->
                    ParsedExercise(e.name?.let(::id), e.spoken ?: got.exercises.getOrNull(i)?.spokenName.orEmpty(), e.sets, e.issues)
                },
                c.correction?.let(::SetCorrection),
            )
            if (got == want) null else "\n\"${c.said}\"\n  want ${want.exercises} ${want.correction}\n  got  ${got.exercises} ${got.correction}"
        }
        assertTrue("${failures.size} of ${cases.size} failed" + failures.joinToString(""), failures.isEmpty())
    }

    @Test fun setsRepsAndWeight() = check(
        says("bench press weight 60 reps 10 sets 3", ex("Bench Press", 3 * s(10, 60.0))),
        says("in the first exercise I did bench press with 3 sets each 10 reps and 60 kilos weight", ex("Bench Press", 3 * s(10, 60.0))),
        says("incline dumbbell press 22.5s for 3 sets of 10", ex("Incline Dumbbell Bench Press", 3 * s(10, 22.5))),
        says("Bench press. 3 sets of 10. 60 kilos.", ex("Bench Press", 3 * s(10, 60.0))),
        says("bench press 3 sets of 10 at 60 kilos", ex("Bench Press", 3 * s(10, 60.0))),
        says("bench press for 3 reps two sets", ex("Bench Press", 2 * s(3))),
        says("Bench press 3x10", ex("Bench Press", 3 * s(10))),
        says("squats 5 by 5 at 100", ex("Squat", 5 * s(5, 100.0))),
        says("squat 3 x 10 60kg", ex("Squat", 3 * s(10, 60.0))),
        says("overhead press three sets of eight at forty two point five", ex("Overhead Press", 3 * s(8, 42.5))),
        says("lateral raises 4 sets of 15 with twelve and a half kilos", ex("Lateral Raise", 4 * s(15, 12.5))),
        says("deadlift one hundred and forty kilos for five", ex("Deadlift", 1 * s(5, 140.0))),
        says("deadlift one eighty for three", ex("Deadlift", 1 * s(3, 180.0))),
        says("squats at a hundred kilos 5 sets of 3", ex("Squat", 5 * s(3, 100.0))),
        says("bench 135 pounds for 10", ex("Bench Press", 1 * s(10, 61.23))),
        says("bench press 225 lbs 3 sets 5 reps", ex("Bench Press", 3 * s(5, 102.06))),
        says("leg press 10 reps at 200 kg for 4 sets", ex("Leg Press", 4 * s(10, 200.0))),
        says("I did 3 sets of 12 on the leg extension at 45 kilos", ex("Leg Extension", 3 * s(12, 45.0))),
        says("hip thrusts 100 kilos 3 sets 12 reps each", ex("Hip Thrust", 3 * s(12, 100.0))),
        says("bench 100 x 5", ex("Bench Press", 1 * s(5, 100.0))),
        says("bench press 3 by 10 by 60", ex("Bench Press", 3 * s(10, 60.0))),
        says("incline bench press 22.5 kilos ten reps", ex("Incline Bench Press", 1 * s(10, 22.5))),
        says("cable rows 3 times 12 at 50", ex("Seated Cable Row", 3 * s(12, 50.0))),
        says("a couple of sets of 8 on hammer curls with 14 kilos", ex("Hammer Curl", 2 * s(8, 14.0))),
    )

    @Test fun differentSets() = check(
        says("squat 1 top set of 3 at 140 and 3 back off sets of 5 at 110", ex("Squat", listOf(s(3, 140.0)) + 3 * s(5, 110.0))),
        says("bench press three sets first one 10 reps second one 9 reps third one 8 reps all at 60", ex("Bench Press", listOf(s(10, 60.0), s(9, 60.0), s(8, 60.0)))),
        says("bench press 3 sets of 10 at 60 kilos and one drop set at 40 for 15", ex("Bench Press", 3 * s(10, 60.0) + s(15, 40.0))),
        says("bench press sets of 10, 8 and 6 at 60", ex("Bench Press", listOf(s(10, 60.0), s(8, 60.0), s(6, 60.0)))),
        says("bench press 60 kilos for 10, 70 for 8, 80 for 6", ex("Bench Press", listOf(s(10, 60.0), s(8, 70.0), s(6, 80.0)))),
        says("squats 10 reps at 60 then 8 reps at 70", ex("Squat", listOf(s(10, 60.0), s(8, 70.0)))),
        says("bench 10 at 60 8 at 70 and 6 at 80", ex("Bench Press", listOf(s(10, 60.0), s(8, 70.0), s(6, 80.0)))),
        says("deadlift 3 sets of 5 at 100 and one set of 3 at 120", ex("Deadlift", 3 * s(5, 100.0) + s(3, 120.0))),
        says("bench press 3 sets of 10 at 60 70 and 80 kilos", ex("Bench Press", listOf(s(10, 60.0), s(10, 70.0), s(10, 80.0)))),
        says("first set 60 kilos for 10 second set 70 kilos for 8 third set 80 for 5", ex("Bench Press", listOf(s(10, 60.0), s(8, 70.0), s(5, 80.0))), context = "Bench Press"),
        says("squats set one 10 reps at 60 set two 8 reps at 80", ex("Squat", listOf(s(10, 60.0), s(8, 80.0)))),
        says("bench press 60 kilos for 10 8 and 6", ex("Bench Press", listOf(s(10, 60.0), s(8, 60.0), s(6, 60.0)))),
        says("pull ups 10 8 and 6", ex("Pull Up", listOf(s(10), s(8), s(6)))),
        says("squats 80 kilos for 8 then dropped down to 60 for 12", ex("Squat", listOf(s(8, 80.0), s(12, 60.0)))),
        says("bench press 3 sets of 10 at 60 then another set of 8 at the same weight", ex("Bench Press", 3 * s(10, 60.0) + s(8, 60.0))),
        says("bench press 3 sets of 10 at 60 then another set of 8", ex("Bench Press", 3 * s(10, 60.0) + s(8, 60.0), AMBIGUOUS_NUMBERS)),
    )

    @Test fun severalExercises() = check(
        says("skipped bench did squats 3 sets of 5 at 100", ex("Squat", 3 * s(5, 100.0))),
        says("no bench today just squats 3 sets of 5 at 100", ex("Squat", 3 * s(5, 100.0))),
        says("the bench was taken so I did push ups 3 sets of 20", ex("Push Up", 3 * s(20))),
        says("10 reps of bench press at 60 and 8 reps of squats at 100", ex("Bench Press", 1 * s(10, 60.0)), ex("Squat", 1 * s(8, 100.0))),
        says(
            "bench press 3 sets of 10 at 60 kilos then squats 5 by 5 at 100 kilos and pull ups 3 sets of 8",
            ex("Bench Press", 3 * s(10, 60.0)), ex("Squat", 5 * s(5, 100.0)), ex("Pull Up", 3 * s(8)),
        ),
        says("20 push ups 15 dips and 10 pull ups", ex("Push Up", 1 * s(20)), ex("Dip", 1 * s(15)), ex("Pull Up", 1 * s(10))),
        says("3 sets of bench press 10 reps at 60 then 3 sets of squats 5 reps at 100", ex("Bench Press", 3 * s(10, 60.0)), ex("Squat", 3 * s(5, 100.0))),
        says("bench press 3 sets of 10 at 60 and 20 push ups", ex("Bench Press", 3 * s(10, 60.0)), ex("Push Up", 1 * s(20))),
        says("lat pull down 3 by 12 at 55 bicep curls 3 by 10 at 12", ex("Lat Pulldown", 3 * s(12, 55.0)), ex("Dumbbell Curl", 3 * s(10, 12.0))),
        says("another set of 8 at 70 then squats 5 by 5 at 100", ex("Bench Press", 1 * s(8, 70.0)), ex("Squat", 5 * s(5, 100.0)), context = "Bench Press"),
        says("clean and jerk 5 sets of 2 at 80 and plank for a minute", ex("Clean and Jerk", 5 * s(2, 80.0)), ex("Plank", 1 * t(60))),
        says("bench 3 sets of 10 skipped squats and did deadlifts 1 set of 5 at 140", ex("Bench Press", 3 * s(10)), ex("Deadlift", 1 * s(5, 140.0))),
    )

    @Test fun numbersOnly() = check(
        says("another set of 8 at 70", ex("Bench Press", 1 * s(8, 70.0)), context = "Bench Press"),
        says("3 sets of 10 at 60 kilos", ex("Squat", 3 * s(10, 60.0)), context = "Squat"),
        says("two more sets of 8", ex("Pull Up", 2 * s(8)), context = "Pull Up"),
        says("um 12 reps", ex("Dip", 1 * s(12)), context = "Dip"),
        says("45 seconds", ex("Plank", 1 * t(45)), context = "Plank"),
        says("8 at 70", ex("Bench Press", 1 * s(8, 70.0)), context = "Bench Press"),
        says("another one at 70 for 6", ex("Bench Press", 1 * s(6, 70.0)), context = "Bench Press"),
        says("10 reps at 60", unknown("", 1 * s(10, 60.0))),
    )

    @Test fun durations() = check(
        says("plank for one minute thirty", ex("Plank", 1 * t(90))),
        says("plank 3 sets of 45 seconds", ex("Plank", 3 * t(45))),
        says("side plank 30 seconds each side", ex("Side Plank", 1 * t(30))),
        says("planks 3 x 1 minute", ex("Plank", 3 * t(60))),
        says("plank for a minute and a half", ex("Plank", 1 * t(90))),
        says("plank 1:30", ex("Plank", 1 * t(90))),
        says("plank one minute and 15 seconds then 45 seconds", ex("Plank", listOf(t(75), t(45)))),
        says("plank for one thirty", ex("Plank", 1 * t(90))),
        says("ran 5 k in 25 minutes", ex("Running", 1 * t(1500))),
        says("treadmill for half an hour", ex("Running", 1 * t(1800))),
        says("plank 60 50 and 40 seconds", ex("Plank", listOf(t(60), t(50), t(40)))),
        says("plank 3 sets of 45", ex("Plank", 3 * t(45), AMBIGUOUS_NUMBERS)),
        says("three planks of one minute", ex("Plank", 3 * t(60))),
        says("wall sit for 60 seconds", ex("Wall Sit", 1 * t(60))),
        says("couch stretch 45 seconds", unknown("couch stretch", 1 * t(45))),
        says("farmers walks 40 meters with 32 kilos in each hand 3 sets", ex("Farmer's Walk", 3 * s(null, 32.0))),
        says("bench press 3 sets of 10 at 60 with 90 seconds rest", ex("Bench Press", 3 * s(10, 60.0))),
        says("squats 5 by 5 at 100 rested 2 minutes between sets", ex("Squat", 5 * s(5, 100.0))),
    )

    @Test fun recognizerErrors() = check(
        says("dead lift too sets of five at 120", ex("Deadlift", 2 * s(5, 120.0))),
        says("dead lift for sets of five at 120", ex("Deadlift", 4 * s(5, 120.0))),
        says("bench breast 3 sets of 10 raps at sixty kilos", ex("Bench Press", 3 * s(10, 60.0), FUZZY_MATCH)),
        says("squats for sets for reps at 100", ex("Squat", 4 * s(4, 100.0))),
        says("deadlift 140 kilos for for reps", ex("Deadlift", 1 * s(4, 140.0))),
        says("deadlift 140 kilos for to", ex("Deadlift", 1 * s(2, 140.0))),
        says("bench press 3 sets of ate at 60", ex("Bench Press", 3 * s(8, 60.0))),
        says("squads 3 sets of 10 at 80", ex("Squat", 3 * s(10, 80.0), FUZZY_MATCH)),
        says("romainian deadlifts 3 sets of 8 at 80", ex("Romanian Deadlift", 3 * s(8, 80.0), FUZZY_MATCH)),
        says("late pull downs 3 sets of 12 at 50", ex("Lat Pulldown", 3 * s(12, 50.0), FUZZY_MATCH)),
        says("barbell rose 3 sets of 8 at 70", ex("Barbell Row", 3 * s(8, 70.0), FUZZY_MATCH)),
        says("bulgarian split squads 3 sets of 10 each leg with 16 kilos", ex("Bulgarian Split Squat", 3 * s(10, 16.0), FUZZY_MATCH)),
        says("cable crossovers 3 × 15 at 15 kg", ex("Cable Fly", 3 * s(15, 15.0))),
        says("bench £135 for 8", ex("Bench Press", 1 * s(8, 61.23))),
    )

    @Test fun fillerAndSides() = check(
        says("okay so I did um bench press uh 3 sets of 10 at 60 kilos", ex("Bench Press", 3 * s(10, 60.0))),
        says("I just finished 4 sets of 8 pull-ups", ex("Pull Up", 4 * s(8))),
        says("alright that was 3 sets of 12 lunges with 20 kilos per hand", ex("Lunge", 3 * s(12, 20.0))),
        says("one arm dumbbell rows 10 reps each side at 30 kilos", ex("Dumbbell Row", 1 * s(10, 30.0))),
        says("bench press felt really good today 3 sets of 5 at 90", ex("Bench Press", 3 * s(5, 90.0))),
        says("pull ups body weight 3 sets of 8", ex("Pull Up", 3 * s(8))),
        says("pull ups with 10 kilos added 5 reps", ex("Pull Up", 1 * s(5, 10.0))),
        says("bench press 5 reps at 100 rpe 8", ex("Bench Press", 1 * s(5, 100.0))),
        says("bench press 20 kilos each side for 10 reps", ex("Bench Press", 1 * s(10, 20.0), AMBIGUOUS_NUMBERS)),
        says("bench press 3 sets of 10 with 20 kilo dumbbells", ex("Dumbbell Bench Press", 3 * s(10, 20.0))),
        says("curls with dumbbells 3 sets of 10 at 12 kilos", ex("Dumbbell Curl", 3 * s(10, 12.0))),
    )

    @Test fun corrections() = check(
        fixes("last set was 8 reps", s(8)),
        fixes("actually make that 65 kilos", s(null, 65.0)),
        fixes("the last set was 8 reps at 70 kilos", s(8, 70.0)),
        fixes("sorry that was 9 reps not 10", s(9)),
        fixes("change the last set to 12 reps", s(12)),
        fixes("make it 62.5", s(null, 62.5)),
        fixes("no wait 6 reps", s(6)),
        fixes("the last set of bench press was 7 reps", s(7)),
        fixes("last set should have been 100 pounds", s(null, 45.36)),
        fixes("last one was 6", s(6)),
        fixes("wrong it was 8 reps", s(8)),
        says("bench press 3 sets of 10 at 16 I mean 60", ex("Bench Press", 3 * s(10, 60.0))),
        fixes("set the last set to 10 reps", s(10)),
        fixes("change the reps to 25", s(25)),
        fixes("not 60 it was 65 kilos", s(null, 65.0)),
        says("that was 10 reps at 60", ex("Bench Press", 1 * s(10, 60.0)), context = "Bench Press"),
        says("actually that was incline bench press", context = "Bench Press"),
        says("bench press 3 sets of 10 at 60 last set 8 reps", ex("Bench Press", 2 * s(10, 60.0) + s(8, 60.0))),
        says("bench 60 for 10 sorry 12 then 70 for 8", ex("Bench Press", listOf(s(12, 60.0), s(8, 70.0)))),
        fixes("actually it was 50 seconds", t(50), context = "Plank"),
        fixes("I only got 7 on the last set", s(7)),
        fixes("last set was for reps", s(4)),
        says("bench press 3 sets of 10 at 60 actually make that 65", ex("Bench Press", 3 * s(10, 65.0))),
        says("bench press 3 sets of 10 at 60 but the last set was 8 reps", ex("Bench Press", 2 * s(10, 60.0) + s(8, 60.0))),
        says("bench press 3 sets of 10 at 60 but only got 7 on the last set", ex("Bench Press", 2 * s(10, 60.0) + s(7, 60.0))),
        says("squats 3 sets no sorry 4 sets of 10 at 80", ex("Squat", 4 * s(10, 80.0))),
        says("actually I did squats 3 sets of 10 at 80", ex("Squat", 3 * s(10, 80.0)), context = "Bench Press"),
    )

    @Test fun variantsAndUnknown() = check(
        says("french press 3 sets of 10 at 20", ex("Skull Crusher", 3 * s(10, 20.0))),
        says("one arm lat pulldown 3 sets of 10 at 20", unknown("one arm lat pulldown", 3 * s(10, 20.0))),
        says("machine bench press 3 sets of 10", unknown("machine bench press", 3 * s(10))),
        says("incline dumbbell bench press 3 sets of 10 at 24", ex("Incline Dumbbell Bench Press", 3 * s(10, 24.0))),
        says("incline dumbbell press 3 sets of 10", ex("Incline Dumbbell Bench Press", 3 * s(10))),
        says("zercher squats 3 sets of 5 at 80", unknown("zercher squats", 3 * s(5, 80.0))),
        says("reverse grip bench press 3 sets of 8 at 50", unknown("reverse grip bench press", 3 * s(8, 50.0))),
        says("belt squat 3 sets of 10 at 60", unknown("belt squat", 3 * s(10, 60.0))),
        says("Zottman 3 sets of 10 at 10 kilos", unknown("Zottman", 3 * s(10, 10.0))),
        says("deficit deadlifts 5 reps at 100 then bench 5 reps at 80", unknown("deficit deadlifts", 1 * s(5, 100.0)), ex("Bench Press", 1 * s(5, 80.0))),
        says("squat jumps 3 sets of 10", unknown("squat jumps", 3 * s(10))),
        says("bench press with chains 3 sets of 3 at 90", unknown("bench press chains", 3 * s(3, 90.0))),
        says("bench press with my friend Dave 3 sets of 5 at 80", ex("Bench Press", 3 * s(5, 80.0))),
        says("good mornings 3 sets of 10 at 40", ex("Good Morning", 3 * s(10, 40.0))),
    )

    @Test fun missingAndAmbiguous() = check(
        says("bench press at 60 kilos", ex("Bench Press", 1 * s(null, 60.0), MISSING_REPS, MISSING_SETS)),
        says("bench press", ex("Bench Press", 1 * s(null), MISSING_REPS, MISSING_SETS)),
        says("bench press 3 sets at 60", ex("Bench Press", 3 * s(null, 60.0), MISSING_REPS)),
        says("bench press sets of 10 at 60", ex("Bench Press", 1 * s(10, 60.0), MISSING_SETS)),
        says("a few sets of 10 on squats", ex("Squat", 1 * s(10), MISSING_SETS)),
        says("plank", ex("Plank", 1 * t(null), MISSING_SETS)),
        says("bench press 60 kilos 8 to 10 reps", ex("Bench Press", 1 * s(null, 60.0), MISSING_REPS, AMBIGUOUS_NUMBERS)),
        says("bench press 60 kilos for reps", ex("Bench Press", 1 * s(null, 60.0), MISSING_REPS, MISSING_SETS, AMBIGUOUS_NUMBERS)),
        says("bench press 3 10 60", ex("Bench Press", 3 * s(10, 60.0), AMBIGUOUS_NUMBERS)),
        says("bench press 80", ex("Bench Press", 1 * s(null, 80.0), MISSING_REPS, MISSING_SETS, AMBIGUOUS_NUMBERS)),
        says("bench press 12 x 3", ex("Bench Press", 12 * s(3), AMBIGUOUS_NUMBERS)),
        says("push ups to failure", ex("Push Up", 1 * s(null), MISSING_REPS, MISSING_SETS)),
        says("bench press two plates for 5", ex("Bench Press", 1 * s(5), AMBIGUOUS_NUMBERS)),
        says("bench press 1000000 sets of 10", ex("Bench Press", 1 * s(10), MISSING_SETS, AMBIGUOUS_NUMBERS)),
    )

    @Test fun numbersInsideNamesAndNumbers() = check(
        says("bench press two twenty kilo dumbbells 10 reps", ex("Dumbbell Bench Press", 1 * s(10, 20.0))),
        says("bench press one set of twelve at fifty one set of ten at sixty and one set of eight at seventy",
            ex("Bench Press", listOf(s(12, 50.0), s(10, 60.0), s(8, 70.0)))),
        says("lateral raises 7 1/2 kilos 10 reps", ex("Lateral Raise", 1 * s(10, 7.5))),
        says("bench press 100 for a single", ex("Bench Press", 1 * s(1, 100.0))),
        says("45 degree back extensions 3 sets of 15", ex("Back Extension", 3 * s(15))),
        says("forty five degree leg press 3 sets of 10 at 120", ex("Leg Press", 3 * s(10, 120.0))),
        says("twenty one arm rows at 25 kilos", ex("Dumbbell Row", 1 * s(20, 25.0))),
        says("3 sets of 10 1 arm rows at 22.5", ex("Dumbbell Row", 3 * s(10, 22.5))),
        says("bench press five at a hundred and five at one ten", ex("Bench Press", listOf(s(5, 100.0), s(5, 110.0)))),
        says("deadlift 1 set of 1 at 200", ex("Deadlift", 1 * s(1, 200.0))),
        says("squats four sets of four for 140 kilos", ex("Squat", 4 * s(4, 140.0))),
        says("bench press ten eight and six reps at sixty two point five", ex("Bench Press", listOf(s(10, 62.5), s(8, 62.5), s(6, 62.5)))),
        says("two sets of twenty two crunches", ex("Crunch", 2 * s(22))),
        says("squats to two sets of ten at one oh five", ex("Squat", 2 * s(10, 105.0))),
    )

    @Test fun irrelevantSpeechIsEmpty() {
        listOf(
            "", "   ", "um", "okay", "good morning", "what's the weather like today", "call me at 5", "hello there how are you",
            "can you pass me the water", "I need to buy 3 kilos of potatoes", "how many sets should I do", "wait 5 minutes",
            "my dog is 3 years old and weighs 20 kilos", "I ate 3 eggs", "let's go for a run tomorrow", "didn't do squats", "I ran out of water", "???", "12",
        ).forEach { said -> assertTrue("$said -> ${parser.parse(said)}", parser.parse(said).isEmpty) }
        listOf("call me at 5", "I need to buy 3 kilos of potatoes", "thanks mate").forEach { said ->
            assertTrue("$said -> ${parser.parse(said, bench)}", parser.parse(said, bench).isEmpty)
        }
    }

    @Test fun customExerciseWithNumberInName() {
        val custom = WorkoutParser(ExerciseCatalog.defaults + ExerciseDef(900, "Program 21 Curl", emptyList(), "Arms"))
        assertEquals(
            listOf(ParsedExercise(900, "program 21 curl", 3 * s(7, 20.0))),
            custom.parse("program 21 curl 3 sets of 7 at 20 kilos").exercises,
        )
    }

    @Test fun everyCatalogNameAndAliasFindsItsExercise() {
        for (e in ExerciseCatalog.defaults) for (n in listOf(e.name) + e.aliases) {
            val got = parser.parse("$n 3 sets of 10").exercises
            assertEquals("$n -> $got", listOf(e.id), got.map { it.exerciseId })
            assertEquals(n, emptySet<ParseIssue>(), got.single().issues - AMBIGUOUS_NUMBERS)
            assertEquals(n, 3, got.single().sets.size)
        }
    }

    @Test fun catalogIsConsistent() {
        val all = ExerciseCatalog.defaults
        assertTrue(all.size in 70..90)
        assertEquals(all.size, all.map { it.id }.distinct().size)
        assertEquals(listOf("Bench Press", "Squat", "Deadlift", "Pull Up", "Plank"), (1L..5L).map { i -> all.single { it.id == i }.name })
        assertTrue(all.all { it.muscleGroup in setOf("Chest", "Back", "Legs", "Shoulders", "Arms", "Core", "Cardio") })
        assertTrue(all.flatMap { it.aliases }.none { "|" in it })
        assertEquals(ExerciseKind.DURATION, all.single { it.name == "Plank" }.kind)
        val keys = all.flatMap { e -> (listOf(e.name) + e.aliases).map { n -> Lexer.nameWords(n).joinToString("") { it.word } to e.id } }
        val clashes = keys.groupBy({ it.first }, { it.second }).filterValues { it.distinct().size > 1 }
        assertTrue("$clashes", clashes.isEmpty())
    }

    @Test fun neverThrowsAndStaysFast() {
        val words = ("bench press squat plank clean and jerk 45 degree 3 10 60 22.5 one two twenty hundred point half a minute seconds set sets reps " +
            "kilos pounds of at for to too x by then , . and last was actually make that no not each side rest between same few couple another " +
            "ate dumbbells good morning 1:30 99999999999999999999 £ % - ½ zercher rpe felt with on instead up program i meant hour").split(" ")
        val random = Random(42)
        repeat(20_000) {
            val said = List(random.nextInt(1, 14)) { words[random.nextInt(words.size)] }.joinToString(if (random.nextInt(9) == 0) "" else " ")
            check(said, random)
        }
        repeat(5_000) { check(String(CharArray(random.nextInt(60)) { random.nextInt(0x3000).toChar() }), random) }
        check("9".repeat(5_000) + " reps", random)

        val long = "okay so I did bench press 3 sets of 10 at 60 kilos then zerker squats 5 by 5 at 100 and pull ups 3 sets of 8 "
        val started = System.nanoTime()
        repeat(200) { parser.parse(long) }
        val each = (System.nanoTime() - started) / 200 / 1e6
        assertTrue("$each ms", each < 5)
        val huge = System.nanoTime()
        parser.parse(long.repeat(2_000))
        assertTrue((System.nanoTime() - huge) / 1e6 < 500)
    }

    private fun check(said: String, random: Random) {
        val got = try {
            parser.parse(said, if (random.nextBoolean()) bench else null)
        } catch (e: Exception) {
            throw AssertionError("threw on \"${said.take(200)}\"", e)
        }
        assertEquals(said, got.transcript)
        assertTrue(said, got.correction == null || got.exercises.isEmpty())
        got.exercises.forEach { assertTrue(said, it.sets.isNotEmpty()) }
    }
}
