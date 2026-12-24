package app.liftlog.core.stats

import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max

/** Evenly spaced round values that enclose the data, at most [MAX_INTERVALS] steps apart. */
object AxisTicks {
    private const val MAX_INTERVALS = 4
    private const val EPSILON = 1e-9
    private val clockSteps = listOf(5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600).map { it.toDouble() }

    /** For quantities starting at zero, as bars must. */
    fun fromZero(max: Double, minStep: Double = 1.0): List<Double> =
        enclose(0.0, max(max, minStep), decimalSteps(minStep))

    /** For lines: starts near the smallest value, so the axis has to be labelled. */
    fun around(min: Double, max: Double, minStep: Double = 1.0): List<Double> =
        padded(min, max, minStep) { lo, hi -> enclose(lo, hi, decimalSteps(minStep)) }

    /** Like [around] for seconds, stepping in values that read well as minutes. */
    fun aroundSeconds(min: Double, max: Double): List<Double> = padded(min, max, clockSteps.first()) { lo, hi ->
        enclose(lo, hi, clockSteps.asSequence() + decimalSteps(1.0).map { it * 3600 })
    }

    /** A flat series gets room on both sides, so it runs through the middle instead of along an edge. */
    private fun padded(min: Double, max: Double, minStep: Double, ticks: (Double, Double) -> List<Double>): List<Double> {
        if (max - min > EPSILON) return ticks(min, max)
        val pad = max(abs(max) * 0.05, minStep)
        return ticks(max(0.0, min - pad), max + pad)
    }

    private fun decimalSteps(minStep: Double): Sequence<Double> =
        generateSequence(1.0) { it * 10 }.flatMap { d -> sequenceOf(1.0, 2.0, 2.5, 5.0).map { it * d * minStep } }
            .filter { step -> (step / minStep).let { abs(it - Math.rint(it)) < EPSILON } }

    private fun enclose(lo: Double, hi: Double, steps: Sequence<Double>): List<Double> {
        for (step in steps) {
            val first = floor(lo / step + EPSILON).toLong()
            val last = ceil(hi / step - EPSILON).toLong()
            if (last - first <= MAX_INTERVALS) return (first..last).map { it * step }
        }
        error("steps are unbounded")
    }
}
