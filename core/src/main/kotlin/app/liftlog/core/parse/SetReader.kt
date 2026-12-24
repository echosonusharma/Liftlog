package app.liftlog.core.parse

import app.liftlog.core.ExerciseKind
import kotlin.math.floor

/** Reads the quantities that belong to one exercise. */
internal class SetReader(private val kind: ExerciseKind) {
    class Result(val sets: List<ParsedSet>, val issues: Set<ParseIssue>, val lastGroupSize: Int, val counted: Boolean)

    private enum class Role { SETS, REPS, WEIGHT, TIME }

    private class Group {
        var count: Int? = null
        var plural = false
        val reps = ArrayList<Int?>()
        val weights = ArrayList<Double?>()
        val times = ArrayList<Int?>()
        var weightFirst = false
        var sameWeight = false
        var last: Role? = null
        var crossedThen = false
        val work get() = reps.isNotEmpty() || times.isNotEmpty()
        val empty get() = count == null && !plural && !work && weights.isEmpty() && !sameWeight
    }

    private val timed = kind == ExerciseKind.DURATION
    private val loaded = kind == ExerciseKind.WEIGHT_REPS
    private val groups = arrayListOf(Group())
    private val g get() = groups.last()
    private var unclear = false
    private var sawThen = false
    private lateinit var toks: List<Tok>

    fun read(input: List<Tok>): Result {
        toks = ranges(input.filter { it.type !in setOf(T.STOP, T.WORD, T.CORRECT, T.CORRECT_LAST) }.mapNotNull(::settleUnit))
        var i = 0
        while (i < toks.size) i = step(i)
        return finish()
    }

    private fun settleUnit(t: Tok): Tok? = when {
        !t.shortUnit -> t
        t.unit == U.SEC -> if (timed) t else t.copy(unit = null)
        else -> if (timed) null else t
    }

    /** "8 to 10 reps" does not say how many were done, so the value stays unknown. */
    private fun ranges(input: List<Tok>): List<Tok> {
        val out = ArrayList<Tok>()
        var i = 0
        while (i < input.size) {
            val b = input.getOrNull(i + 2)
            if (input[i].type == T.NUM && input[i].unit != U.SETS && input.getOrNull(i + 1)?.type == T.TO && b?.type == T.NUM) {
                out += b.copy(num = null, unit = b.unit ?: input[i].unit ?: if (timed) U.SEC else if (out.lastOrNull()?.type == T.AT) U.KG else U.REPS)
                unclear = true
                i += 3
            } else {
                if (input[i].type != T.TO) out += input[i]
                i++
            }
        }
        return out
    }

    private fun num(i: Int) = toks.getOrNull(i)?.takeIf { it.type == T.NUM }
    private fun type(i: Int) = toks.getOrNull(i)?.type
    private fun bare(i: Int) = num(i)?.unit == null && num(i) != null

    private fun step(i: Int): Int {
        val t = toks[i]
        when (t.type) {
            T.THEN -> sawThen = true
            T.SETS -> if (g.empty || g.count == null && !g.work) g.plural = true
            T.UNCLEAR -> unclear = true
            T.SAME -> {
                if (g.weights.isNotEmpty()) groups += Group()
                g.sameWeight = true
            }
            T.NUM -> {
                if (type(i + 1) == T.X && num(i + 2) != null) return product(i)
                when (t.unit) {
                    U.SETS -> sets(t.num, i)
                    U.REPS -> reps(t.num, i)
                    U.KG -> weight(t.num, i)
                    U.SEC -> time(t.num, i)
                    null -> return plain(i)
                }
            }
            else -> {}
        }
        return i + 1
    }

    private fun product(i: Int): Int {
        val a = num(i)!!
        val b = num(i + 2)!!
        val c = if (type(i + 3) == T.X) num(i + 4) else null
        val av = a.num ?: 0.0
        val bv = b.num ?: 0.0
        val end = if (c != null) i + 4 else i + 2
        fun work(n: Tok) = if (n.unit == U.SEC) time(n.num, end) else if (timed && n.unit == null) seconds(n, end) else reps(n.num, end)
        val weightFirst = a.unit == U.KG || a.unit == null && !timed && b.unit != U.SETS && b.unit != U.KG &&
            (type(i - 1) == T.AT || kind == ExerciseKind.WEIGHT_REPS && (av >= 20 || av != floor(av)))
        when {
            weightFirst -> {
                weight(a.num, i)
                work(b)
                c?.let { sets(it.num, end) }
            }
            b.unit == U.KG && (type(end + 1) == T.FOR || num(end + 1)?.unit == U.REPS) -> {
                // "2 x 30 kilos for 10": two dumbbells or two sets.
                unclear = true
                weight(b.num, end)
            }
            b.unit == U.KG -> {
                reps(a.num, i)
                weight(b.num, end)
            }
            b.unit == U.SETS -> {
                work(a)
                sets(b.num, end)
            }
            else -> {
                // "12 x 3" is as likely twelve reps for three sets.
                if (a.unit == null && (av > 10 || av == 10.0 && bv <= 5)) unclear = true
                startSets(a.num)
                work(b)
                c?.let { weight(it.num, end) }
            }
        }
        return end + 1
    }

    private fun plain(i: Int): Int {
        val t = num(i)!!
        val n = t.num ?: 0.0
        val prev = type(i - 1)
        val after = num(i + 1)
        val forNext = if (type(i + 1) == T.FOR) num(i + 2) else null
        val weightsKnown = groups.any { it.weights.isNotEmpty() }
        if (timed) return plainTimed(i)
        when {
            prev == T.AT -> weight(n, i)
            n != floor(n) -> weight(n, i)
            // "at 60, 70 and 80": still listing weights.
            g.last == Role.WEIGHT && g.work && !g.weightFirst && type(i + 1) != T.AT && forNext == null &&
                after?.unit != U.KG && n >= 0.7 * (g.weights.last() ?: 1e9) -> weight(n, i)
            forNext != null && forNext.unit == U.KG -> reps(n, i)
            forNext != null && forNext.unit == U.SETS -> if (loaded && n > 20) weight(n, i) else reps(n, i)
            forNext != null && forNext.unit != U.SEC -> when {
                loaded && (n >= 20 || weightsKnown) -> weight(n, i)
                n <= 6 -> { unclear = unclear || loaded; startSets(n) }
                loaded -> { unclear = true; weight(n, i) }
                else -> reps(n, i)
            }
            prev == T.FOR || prev == T.OF || type(i + 1) == T.AT || after?.unit == U.KG -> reps(n, i)
            after?.unit == U.REPS && !g.work && g.count == null && n <= 6 && after.num.let { it == null || it > n } -> {
                unclear = true
                startSets(n)
            }
            after?.unit == U.REPS && loaded && n >= 20 && g.weights.isEmpty() -> weight(n, i)
            !g.empty -> repsOrWeight(n, i)
            else -> return opening(i)
        }
        return i + 1
    }

    /** Bare numbers with nothing said before them: only their sizes hint at the meaning. */
    private fun opening(i: Int): Int {
        val run = arrayListOf(i)
        var k = i + 1
        while (true) {
            if (type(k) == T.SEP) k++
            if (!bare(k) || type(k + 1) == T.FOR || type(k + 1) == T.X) break
            run += k++
        }
        val v = run.map { num(it)!!.num ?: 0.0 }
        val weightNext = type(run.last() + 1) == T.AT || num(run.last() + 1)?.unit == U.KG
        if (v.size == 1) {
            if (!loaded || weightNext) reps(v[0], i)
            else {
                unclear = true
                if (v[0] > 20) weight(v[0], i) else reps(v[0], i)
            }
            return i + 1
        }
        val jump = v.size == 3 && v[2] >= 20 && v[2] >= 2 * v[1]
        when {
            v[0] <= 6 && v[1] > v[0] && v[1] >= 5 && (v.size == 2 || jump) -> {
                unclear = true
                startSets(v[0])
            }
            loaded && v[0] >= 20 && v[1] <= v[0] / 2 -> {
                unclear = true
                weight(v[0], i)
            }
            else -> {
                if (v.any { it > 30 } && loaded) unclear = true
                reps(v[0], i)
            }
        }
        return i + 1
    }

    private fun repsOrWeight(n: Double, i: Int) {
        val lastReps = g.reps.lastOrNull()
        val asWeight = loaded && g.weights.isEmpty() && n >= 20 &&
            (lastReps != null && n >= 2 * lastReps || lastReps == null && n > 30)
        if (asWeight) weight(n, i) else reps(n, i)
    }

    private fun plainTimed(i: Int): Int {
        val t = num(i)!!
        val n = t.num ?: 0.0
        val b = num(i + 1)
        var k = i + 1
        while (type(k) == T.SEP || bare(k)) k++
        when {
            type(i + 1) == T.OF && num(i + 2)?.unit == U.SEC && !g.work && g.count == null -> startSets(n)
            b != null && b.unit == null && n in 1.0..9.0 && (b.num ?: 0.0) in 10.0..59.0 && g.count == null -> {
                unclear = true
                time(n * 60 + b.num!!, i + 1)
                return i + 2
            }
            b?.unit == U.SEC && !g.work && g.count == null && n <= 6 -> { unclear = true; startSets(n) }
            // "45, 40 and 30 seconds": the unit is only said once.
            num(k)?.unit == U.SEC && n >= 5 && (num(k)?.num ?: 60.0) < 60 -> time(n, i)
            type(i - 1) == T.AT && g.times.isNotEmpty() -> weight(n, i)
            else -> seconds(t, i)
        }
        return i + 1
    }

    /** No unit spoken: 45 can only be seconds, 2 might be minutes. */
    private fun seconds(t: Tok, i: Int) {
        val n = t.num ?: 0.0
        if (t.clock) return time(floor(n / 100) * 60 + n % 100, i)
        unclear = true
        time(if (n >= 15) n else null, i)
    }

    private fun startSets(n: Double?) {
        if (g.count != null || g.work) groups += Group()
        setCount(n)
    }

    private fun sets(n: Double?, i: Int) {
        val next = num(i + 1)
        val describesNew = type(i + 1) == T.OF || type(i + 1) == T.FOR && num(i + 2)?.unit != U.KG && g.work ||
            next != null && next.unit != U.KG && next.unit != U.SETS
        if (g.count != null && n?.toInt() == g.count && !describesNew) return
        if (g.count != null || g.work && describesNew) groups += Group()
        setCount(n)
    }

    private fun setCount(n: Double?) {
        val ok = n != null && n == floor(n) && n in 1.0..30.0
        if (ok) g.count = n.toInt() else { unclear = true; g.plural = true }
        g.last = Role.SETS
        sawThen = false
    }

    private fun weight(n: Double?, i: Int) {
        val next = num(i + 1)
        val opensSet = type(i + 1) == T.FOR && num(i + 2).let { it != null && it.unit != U.SETS } || type(i + 1) == T.X ||
            next?.unit == U.REPS || next?.unit == U.SETS && type(i + 2) == T.OF
        val listing = g.last == Role.WEIGHT && !opensSet
        if (g.weights.isNotEmpty() && !listing || g.weights.isEmpty() && g.work && opensSet && type(i - 1) != T.AT) groups += Group()
        if (!g.work) g.weightFirst = true
        val ok = n != null && n in 0.0..1000.0
        if (!ok) unclear = true
        g.weights += if (ok) n else null
        g.last = Role.WEIGHT
        sawThen = false
    }

    private fun beforeWork(i: Int) {
        val ownWeight = type(i + 1) == T.AT || num(i + 1)?.unit == U.KG
        if (g.work && g.weights.isNotEmpty() && (!g.weightFirst || ownWeight)) groups += Group()
        else if (g.work && sawThen) g.crossedThen = true
        sawThen = false
    }

    private fun reps(n: Double?, i: Int) {
        if (!(g.reps.isEmpty() && g.times.isNotEmpty())) beforeWork(i)
        val ok = n != null && n == floor(n) && n in 0.0..1000.0
        if (!ok) unclear = true
        g.reps += if (ok) n.toInt() else null
        g.last = Role.REPS
    }

    private fun time(n: Double?, i: Int) {
        if (!(g.times.isEmpty() && g.reps.isNotEmpty())) beforeWork(i)
        val ok = n != null && n in 1.0..86400.0
        if (!ok) unclear = true
        g.times += if (ok) n.toInt() else null
        g.last = Role.TIME
    }

    private fun finish(): Result {
        val used = groups.filter { !it.empty }
        val issues = LinkedHashSet<ParseIssue>()
        if (used.isEmpty()) {
            issues += ParseIssue.MISSING_SETS
            if (!timed) issues += ParseIssue.MISSING_REPS
            if (unclear) issues += ParseIssue.AMBIGUOUS_NUMBERS
            return Result(listOf(ParsedSet()), issues, 1, false)
        }
        shareWeights(used)
        val expanded = used.map(::expand)
        val sets = expanded.flatten()
        if (used.any { it.count == null && maxOf(it.reps.size, it.times.size, it.weights.size) <= 1 && (it.plural || !it.work && used.size == 1) }) {
            issues += ParseIssue.MISSING_SETS
        }
        if (!timed && sets.any { it.reps == null }) issues += ParseIssue.MISSING_REPS
        if (unclear) issues += ParseIssue.AMBIGUOUS_NUMBERS
        return Result(sets, issues, expanded.last().size, used.any { it.count != null || it.plural })
    }

    /** "3 sets of 10 at 60 then a set of 8": the weight very likely stayed, but nobody said so. */
    private fun shareWeights(used: List<Group>) {
        for ((i, group) in used.withIndex()) {
            if (group.weights.isNotEmpty() || !loaded && !group.sameWeight) continue
            val from = used.take(i).lastOrNull { it.weights.isNotEmpty() }?.weights?.last()
                ?: used.drop(i + 1).firstOrNull { it.weights.isNotEmpty() }?.weights?.first() ?: continue
            group.weights += from
            if (!group.sameWeight) unclear = true
        }
    }

    private fun expand(g: Group): List<ParsedSet> {
        val sizes = listOf(g.reps.size, g.times.size, g.weights.size)
        val size = maxOf(1, sizes.max())
        val count = g.count
        if (count != null && count > 1 && g.crossedThen && size > 1 && size != count && g.weights.size <= 1) {
            // "3 sets of 10 then 8": the count covers only what came before "then".
            fun at(i: Int) = ParsedSet(g.reps.getOrNull(i), g.weights.firstOrNull(), g.times.getOrNull(i))
            return List(count) { at(0) } + (1 until size).map(::at)
        }
        val total = maxOf(count ?: 1, size)
        if (sizes.any { it > 1 && it != total } || count != null && count != total) unclear = true
        fun <V> pick(list: List<V?>, i: Int) = if (list.size == 1) list[0] else list.getOrNull(i)
        return List(total) { ParsedSet(pick(g.reps, it), pick(g.weights, it), pick(g.times, it)) }
    }
}
