package app.liftlog.progress

import app.liftlog.core.stats.LoggedSet
import app.liftlog.core.stats.Metric
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.time.Duration
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

internal data class Figure(val value: String, val unit: String) {
    override fun toString() = "$value $unit"
}

private val shortDate = DateTimeFormatter.ofPattern("d MMM", Locale.ENGLISH)
private val longDate = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.ENGLISH)
private val monthYear = DateTimeFormatter.ofPattern("MMM yyyy", Locale.ENGLISH)

internal fun LocalDate.short(): String = format(shortDate)
internal fun LocalDate.long(): String = format(longDate)
internal fun LocalDate.month(): String = format(monthYear)

// A new instance per call: DecimalFormat is not thread-safe.
internal fun number(value: Double, decimals: Int = 0): String =
    DecimalFormat(if (decimals == 0) "#,##0" else "#,##0." + "#".repeat(decimals), DecimalFormatSymbols(Locale.ENGLISH)).format(value)

internal fun clock(seconds: Int): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(Locale.ENGLISH, seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%d:%02d".format(Locale.ENGLISH, seconds / 60, seconds % 60)

internal fun plural(count: Int, noun: String) = "$count $noun${if (count == 1) "" else "s"}"

internal fun Metric.label() = when (this) {
    Metric.TOP_WEIGHT -> "Top weight"
    Metric.EST_1RM -> "Est. 1RM"
    Metric.VOLUME -> "Volume"
    Metric.REPS -> "Reps"
    Metric.DURATION -> "Time"
}

internal fun Metric.recordLabel() = when (this) {
    Metric.VOLUME -> "Volume in a day"
    Metric.REPS -> "Most reps"
    Metric.DURATION -> "Longest time"
    else -> label()
}

internal fun Metric.explanation() = when (this) {
    Metric.TOP_WEIGHT -> "Heaviest set of the day"
    Metric.EST_1RM -> "Epley estimate from sets of 1 to 12 reps"
    Metric.VOLUME -> "Weight × reps, added up per day"
    Metric.REPS -> "Most reps in one set"
    Metric.DURATION -> "Longest set of the day"
}

internal fun Metric.figure(value: Double): Figure = when (this) {
    Metric.TOP_WEIGHT -> Figure(number(value, 2), "kg")
    Metric.EST_1RM -> Figure(number(value, 1), "kg")
    Metric.VOLUME -> Figure(number(value), "kg")
    Metric.REPS -> Figure(number(value), if (value == 1.0) "rep" else "reps")
    Metric.DURATION -> if (value < 60) Figure(number(value), "s") else Figure(clock(value.roundToInt()), "min")
}

internal fun Metric.tick(value: Double): String =
    if (this == Metric.DURATION) clock(value.roundToInt()) else number(value, 2)

internal fun Metric.change(delta: Double): String {
    val size = figure(abs(delta))
    return when {
        abs(delta) < 0.005 -> "No change"
        delta > 0 -> "+$size"
        else -> "\u2212$size"
    }
}

/** Only what was logged: "80 kg × 8", "12 reps", "1:30 min". */
internal fun LoggedSet.text(): String {
    val load = weightKg?.let { "${number(it, 2)} kg" }
    val count = reps?.let { if (load != null) "$it" else plural(it, "rep") }
    val time = durationSec?.let { Metric.DURATION.figure(it.toDouble()).toString() }
    return listOfNotNull(load, count, time).joinToString(" × ").ifEmpty { "No values" }
}

internal fun sessionLength(d: Duration): Figure {
    val minutes = ((d.seconds + 30) / 60).coerceAtLeast(1)
    return if (minutes < 60) Figure("$minutes", "min") else Figure("${minutes / 60}h %02d".format(Locale.ENGLISH, minutes % 60), "min")
}
