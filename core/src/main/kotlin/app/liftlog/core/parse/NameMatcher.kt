package app.liftlog.core.parse

import app.liftlog.core.ExerciseDef

internal class NameMatcher(exercises: List<ExerciseDef>) {
    // Keys drop spaces because recognizers split and join compounds at will ("dead lift", "pulldown").
    private val byKey = HashMap<String, Long>()
    private val byWords = HashMap<List<String>, Long>()
    private val vocabulary = HashSet<String>()
    private val longest: Int

    init {
        // Names first, so a custom exercise's own name beats another one's alias.
        val entries = exercises.map { it.id to it.name } + exercises.flatMap { e -> e.aliases.map { e.id to it } }
        var max = 1
        for ((id, text) in entries) {
            val words = Lexer.nameWords(text).map { it.word }
            if (words.isEmpty()) continue
            byKey.putIfAbsent(words.joinToString(""), id)
            byWords.putIfAbsent(words.sorted(), id)
            vocabulary += words
            max = maxOf(max, words.size)
        }
        // A joined alias can be spoken with more words than it is written with.
        longest = max + 2
    }

    /** Protects multi-word names whose parts mean something else: "good morning", "clean and jerk", "45 degree ...". */
    fun mergeNames(toks: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < toks.size) {
            var end = 0
            if (toks[i].word.isNotEmpty() && toks[i].unit == null) {
                val key = StringBuilder(toks[i].word)
                for (k in i + 1 until minOf(toks.size, i + longest)) {
                    if (toks[k].word.isEmpty() || toks[k].unit != null) break
                    key.append(toks[k].word)
                    if (key.toString() in byKey) end = k + 1
                }
            }
            if (end > 0) {
                val span = toks.subList(i, end)
                out += Tok(T.WORD, span.joinToString(" ") { it.raw }, span.joinToString("") { it.word }, num = -1.0)
                i = end
            } else out += toks[i++]
        }
        return out
    }

    fun isMerged(t: Tok) = t.type == T.WORD && t.num != null

    fun isName(word: String) = word in byKey

    /** Equipment named after the weight ("with 20 kilo dumbbells") can change which exercise it was. */
    fun withEquipment(name: String, equipment: List<Tok>): Long? {
        val words = Lexer.nameWords(name).map { it.word } + equipment.map { it.word }
        return byWords[words.sorted()]
    }

    /** [glueAt] is the index of the first word after "with"/"on"/"of", or -1. */
    fun match(words: List<Tok>, glueAt: Int): List<Mention> {
        val spoken = words.joinToString(" ") { it.raw }
        val keys = words.map { it.word }
        lookup(keys)?.let { return listOf(Mention(it, spoken)) }
        if (glueAt > 0) {
            val tail = words.drop(glueAt)
            val specific = tail.any { t -> parts(t).any { it in vocabulary || it in MODIFIERS } }
            if (!specific) return match(words.take(glueAt), -1)
        }
        if (words.size in 2..6 && words.any(::isMerged) && keys.all { it in byKey }) {
            return words.map { Mention(byKey[it.word], it.raw) }
        }
        fuzzy(words)?.let { return listOf(Mention(it, spoken, fuzzy = true)) }
        return listOf(Mention(null, spoken, strong = words.any { t -> parts(t).any { p -> NOUNS.any { p == it || p.endsWith(it) && p.length > it.length + 2 } } }))
    }

    fun hasWeakNoun(words: List<Tok>) = words.size > 1 && words.any { it.word in WEAK_NOUNS }

    private fun parts(t: Tok) = if (isMerged(t)) Lexer.nameWords(t.raw).map { it.word } else listOf(t.word)

    private fun lookup(words: List<String>): Long? = byKey[words.joinToString("")] ?: byWords[words.sorted()]

    private fun fuzzy(words: List<Tok>): Long? {
        val parts = words.flatMap(::parts)
        if (parts.size > 7) return null
        MISHEARD.let { m ->
            val fixed = parts.map { m[it] ?: it }
            if (fixed != parts) lookup(fixed)?.let { return it }
        }
        // When every word is a real gym word this is a different exercise, not a misspelling.
        val odd = parts.indices.filter { parts[it] !in vocabulary && parts[it] !in MODIFIERS }
        if (odd.isEmpty() || odd.size > 2) return null
        var variants = listOf(parts to 0)
        for (i in odd) {
            val near = closeWords(parts[i])
            variants = variants.flatMap { (ws, d) -> near.map { (w, cost) -> ws.toMutableList().also { it[i] = w } to d + cost } }
        }
        val hits = variants.mapNotNull { (ws, d) -> lookup(ws)?.let { it to d } }
        unique(hits)?.let { return it }
        val key = parts.joinToString("")
        val limit = when { key.length < 7 -> return null; key.length < 10 -> 1; else -> 2 }
        return unique(byKey.mapNotNull { (k, id) -> distance(key, k, limit).takeIf { it <= limit }?.let { id to it } })
    }

    private fun unique(hits: List<Pair<Long, Int>>): Long? {
        val best = hits.minOfOrNull { it.second } ?: return null
        return hits.filter { it.second == best }.map { it.first }.distinct().singleOrNull()
    }

    private fun closeWords(w: String): List<Pair<String, Int>> {
        if (w.length < 4 || w.length > 20) return emptyList()
        return vocabulary.mapNotNull { v ->
            val limit = if (w.length >= 5 && v.length >= 5 && v[0] == w[0]) 2 else 1
            if (v.length < 3 || v[0] in '0'..'9') null else distance(w, v, limit).takeIf { it <= limit }?.let { v to it }
        }.sortedBy { it.second }.take(8)
    }

    private fun distance(a: String, b: String, limit: Int): Int {
        if (kotlin.math.abs(a.length - b.length) > limit) return limit + 1
        var before = IntArray(b.length + 1)
        var prev = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val cur = IntArray(b.length + 1)
            cur[0] = i
            for (j in 1..b.length) {
                cur[j] = minOf(prev[j] + 1, cur[j - 1] + 1, prev[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) cur[j] = minOf(cur[j], before[j - 2] + 1)
            }
            before = prev
            prev = cur
        }
        return prev[b.length]
    }

    companion object {
        val EQUIPMENT = setOf("dumbbell", "barbell", "kettlebell", "cable", "machine", "plate", "vest", "belt", "band")

        /** Words that make an exercise a distinct variant even when the catalog lacks it. */
        private val MODIFIERS = (
            "single double wide narrow close grip neutral reverse underhand overhand incline decline flat seated standing " +
                "lying kneeling smith machine cable band banded chain pause paused tempo deficit block pin board floor box jump " +
                "belt safety hex trap landmine zercher sissy pistol cossack spider drag seal meadow kroc gorilla viking larsen " +
                "cuban tate svend jm z zottman jefferson hatfield anderson spoto sandbag axle swiss log weighted assisted " +
                "negative partial half quarter behind neck power hang split overhead snatch pike diamond decline archer clap " +
                "copenhagen hollow dead bug bird dog ring trx kettlebell dumbbell barbell nordic glute ham front rear side " +
                "zercher waiter bayesian suspended elevated"
            ).split(" ").toSet()

        /** Enough on their own to treat an unmatched phrase as an exercise. */
        private val NOUNS = setOf("press", "curl", "squat", "row", "raise", "extension", "fly", "pulldown", "pushdown",
            "lunge", "deadlift", "crunch", "shrug", "dip", "thrust", "kickback", "pullover", "snatch", "thruster", "burpee")

        /** Also everyday words, so they need a number next to them. */
        private val WEAK_NOUNS = setOf("hold", "hang", "stretch", "carry", "walk", "sit", "stance", "sprint", "climber", "jack")

        /** Recognizer substitutions too far from the real word for edit distance. */
        private val MISHEARD = mapOf(
            "breast" to "press", "pressed" to "press", "dress" to "press", "prince" to "press", "impress" to "press",
            "lap" to "lat", "late" to "lat", "let" to "lat", "latte" to "lat",
            "roll" to "row", "role" to "row", "rose" to "row", "road" to "row", "roe" to "row",
            "girl" to "curl", "curse" to "curl", "coil" to "curl", "kernel" to "curl", "squad" to "squat", "squash" to "squat", "scott" to "squat",
            "lounge" to "lunge", "lunch" to "lunge", "blank" to "plank", "plant" to "plank", "tip" to "dip", "chip" to "dip",
            "cough" to "calf", "cuff" to "calf", "half" to "calf", "car" to "calf", "race" to "raise", "rays" to "raise", "ray" to "raise",
            "shrub" to "shrug", "drug" to "shrug", "shoulders" to "shoulder", "town" to "down", "left" to "lift", "list" to "lift",
            "branch" to "bench", "beach" to "bench", "remaining" to "romanian", "pool" to "pull", "pole" to "pull", "chain" to "chin",
        )
    }
}
