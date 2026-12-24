package app.liftlog.core.parse

import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind

class WorkoutParser(private val exercises: List<ExerciseDef>) {
    private val matcher = NameMatcher(exercises)
    private val kinds = exercises.associate { it.id to it.kind }

    private class Part(val mention: Mention, val before: List<Tok>, val after: List<Tok>)

    /** [contextExerciseId] is the last logged exercise, used when the speaker gives numbers only. */
    fun parse(transcript: String, contextExerciseId: Long? = null): ParsedUtterance {
        val marked = markCorrections(dropNegated(matcher.mergeNames(Lexer.lex(transcript))))
        val first = marked.indexOfFirst { it.type == T.NUM || isKnownName(it) }
        val start = marked.indexOfFirst { it.type == T.CORRECT || it.type == T.CORRECT_LAST }
        val named = marked.any(::isKnownName)
        // A hedge such as "actually" before an exercise name just introduces a new entry.
        val opensWithCorrection = start >= 0 && (first < 0 || start <= first) && (marked[start].word == STRONG || !named)
        if (opensWithCorrection) {
            val said = marked.drop(start + 1)
            val hasSets = said.any { it.unit == U.SETS && it.num != 1.0 } || said.any { it.type == T.X }
            if (marked[start].word == STRONG || !hasSets || said.none { it.unit == U.REPS || it.type == T.X || it.type == T.OF }) {
                return ParsedUtterance(transcript, correction = change(said, kindOf(contextExerciseId))?.let(::SetCorrection))
            }
        }

        if (marked.none { it.type == T.NUM }) {
            val words = marked.map { it.raw.lowercase() }
            if (start in 0..maxOf(first, 0) || words.firstOrNull() in QUESTIONS || words.any { it in FUTURE }) return ParsedUtterance(transcript)
        }

        var dropped = false
        val toks = names(marked) { dropped = true }
        val out = ArrayList<ParsedExercise>()
        for (part in assign(toks, contextExerciseId)) {
            val mention = part.mention
            val quantity = part.before + part.after
            val hasNumbers = quantity.any { it.type == T.NUM }
            val counted = quantity.any { it.unit == U.SETS || it.unit == U.REPS || it.type == T.X }
            if (mention.spoken.isEmpty()) {
                val measured = counted || quantity.any { it.unit != null }
                if (!hasNumbers || !counted && dropped || mention.id == null && !measured) continue
            } else if (!hasNumbers && (dropped || mention.fuzzy || !mention.strong || mention.spoken.equals("good morning", true))) continue
            merge(out, build(mention, quantity))
        }
        return ParsedUtterance(transcript, out)
    }

    private fun kindOf(id: Long?) = kinds[id] ?: ExerciseKind.WEIGHT_REPS

    private fun isKnownName(t: Tok) = t.type == T.WORD && (matcher.isMerged(t) || matcher.isName(t.word) && !Lexer.isStop(t))

    /** "skipped squats", "the bench was taken": naming an exercise is not doing it. */
    private fun dropNegated(toks: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < toks.size) {
            val w = toks[i].raw.lowercase().replace("'", "").replace("’", "")
            if (w in setOf("skipped", "skip", "skipping", "didnt", "without")) {
                val name = (i + 1 until toks.size).firstOrNull { isKnownName(toks[it]) } ?: toks.size
                val end = (i + 1 until toks.size).firstOrNull { it > name && isKnownName(toks[it]) || toks[it].type in setOf(T.SEP, T.THEN, T.NUM) || toks[it].raw.lowercase() == "but" } ?: toks.size
                if (toks.getOrNull(end)?.type != T.NUM) {
                    i = end
                    continue
                }
            }
            if (w == "no" && toks.getOrNull(i + 1)?.let(::isKnownName) == true) {
                i += 2
                continue
            }
            if (w in setOf("taken", "busy", "occupied", "broken")) {
                while (out.isNotEmpty() && out.last().type !in setOf(T.SEP, T.THEN, T.NUM)) out.removeAt(out.size - 1)
                i++
                continue
            }
            out += toks[i++]
        }
        return out
    }

    private fun markCorrections(input: List<Tok>): List<Tok> {
        val toks = dropRejected(input)
        val out = ArrayList<Tok>()
        fun w(k: Int) = toks.getOrNull(k)?.raw?.lowercase()?.replace("'", "")?.replace("’", "")
        fun isLast(k: Int) = w(k) in setOf("last set", "last one", "final set") || w(k) == "previous" && w(k + 1) in setOf("set", "one")
        var i = 0
        while (i < toks.size) {
            val w = w(i)
            var k = i + 1
            while (w(k) in Lexer.ARTICLES) k++
            when {
                w in setOf("make", "change", "update", "fix", "correct", "edit", "set") && (w(k) in setOf("that", "it", "this", "weight", "reps") || isLast(k)) -> {
                    out += Tok(if (isLast(k)) T.CORRECT_LAST else T.CORRECT, w!!, STRONG)
                    i = if (w(k) == "previous") k + 2 else k + 1
                }
                w in setOf("change", "update", "fix", "correct") && toks.getOrNull(k)?.type == T.NUM -> { out += Tok(T.CORRECT, w!!, STRONG); i = k }
                w == "correction" -> { out += Tok(T.CORRECT, w, STRONG); i++ }
                isLast(i) -> {
                    val verb = (i + 1..minOf(i + 7, toks.size - 1)).takeWhile { toks[it].type != T.NUM }
                        .any { w(it) in setOf("was", "were", "is", "should", "had", "shouldve") }
                    val prev = out.indexOfLast { w -> w.raw.lowercase() !in Lexer.ARTICLES }
                    val trailing = prev >= 0 && out[prev].type in setOf(T.AT, T.FOR) || prev >= 0 && out[prev].raw.lowercase() == "in"
                    // "3 sets of 10 at 60, last set 8" revises one of the three.
                    val since = out.drop(out.indexOfLast(::isKnownName) + 1)
                    val revises = !trailing && since.any { it.unit == U.SETS && it.num != 1.0 || it.type == T.X }
                    if (verb || revises) out += Tok(T.CORRECT_LAST, w!!, STRONG)
                    else if (trailing) markTrailing(out, prev)
                    else out += Tok(T.THEN, w!!)
                    i += if (w == "previous") 2 else 1
                }
                w in setOf("that", "it", "thats", "its", "this") && (w(i + 1) in setOf("should", "shouldve") || w(i + 1) == "was" && toks.any { it.word == REJECTED }) -> {
                    out += Tok(T.CORRECT, w!!, if (w(i + 1) == "was") WEAK else STRONG)
                    i += 2
                }
                w == "i" && w(i + 1) in setOf("meant", "mean") -> { out += Tok(T.CORRECT, w, WEAK); i += 2 }
                w in setOf("actually", "sorry", "wait", "oops", "scratch", "no", "meant", "wrong") -> { out += Tok(T.CORRECT, w!!, WEAK); i++ }
                else -> out += toks[i++]
            }
        }
        return out
    }

    /** "... but only got 8 on the last set": the correction starts where that clause does. */
    private fun markTrailing(out: ArrayList<Tok>, prev: Int) {
        while (out.size > prev) out.removeAt(out.size - 1)
        val from = out.indexOfLast { it.type in setOf(T.SEP, T.THEN, T.CORRECT) || it.raw.lowercase() in setOf("but", "except", "only", "though") }
        val clause = out.drop(from + 1)
        if (clause.none { it.type == T.NUM } || clause.any { it.unit == U.SETS || it.type == T.X || isKnownName(it) }) return
        out.add(from + 1, Tok(T.CORRECT_LAST, "last set", STRONG))
    }

    /** "8 reps not 10", "65 instead of 60": the second number is the wrong one. */
    private fun dropRejected(toks: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < toks.size) {
            val w = toks[i].raw.lowercase()
            val skip = if (w == "not") 1 else if (w == "instead" && toks.getOrNull(i + 1)?.type == T.OF) 2 else 0
            if (skip > 0 && toks.getOrNull(i + skip)?.type == T.NUM) {
                out += Tok(T.STOP, w, REJECTED)
                i += skip + 1
            } else out += toks[i++]
        }
        return out
    }

    private fun change(said: List<Tok>, kind: ExerciseKind): ParsedSet? {
        // Commentary and names between the numbers would hide what is adjacent; so would "to" in "change it to 8".
        val firstNumber = said.indexOfFirst { it.type == T.NUM }
        if (firstNumber < 0) return null
        val clean = said.filterIndexed { i, t -> !(t.type == T.TO && i < firstNumber) && t.unit != U.SETS && !(t.type == T.OF && i < firstNumber) }
        if (clean.none { it.type == T.NUM }) return null
        return SetReader(kind).read(clean).sets.first().takeIf { it != ParsedSet() }
    }

    /** Replaces runs of ordinary words with exercise mentions and discards the rest. */
    private fun names(toks: List<Tok>, onDropped: () -> Unit): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < toks.size) {
            if (!isContent(toks[i])) {
                if (toks[i].type != T.WORD && toks[i].type != T.STOP) out += toks[i]
                i++
                continue
            }
            val words = arrayListOf(toks[i])
            var glueAt = -1
            var end = i + 1
            while (end < toks.size) {
                var k = end
                val glue = toks[k].type == T.AT && toks[k].raw.lowercase() != "at" || toks[k].type == T.OF
                if (glue) k++
                while (k < toks.size && toks[k].raw.lowercase() in Lexer.ARTICLES) k++
                if (k >= toks.size || !isContent(toks[k])) break
                if (glue && glueAt < 0) glueAt = words.size
                words += toks[k]
                end = k + 1
            }
            val previous = out.indexOfLast { it.type == T.NAME }
            if (words.all { it.word in NameMatcher.EQUIPMENT } && out.lastOrNull()?.unit == U.KG) {
                if (previous >= 0) {
                    val old = out[previous].name!!
                    matcher.withEquipment(old.spoken, words)?.let { out[previous] = out[previous].copy(name = old.copy(id = it)) }
                }
            } else {
                for (m in matcher.match(words, glueAt)) {
                    if (m.id != null || m.strong || introducesSets(toks, i, end, matcher.hasWeakNoun(words))) out += Tok(T.NAME, m.spoken, name = m)
                    else onDropped()
                }
            }
            i = end
        }
        return out
    }

    private fun isContent(t: Tok) = t.type == T.WORD && (matcher.isMerged(t) || !Lexer.isStop(t) && t.word !in Lexer.ARTICLES)

    /** Words we do not recognise count as an exercise only when sets or reps are attached to them. */
    private fun introducesSets(toks: List<Tok>, from: Int, to: Int, timed: Boolean): Boolean {
        fun counts(t: Tok?) = t != null && (t.unit == U.SETS || t.unit == U.REPS || t.type == T.SETS)
        val before = toks.take(from).lastOrNull { it.type != T.WORD && it.type != T.STOP }
        val freshStart = before == null || before.type in setOf(T.SEP, T.THEN)
        val after = toks.drop(to).filter { it.type !in setOf(T.WORD, T.STOP, T.FOR, T.AT) }
        val follows = counts(after.getOrNull(0)) || timed && after.getOrNull(0)?.unit == U.SEC || after.getOrNull(0)?.type == T.NUM && (after.getOrNull(1)?.type == T.X || counts(after.getOrNull(1)))
        val precedes = from >= 2 && toks[from - 1].type == T.OF && counts(toks[from - 2])
        return freshStart && follows || precedes
    }

    private fun assign(toks: List<Tok>, context: Long?): List<Part> {
        val at = toks.indices.filter { toks[it].type == T.NAME }
        val lead = toks.subList(0, at.firstOrNull() ?: toks.size)
        val nameless = Mention(context.takeIf { it in kinds }, "")
        if (at.isEmpty()) return listOf(Part(nameless, emptyList(), lead))
        val gaps = at.indices.map { toks.subList(at[it] + 1, at.getOrNull(it + 1) ?: toks.size) }
        // In "20 push ups 15 dips 10 pull ups" each count belongs to the name after it, which only shows from the end.
        val own = arrayOfNulls<List<Tok>>(gaps.size)
        for (i in gaps.indices.reversed()) {
            own[i] = if (i == gaps.lastIndex) gaps[i] else gaps[i].subList(0, splitGap(gaps[i], own[i + 1]!!, numbersComeFirst = true))
        }
        val parts = ArrayList<Part>()
        val split = splitLead(lead, own[0]!!)
        if (split > 0) parts += Part(nameless, emptyList(), lead.subList(0, split))
        var before = lead.subList(split, lead.size)
        for (i in at.indices) {
            val gap = gaps[i]
            val cut = if (i == at.lastIndex) gap.size else splitGap(gap, own[i + 1]!!, before.any { it.type == T.NUM })
            parts += Part(toks[at[i]].name!!, before, gap.subList(0, cut))
            before = gap.subList(cut, gap.size)
        }
        return parts
    }

    private fun hasWork(toks: List<Tok>) = toks.withIndex().any { (i, t) ->
        t.type == T.NUM && (t.unit == U.REPS || t.unit == U.SEC || t.unit == null && toks.getOrNull(i - 1)?.type != T.AT)
    }

    private fun hasWeight(toks: List<Tok>) = toks.withIndex().any { (i, t) ->
        t.type == T.NUM && (t.unit == U.KG || t.unit == null && toks.getOrNull(i - 1)?.type == T.AT)
    }

    /** Numbers before the first name are its own ("20 push ups") unless they already form a set for the previous exercise. */
    private fun splitLead(lead: List<Tok>, after: List<Tok>): Int {
        if (!hasWork(lead)) return 0
        // "three planks of one minute"
        if (lead.last().let { it.type == T.NUM && it.unit == null } && lead.count { it.type == T.NUM } == 1) return 0
        if (hasWork(after) && lead.last().type != T.OF) {
            val then = lead.indexOfLast { it.type == T.THEN }
            return if (then > 0 && !hasWork(lead.drop(then))) then else lead.size
        }
        val then = lead.indexOfLast { it.type == T.THEN }
        return if (then > 0 && hasWork(lead.take(then)) && lead.drop(then).any { it.type == T.NUM }) then else 0
    }

    /** Where the numbers between two names stop describing the first and start describing the second. */
    private fun splitGap(gap: List<Tok>, after: List<Tok>, numbersComeFirst: Boolean): Int {
        val last = gap.lastOrNull() ?: return 0
        if (last.type == T.SEP || last.type == T.THEN) return gap.size
        val of = last.type == T.OF
        val sep = gap.indexOfLast { it.type == T.SEP || it.type == T.THEN }
        val from = when {
            sep >= 0 -> sep + 1
            of || numbersComeFirst -> trailingSpec(gap)
            else -> return gap.size
        }
        val tail = gap.subList(from, gap.size)
        if (tail.none { it.type == T.NUM }) return gap.size
        val clash = hasWork(tail) && hasWork(after) || hasWeight(tail) && hasWeight(after)
        return if (of || !clash) from else gap.size
    }

    private fun trailingSpec(gap: List<Tok>): Int {
        var i = gap.indexOfLast { it.type == T.NUM }
        if (i < 0) return gap.size
        if (i >= 2 && (gap[i - 1].type == T.X || gap[i - 1].type == T.OF && gap[i - 2].unit == U.SETS)) i -= 2
        return i
    }

    private fun build(mention: Mention, quantity: List<Tok>): ParsedExercise {
        val kind = kindOf(mention.id)
        val sets = ArrayList<ParsedSet>()
        val issues = LinkedHashSet<ParseIssue>()
        var rest = quantity
        // Numbers may be taken back mid-sentence; the correction then lands on what was just said.
        var at = correctionIn(rest)
        if (at < 0) {
            val r = SetReader(kind).read(rest)
            sets += r.sets
            issues += r.issues
        }
        while (at >= 0) {
            val head = SetReader(kind).read(rest.take(at))
            val tail = rest.drop(at + 1)
            val stop = tail.indexOfFirst { it.type == T.THEN }.let { if (it < 0) tail.size else it }
            val next = correctionIn(tail).let { if (it < 0) tail.size else it }
            val end = minOf(stop, next)
            val said = tail.take(end)
            var fixed = head.sets
            if (rest.take(at).any { it.type == T.NUM } || sets.isEmpty()) issues += head.issues else fixed = emptyList()
            val all = ArrayList(sets + fixed)
            val scope = if (rest[at].type == T.CORRECT_LAST) 1 else if (fixed.isEmpty()) 1 else head.lastGroupSize
            val recount = said.firstOrNull { it.unit == U.SETS }?.num?.toInt()?.takeIf { it in 1..30 }
            val patch = change(said, kind)
            if (patch != null) for (i in all.size - scope until all.size) all[i] = all[i].patch(patch)
            if (recount != null && rest[at].type != T.CORRECT_LAST) {
                val model = all.last()
                repeat(scope) { all.removeAt(all.size - 1) }
                repeat(recount) { all += model }
                issues -= ParseIssue.MISSING_SETS
            }
            sets.clear()
            sets += all
            rest = tail.drop(end)
            at = correctionIn(rest)
            if (at < 0 && rest.any { it.type == T.NUM }) {
                val more = SetReader(kind).read(rest)
                sets += more.sets
                issues += more.issues
            }
        }
        if (sets.none { it.reps == null }) issues -= ParseIssue.MISSING_REPS
        // An unknown exercise done for time may simply be a timed one.
        if (mention.id == null && sets.all { it.reps != null || it.durationSec != null }) issues -= ParseIssue.MISSING_REPS
        if (mention.id == null) issues += ParseIssue.UNKNOWN_EXERCISE
        if (mention.fuzzy) issues += ParseIssue.FUZZY_MATCH
        return ParsedExercise(mention.id, mention.spoken, sets, issues)
    }

    private fun correctionIn(toks: List<Tok>): Int = toks.indices.firstOrNull { i ->
        (toks[i].type == T.CORRECT || toks[i].type == T.CORRECT_LAST) && toks.drop(i + 1).any { it.type == T.NUM } &&
            (toks[i].type == T.CORRECT_LAST || toks.take(i).any { it.type == T.NUM })
    } ?: -1

    private fun ParsedSet.patch(p: ParsedSet) =
        ParsedSet(p.reps ?: reps, p.weightKg ?: weightKg, p.durationSec ?: durationSec)

    /** Naming the same exercise twice in a row continues it. */
    private fun merge(out: ArrayList<ParsedExercise>, next: ParsedExercise) {
        val last = out.lastOrNull()
        if (last?.exerciseId == null || last.exerciseId != next.exerciseId) {
            out += next
            return
        }
        fun blank(e: ParsedExercise) = e.sets.all { it == ParsedSet() }
        when {
            blank(next) -> return
            blank(last) -> out[out.lastIndex] = next
            else -> out[out.lastIndex] = last.copy(sets = last.sets + next.sets, issues = last.issues + next.issues)
        }
    }

    private companion object {
        const val STRONG = "strong"
        const val WEAK = "weak"
        const val REJECTED = "rejected"
        val FUTURE = setOf("tomorrow", "let's", "lets", "will", "gonna", "want", "wanna", "should")
        val QUESTIONS = setOf("how", "what", "when", "why", "can", "should", "which", "where", "who")
    }
}
