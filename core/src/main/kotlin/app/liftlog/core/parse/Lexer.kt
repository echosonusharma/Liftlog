package app.liftlog.core.parse

import kotlin.math.round

internal enum class T { WORD, NUM, SEP, THEN, AT, FOR, OF, X, TO, SETS, SAME, UNCLEAR, CORRECT, CORRECT_LAST, STOP, NAME }

internal enum class U { SETS, REPS, KG, SEC }

internal data class Tok(
    val type: T,
    val raw: String,
    /** Lowercased and singular, so catalog names and speech compare equal. */
    val word: String = "",
    val num: Double? = null,
    val unit: U? = null,
    /** "10s" may be ten seconds or "tens"; "5k" may be kilos or a distance. The exercise decides. */
    val shortUnit: Boolean = false,
    /** "one thirty": 130 as a weight but 1:30 as a time. */
    val clock: Boolean = false,
    val name: Mention? = null,
)

internal data class Mention(val id: Long?, val spoken: String, val fuzzy: Boolean = false, val strong: Boolean = true)

/** Turns a transcript into typed tokens. Everything about how recognizers spell quantities lives here. */
internal object Lexer {
    private const val MAX_TOKENS = 600
    private val TOKEN = Regex("""[0-9]+:[0-5][0-9](?![0-9])|[13]/[24](?![0-9])|[0-9]+(?:\.[0-9]+)?|\p{L}+(?:['’]\p{L}+)*|[,;.!?&@£%×*½¼¾-]""")

    private class W(val raw: String, val w: String, val glued: Boolean)

    private val UNITS = listOf("zero", "one", "two", "three", "four", "five", "six", "seven", "eight", "nine")
        .withIndex().associate { it.value to it.index }
    private val TEENS = listOf(
        "ten", "eleven", "twelve", "thirteen", "fourteen", "fifteen", "sixteen", "seventeen", "eighteen", "nineteen",
    ).withIndex().associate { it.value to it.index + 10 } + mapOf("tens" to 10, "twelves" to 12, "dozen" to 12)
    private val TENS = listOf("twenty", "thirty", "forty", "fifty", "sixty", "seventy", "eighty", "ninety")
        .withIndex().associate { it.value to (it.index + 2) * 10 } + ("fourty" to 40)
    private val PLURAL_UNITS = mapOf("threes" to 3, "fives" to 5, "sixes" to 6, "eights" to 8)

    private val FRACTIONS = mapOf("½" to 0.5, "¼" to 0.25, "¾" to 0.75, "1/2" to 0.5, "1/4" to 0.25, "3/4" to 0.75)

    private val KG = setOf("kg", "kgs", "kilo", "kilos", "kilogram", "kilograms", "kilogramme", "kilogrammes", "k")
    private val LB = setOf("lb", "lbs", "pound", "pounds")
    private val SEC = setOf("s", "sec", "secs", "second", "seconds")
    private val MIN = setOf("min", "mins", "minute", "minutes")
    private val HOUR = setOf("h", "hr", "hrs", "hour", "hours")
    private val REPS = setOf("rep", "reps", "repetition", "repetitions", "rap", "raps", "wrap", "wraps")
    private val SETS = setOf("set", "sets", "round", "rounds")
    private val DISTANCE = setOf("km", "kms", "kilometer", "kilometers", "kilometre", "kilometres", "m", "meter", "meters",
        "metre", "metres", "mile", "miles", "feet", "foot", "yard", "yards", "step", "steps", "calorie", "calories")
    private val ORDINALS = setOf("first", "second", "third", "fourth", "fifth", "sixth", "next", "final", "last")
    private val VAGUE = setOf("few", "several", "some", "multiple", "many")
    private val PER_SIDE = setOf("side", "arm", "leg", "hand", "way", "sides", "arms", "legs", "hands", "set", "dumbbell", "one")
    private val REP_ADJECTIVES = setOf("clean", "good", "solid", "hard", "slow", "strict", "paused", "full", "more", "extra", "total", "easy", "heavy",
        "drop", "top", "working", "warmup", "back", "off", "backoff")
    private val SET_ADJECTIVES = REP_ADJECTIVES + "single"
    val ARTICLES = setOf("the", "a", "an", "my", "these", "those", "our")

    /** Words that carry no quantity and are never part of an exercise name. */
    private val STOP = (
        "um uh uhm umm er erm ah oh hmm mm okay ok so i im ive id we he she you it its that this thats is are was were be been am " +
            "did do does doing done just finished finish finishing completed complete completing started starting start " +
            "went go going gone got get getting have had has hit hitting managed knocked pumped banged out today tomorrow now " +
            "again also some more another extra well yeah yes yep hey hi hello right left alright like about around " +
            "roughly approximately only total altogether in all all not no but though although because really very " +
            "pretty quite good great fine nice solid heavy light easy hard tough okayish tired strong slow strict clean " +
            "body bodyweight weight weighted weights kilos rep reps warm warmup warming working work workout exercise exercises " +
            "few several couple multiple many round rounds superset supersets supersetted each per every both side sides failure max maxed pr pb personal best record " +
            "bar plus added adding add dropped drop dropping down moved increased bumped up from by first second third " +
            "fourth fifth next last final previous set sets one ones log record add put enter let lets me us please " +
            "gym session here there time times would will gonna wanna want wanted to too as if than when while " +
            "actually sorry wait mean meant scratch correction oops instead same than half yesterday tonight morning this maybe think"
        ).split(" ").toSet()

    private val SYNONYMS = mapOf(
        "db" to "dumbbell", "bb" to "barbell", "kb" to "kettlebell", "dumbell" to "dumbbell", "dumbel" to "dumbbell",
        "barbel" to "barbell", "flye" to "fly", "flyes" to "fly", "flies" to "fly", "flys" to "fly",
        "calves" to "calf", "benched" to "bench", "benching" to "bench", "squatted" to "squat", "squatting" to "squat",
        "deadlifted" to "deadlift", "deadlifting" to "deadlift", "planked" to "plank", "planking" to "plank",
        "ran" to "run", "jogged" to "jog", "cycled" to "cycling", "rowed" to "row", "curled" to "curl",
        "armed" to "arm", "legged" to "leg", "handed" to "arm", "one" to "single",
    )

    fun singular(w: String): String = SYNONYMS[w] ?: when {
        w.length <= 2 || !w.endsWith("s") || w.endsWith("ss") -> w
        w.endsWith("sses") || w.endsWith("ches") || w.endsWith("shes") -> w.dropLast(2)
        else -> w.dropLast(1)
    }

    fun lex(text: String): List<Tok> = attachUnits(numbers(homophones(dropPairCount(split(text)))))

    /** Same reduction for catalog names, so "One Arm Row" and "1 arm rows" share a key. */
    fun nameWords(text: String): List<Tok> = numbers(split(text)).filter { it.word.isNotEmpty() && it.word !in ARTICLES }

    private fun split(text: String): List<W> {
        val out = ArrayList<W>()
        var end = -1
        for (m in TOKEN.findAll(text)) {
            if (out.size >= MAX_TOKENS) break
            val raw = m.value
            val w = raw.lowercase().replace("'", "").replace("’", "")
            out += W(raw, if (w == "×" || w == "*") "x" else w, m.range.first == end)
            end = m.range.last + 1
        }
        // A hyphen only matters in a range ("8-10"); in "pull-ups" it must not split the name.
        return out.filterIndexed { i, t ->
            t.w != "-" || t.glued && isNumeric(out.getOrNull(i - 1)?.w) && out.getOrNull(i + 1)?.let { it.glued && isNumeric(it.w) } == true
        }
    }

    /** "two twenty kilo dumbbells" is a pair of twenties, not 220. */
    private fun dropPairCount(ws: List<W>) = ws.filterIndexed { i, t ->
        val unit = (i + 1..i + 5).firstOrNull { k -> ws.getOrNull(k)?.w.let { !isNumeric(it) && it != "point" } } ?: i + 1
        val pair = (t.w == "two" || t.w == "2") && unit > i + 1 && ws.getOrNull(unit)?.w.let { it in KG || it in LB } &&
            ws.getOrNull(unit + 1)?.w in setOf("dumbbells", "dumbells", "kettlebells")
        !pair
    }

    private fun isNumeric(w: String?) = w != null &&
        (w[0] in '0'..'9' || w in FRACTIONS || w in UNITS || w in TEENS || w in TENS || w == "hundred" || w in PLURAL_UNITS)

    private fun homophones(ws: List<W>): List<W> {
        val out = ArrayList<W>(ws)
        for (i in ws.indices) {
            val w = ws[i].w
            val prev = out.getOrNull(i - 1)?.w
            val next = ws.getOrNull(i + 1)?.w
            val counted = next in SETS || next in REPS
            val timesOp = next == "x" || next == "by"
            // A quantity has to follow these, so a preposition here is a misheard number.
            val afterOperator = prev == "x" || prev == "by" || prev == "for" || (prev == "of" && out.getOrNull(i - 2)?.w in SETS)
            val slot = afterOperator && !isNumeric(next) && next !in ARTICLES && next !in VAGUE && next !in ORDINALS && next != "failure" && next != "all"
            val fixed = when (w) {
                "to", "too" -> if (counted || timesOp && !isNumeric(prev) || slot) "two" else w
                "for", "fore" -> when {
                    next == "sets" || slot -> "four"
                    // "60 kilos for reps" is a real idiom; only a verb or operator before it proves "four".
                    next in REPS && prev in setOf("got", "did", "was", "only", "of", "sets", "that", "another") -> "four"
                    timesOp && !isNumeric(prev) -> "four"
                    else -> "for"
                }
                "ate" -> if (counted || afterOperator || isNumeric(prev) || prev == "of" || prev == "," && isNumeric(out.getOrNull(i - 2)?.w)) "eight" else w
                "won" -> if (counted) "one" else w
                "tree", "free" -> if (counted || timesOp) "three" else w
                "sicks", "sex" -> if (next in REPS || afterOperator) "six" else if (isNumeric(prev) && next == "of") "sets" else w
                "sits", "sats", "says", "cents" -> if (isNumeric(prev) && (next == "of" || isNumeric(next))) "sets" else w
                // "100 for a triple"; "for a single arm row" is a name.
                "single", "double", "triple" -> if ((prev == "a" || prev == "heavy") && ws.take(i).takeLast(3).any { it.w == "for" } && next !in PER_SIDE && next !in SETS)
                    mapOf("single" to "one", "double" to "two", "triple" to "three").getValue(w) else w
                "tin", "tan" -> if (counted || afterOperator) "ten" else w
                else -> w
            }
            if (fixed != w) out[i] = W(ws[i].raw, fixed, ws[i].glued)
        }
        return out
    }

    private fun numbers(ws: List<W>): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        fun at(k: Int) = ws.getOrNull(k)?.w
        fun below100(k: Int): Pair<Int, Int>? {
            val w = at(k) ?: return null
            TENS[w]?.let { t ->
                val u = UNITS[at(k + 1)] ?: 0
                // "twenty one arm rows" is twenty reps of a one-arm row; "at fifty one set of ten" starts a set.
                val isLimb = u == 1 && at(k + 2) in setOf("arm", "leg", "armed", "legged", "handed", "set")
                return if (u > 0 && !isLimb) t + u to k + 2 else t to k + 1
            }
            return (TEENS[w] ?: UNITS[w] ?: PLURAL_UNITS[w])?.let { it to k + 1 }
        }
        while (i < ws.size) {
            val w = ws[i].w
            val prev = at(i - 1)
            var value: Double? = null
            var next = i
            var clock = false
            val digits = w[0] in '0'..'9'
            if (digits && ':' in w) {
                val (m, s) = w.split(":")
                out += Tok(T.NUM, ws[i].raw, w, (m.toDoubleOrNull() ?: 0.0) * 60 + s.toInt(), U.SEC)
                i++
                continue
            }
            if (digits && w !in FRACTIONS) {
                value = w.toDoubleOrNull()
                next = i + 1
            } else if (w in FRACTIONS) {
                value = FRACTIONS[w]
                next = i + 1
            } else if (w == "hundred" || w == "a" && at(i + 1) == "hundred") {
                value = 1.0
                next = if (w == "a") i + 1 else i
            } else below100(i)?.let { (v, n) ->
                value = v.toDouble()
                next = n
                val rest = below100(n)
                val oh = at(n) == "oh" || at(n) == "o"
                val unitWord = if (oh) at(n + 2) else rest?.let { at(it.second) }
                val weighed = prev in setOf("at", "with", "@") || unitWord in KG || unitWord in LB
                // "one twenty" is 120, but after "sets of" or "x" a small number is the rep count.
                val free = prev !in setOf("of", "x", "by", "set") && (prev != "for" || v == 1) &&
                    unitWord !in REPS && unitWord !in SETS
                if (n == i + 1 && v in 1..4 && w in UNITS && free) {
                    if (oh && (UNITS[at(n + 1)] ?: 0) > 0) {
                        value = v * 100.0 + UNITS.getValue(at(n + 1)!!)
                        next = n + 2
                    } else if (rest != null && (rest.first >= 20 || rest.first >= 10 && weighed)) {
                        value = v * 100.0 + rest.first
                        next = rest.second
                        clock = rest.first < 60
                    }
                }
            }
            if (value == null) {
                out += word(ws, i)
                i++
                continue
            }
            var v: Double = value
            if (at(next) == "hundred" && v < 100) {
                v *= 100
                next++
                val joined = at(next) == "and"
                val from = if (joined) next + 1 else next
                below100(from)?.let { (r, n) ->
                    // "five at a hundred and five at one ten" starts a new set after "and".
                    val newSet = joined && (at(n) in REPS || at(n) in SETS || at(n) in setOf("at", "x", "by", "for"))
                    if (!newSet) {
                        v += r
                        next = n
                    }
                }
            }
            if (at(next) == "point" && '.' !in w) {
                val frac = StringBuilder()
                var k = next + 1
                while (k < ws.size && frac.length < 3) {
                    val d = at(k)!!
                    val digit = UNITS[d] ?: if (d.all { it in '0'..'9' }) d.take(3).toInt() else null
                    val part = digit ?: if (frac.isEmpty()) below100(k)?.first else null
                    if (part == null || frac.isNotEmpty() && d[0] in '0'..'9') break
                    if (digit == null) k = below100(k)!!.second else k++
                    frac.append(part)
                }
                if (frac.isNotEmpty()) {
                    v = "${v.toLong()}.$frac".toDouble()
                    next = k
                }
            }
            if (at(next) in FRACTIONS && v % 1 == 0.0) {
                v += FRACTIONS.getValue(at(next)!!)
                next++
            } else if (at(next) == "and") {
                val h = if (at(next + 1) == "a") next + 2 else next + 1
                if (at(h) == "half") {
                    v += 0.5
                    next = h + 1
                }
            }
            val raw = ws.subList(i, next).joinToString(" ") { it.raw }
            val limb = singular(at(next) ?: "")
            if (v == 1.0 && limb in setOf("arm", "leg")) {
                out += Tok(T.WORD, raw, "single")
            } else {
                val key = if (v == round(v) && v < 1e9) v.toLong().toString() else v.toString()
                out += Tok(T.NUM, raw, key, v, clock = clock)
            }
            i = next
        }
        return out
    }

    private fun word(ws: List<W>, i: Int): Tok {
        val (raw, w) = ws[i].raw to ws[i].w
        fun tok(t: T) = Tok(t, raw, if (w[0].isLetter()) singular(w) else "")
        return when (w) {
            "-" -> tok(T.TO)
            ",", ";", ".", "!", "?", "&", "and" -> tok(T.SEP)
            "then", "afterwards", "followed", "after", "next" -> tok(T.THEN)
            "at", "with", "@", "using", "on" -> tok(T.AT)
            "for" -> tok(T.FOR)
            "of" -> tok(T.OF)
            "x", "by" -> tok(T.X)
            "to", "or" -> tok(T.TO)
            else -> tok(T.WORD)
        }
    }

    /**
     * Second pass over the token list: folds units into their number and removes phrases whose numbers
     * are not part of the set (rest, RPE, distance, "each side").
     */
    private fun attachUnits(input: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>()
        fun lw(k: Int) = input.getOrNull(k)?.let { if (it.type == T.NUM) null else it.raw.lowercase() }
        fun num(k: Int) = input.getOrNull(k)?.takeIf { it.type == T.NUM }
        fun dropLastNumber() {
            while (out.isNotEmpty() && out.last().type in setOf(T.AT, T.FOR, T.OF)) out.removeAt(out.size - 1)
        }
        var i = 0
        while (i < input.size) {
            val t = input[i]
            val w = lw(i)
            if (t.type == T.NUM) {
                val v = t.num!!
                var k = i + 1
                val noun = (k..k + 2).firstOrNull { lw(it) !in REP_ADJECTIVES } ?: k
                if (lw(noun) in REPS || lw(noun) in SETS) k = noun
                val u = lw(k)
                val pound = out.lastOrNull()?.raw == "£"
                if (pound) out.removeAt(out.size - 1)
                var res: Tok? = null
                when {
                    t.unit == U.SEC -> res = t
                    pound || u in LB -> {
                        res = t.copy(num = toKg(v), unit = U.KG)
                        if (u in LB) k++
                    }
                    u in KG -> { res = t.copy(unit = U.KG, shortUnit = u == "k"); k++ }
                    // "weight 60 reps 10": the label comes before its number.
                    u in REPS && out.lastOrNull()?.raw?.lowercase() == "weight" && num(k + 1) != null -> {}
                    u in REPS -> { res = t.copy(unit = U.REPS); k++ }
                    // "... at 60 set two 8 reps": here "set" labels the next number.
                    u in SETS && !(u == "set" && v != 1.0 && num(k + 1) != null && (v > 10 || num(k + 2) != null)) -> {
                        res = t.copy(unit = U.SETS); k++
                    }
                    u == "times" || u == "time" -> if (num(k + 1) != null) {
                        out += t
                        out += Tok(T.X, "times")
                        i = k + 1
                        continue
                    } else { res = t.copy(unit = U.REPS); k++ }
                    u in SEC && !(u == "second" && (lw(k + 1) == "set" || lw(k + 1) == "one")) -> {
                        res = t.copy(unit = U.SEC, shortUnit = u == "s"); k++
                    }
                    u in MIN || u in HOUR -> {
                        val (secs, n) = minutes(input, v * if (u in HOUR) 3600 else 60, k + 1)
                        res = t.copy(num = secs, unit = U.SEC)
                        k = n
                    }
                    u in DISTANCE || u == "percent" || u == "%" -> { dropLastNumber(); i = k + 1; continue }
                    u == "plate" || u == "plates" -> { out += Tok(T.UNCLEAR, "plates"); i = k + 1; continue }
                }
                val after = generateSequence(k) { it + 1 }.first { lw(it) !in setOf("of", "the", "a", "in", "for") || lw(it) == null }
                val resting = res?.unit == U.SEC && (lw(after) in setOf("rest", "break", "between", "ago", "resting"))
                val reserve = lw(k) in setOf("in", "left") && lw(after) in setOf("reserve", "tank", "left")
                if (resting || reserve) {
                    dropLastNumber()
                    i = after + 1
                    if (lw(i) == "between") i++
                    if (lw(i) in SETS) i++
                    continue
                }
                out += res ?: t
                i = k
                continue
            }
            val n1 = lw(i + 1)
            val n2 = lw(i + 2)
            when {
                w in MIN && lw(i - 1) in setOf("a", "one") || w == "hour" && lw(i - 1) == "an" -> {
                    val (secs, n) = minutes(input, if (w == "hour") 3600.0 else 60.0, i + 1)
                    out += Tok(T.NUM, t.raw, num = secs, unit = U.SEC)
                    i = n
                }
                w == "half" && (n1 in MIN || n1 in HOUR || (n1 == "a" || n1 == "an") && (n2 in MIN || n2 in HOUR)) -> {
                    out += Tok(T.NUM, t.raw, num = if (n1 in HOUR || n2 in HOUR) 1800.0 else 30.0, unit = U.SEC)
                    i += if (n1 == "a" || n1 == "an") 3 else 2
                }
                w in setOf("rest", "rested", "resting") || (w == "wait" || w == "waited") && num(i + 1) != null && (n2 in SEC || n2 in MIN) -> {
                    // "rested for 90 seconds" describes the pause, not a set.
                    var k = i + 1
                    while (lw(k) in setOf("for", "a", "about", "of")) k++
                    if (num(k) != null || lw(k) in MIN) {
                        k++
                        if (lw(k) in SEC || lw(k) in MIN) k++
                    }
                    i = k
                }
                w == "between" && n1 in SETS -> i += 2
                w == "rpe" || w == "rir" || w == "level" || w == "speed" || w == "resistance" -> {
                    dropLastNumber()
                    i++
                    if (lw(i) == "of") i++
                    if (num(i) != null) i++
                }
                w in setOf("each", "per", "every") -> {
                    if (n1 == "side" && out.lastOrNull()?.type == T.NUM) {
                        val weighed = out.last().unit == U.KG || out.last().unit == null && out.getOrNull(out.size - 2)?.type == T.AT
                        // Plates per side: the total also depends on the bar, which nobody mentioned.
                        if (weighed) out += Tok(T.UNCLEAR, "each side")
                    }
                    if (out.lastOrNull()?.raw?.lowercase() == "on") out.removeAt(out.size - 1)
                    i += if (n1 in PER_SIDE) 2 else 1
                }
                (w == "a" || w == "another" || w == "one") && (n1 in SETS || n1 == "one" || n1 == "more" && n2 in SETS || n1 in SET_ADJECTIVES && n2 in SETS) -> {
                    out += Tok(T.NUM, t.raw, num = 1.0, unit = U.SETS)
                    i += if (n1 in SETS || n1 == "one") 2 else 3
                }
                w == "another" && num(i + 1)?.num == 1.0 && lw(i + 2) !in SETS && lw(i + 2) !in REPS -> {
                    out += Tok(T.NUM, t.raw, num = 1.0, unit = U.SETS)
                    i += 2
                }
                w == "couple" -> {
                    var k = i + 1
                    while (lw(k) == "of" || lw(k) == "more") k++
                    val unit = if (lw(k) in SETS) U.SETS else if (lw(k) in REPS) U.REPS else null
                    if (unit != null) out += Tok(T.NUM, t.raw, num = 2.0, unit = unit)
                    i = if (unit != null) k + 1 else i + 1
                }
                w in ORDINALS && (n1 == "set" || n1 == "round" || input.getOrNull(i + 1)?.raw?.lowercase() == "one" && !(lw(i + 2) in REPS || lw(i + 2) in KG)) -> {
                    out += Tok(T.THEN, "$w set", w!!)
                    i += 2
                }
                w == "set" && num(i + 1).let { it != null && it.num!! <= 20 && lw(i + 2) !in REPS && lw(i + 2) !in KG && lw(i + 2) !in SETS } &&
                    (num(i + 2) != null || input.getOrNull(i + 2)?.type in setOf(T.AT, T.SEP) || lw(i + 2) in setOf("was", "i")) -> {
                    out += Tok(T.THEN, "set")
                    i += 2
                }
                w in SETS -> {
                    val n = num(i + 1)
                    if (w == "sets" && n != null && n.num!! <= 10 && lw(i + 2) !in REPS && lw(i + 2) in setOf("reps", "of", "weight", null) && num(i + 2) == null) {
                        out += n.copy(unit = U.SETS)
                        i += 2
                    } else {
                        // "a set" was handled above, so a bare singular "set" says nothing about the count.
                        out += Tok(if (w == "sets") T.SETS else T.STOP, t.raw)
                        i++
                    }
                }
                w in REPS -> {
                    var k = i + 1
                    if (lw(k) in setOf("of", "was", "were", "to")) k++
                    val n = num(k)
                    if (n != null && lw(k + 1).let { it !in KG && it !in LB && it !in REPS && (it !in SETS || num(k + 2) != null) && it !in SEC && it !in MIN } && out.lastOrNull()?.unit != U.REPS) {
                        out += n.copy(unit = U.REPS)
                        i = k + 1
                    } else {
                        if (out.lastOrNull()?.type == T.FOR) out += Tok(T.UNCLEAR, "for reps")
                        i++
                    }
                }
                w == "weight" && num(i + 1) != null -> { out += Tok(T.AT, t.raw); i++ }
                w == "same" -> { out += Tok(T.SAME, t.raw); i++ }
                t.type == T.TO && num(i + 1) != null && lw(i - 1) in
                    setOf("up", "down", "dropped", "drop", "back", "went", "moved", "increased", "bumped", "dropping", "going") -> {
                    out += Tok(T.AT, t.raw)
                    i++
                }
                w in setOf("felt", "feels", "feeling") -> {
                    while (i < input.size && input[i].type in setOf(T.WORD, T.TO)) i++
                }
                else -> { out += t; i++ }
            }
        }
        return out
    }

    /** Continues after "one minute": "thirty", "and 30 seconds", "and a half". */
    private fun minutes(input: List<Tok>, base: Double, from: Int): Pair<Double, Int> {
        fun lw(k: Int) = input.getOrNull(k)?.raw?.lowercase()
        val k = if (lw(from) == "and") from + 1 else from
        if (lw(k) == "a" && lw(k + 1) == "half") return base * 1.5 to k + 2
        if (lw(k) == "half" && k > from) return base * 1.5 to k + 1
        val n = input.getOrNull(k)?.takeIf { it.type == T.NUM && it.unit == null && it.num!! < 60 } ?: return base to from
        val u = lw(k + 1)
        val step = if (base >= 3600) 60 else 1
        if (base >= 3600 && u in MIN) return base + n.num!! * 60 to k + 2
        if (u in SEC && lw(k + 2) != "set") return base + n.num!! to k + 2
        val bareTail = k == from && n.num!! >= 5 && (u == null || input[k + 1].type in setOf(T.SEP, T.THEN) || u in ARTICLES)
        return if (bareTail) base + n.num * step to k + 1 else base to from
    }

    private fun toKg(lb: Double) = round(lb * 0.45359237 * 100) / 100

    // "one" is noise except in "one arm row".
    fun isStop(t: Tok) = t.word != "single" && (t.raw.lowercase().replace("'", "").replace("’", "") in STOP || t.word in STOP)
}
