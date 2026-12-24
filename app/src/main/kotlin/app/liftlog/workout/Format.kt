package app.liftlog.workout

import app.liftlog.core.parse.ParsedSet
import app.liftlog.data.SetEntity
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration

fun formatKg(kg: Double): String =
    BigDecimal.valueOf(kg).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun formatSeconds(total: Int): String =
    if (total < 60) "$total s" else "%d:%02d min".format(total / 60, total % 60)

fun formatElapsed(d: Duration): String {
    val s = d.seconds.coerceAtLeast(0)
    return if (s >= 3600) "%d:%02d:%02d".format(s / 3600, s / 60 % 60, s % 60) else "%d:%02d".format(s / 60, s % 60)
}

fun formatDuration(d: Duration): String {
    val minutes = d.toMinutes().coerceAtLeast(0)
    return if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
}

fun count(n: Int, noun: String) = if (n == 1) "1 $noun" else "$n ${noun}s"

val SetEntity.values get() = ParsedSet(reps, weightKg, durationSec)

/** One set on its own: "60 kg × 10". */
fun formatSet(set: ParsedSet): String {
    val kg = set.weightKg
    if (set.reps != null && kg != null && set.durationSec == null) return "${formatKg(kg)} kg × ${set.reps}"
    val amount = listOfNotNull(set.reps?.let { count(it, "rep") }, set.durationSec?.let(::formatSeconds))
    return withWeight(amount, set.weightKg)
}

data class SetGroup(val firstNumber: Int, val sets: List<SetEntity>) {
    val label get() = if (sets.size == 1) formatSet(sets[0].values) else formatRepeated(sets.size, sets[0].values)
}

/** Joins neighbouring identical sets; order is kept, so 10, 8, 10 stays three groups. */
fun groupSets(sets: List<SetEntity>): List<SetGroup> {
    val groups = mutableListOf<SetGroup>()
    sets.forEachIndexed { i, set ->
        val last = groups.lastOrNull()
        if (last != null && last.sets[0].values == set.values) groups[groups.lastIndex] = last.copy(sets = last.sets + set)
        else groups += SetGroup(i + 1, listOf(set))
    }
    return groups
}

/** "3 × 10 at 60 kg", or "7, 6, 7 at 67.5 kg" when only the reps differ. */
fun formatSets(sets: List<SetEntity>): String {
    val groups = groupSets(sets)
    val weight = sets.firstOrNull()?.weightKg
    val repsOnly = sets.all { it.weightKg == weight && it.reps != null && it.durationSec == null }
    return if (groups.size > 1 && repsOnly) withWeight(sets.map { it.reps.toString() }, weight) + repsUnit(weight)
    else groups.joinToString { formatRepeated(it.sets.size, it.sets[0].values) }
}

fun volumeKg(sets: List<SetEntity>): Double = sets.sumOf { (it.reps ?: 0) * (it.weightKg ?: 0.0) }

private fun formatRepeated(times: Int, set: ParsedSet): String {
    val amount = listOfNotNull(set.reps?.toString(), set.durationSec?.let(::formatSeconds))
    val unit = if (set.reps != null && set.durationSec == null) repsUnit(set.weightKg) else ""
    return "$times × " + withWeight(amount, set.weightKg) + unit
}

/** "at 60 kg" already tells reps from weight; a bare "3 × 8" does not. */
private fun repsUnit(kg: Double?) = if (kg == null) " reps" else ""

private fun withWeight(amount: List<String>, kg: Double?): String =
    amount.joinToString(", ").ifEmpty { "no reps" } + if (kg != null) " at ${formatKg(kg)} kg" else ""
