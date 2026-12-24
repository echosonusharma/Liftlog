package app.liftlog.progress

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import app.liftlog.core.stats.MetricPoint
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.abs
import kotlin.math.min

private val PlotHeight = 132.dp
private val AxisGap = 8.dp
private val DotRadius = 4.dp

/** Tick values with their measured labels, so drawing and touch handling agree on where the plot starts. */
private class Axis(val ticks: List<Double>, val labels: List<TextLayoutResult>) {
    val width = labels.maxOf { it.size.width }.toFloat()
    val labelHeight = labels.maxOf { it.size.height }.toFloat()

    fun y(value: Double, top: Float, bottom: Float): Float =
        bottom - ((value - ticks.first()) / (ticks.last() - ticks.first())).toFloat() * (bottom - top)
}

@Composable
private fun rememberAxis(measurer: TextMeasurer, style: TextStyle, ticks: List<Double>, label: (Double) -> String): Axis {
    val density = LocalDensity.current
    return remember(ticks, style, density) { Axis(ticks, ticks.map { measurer.measure(label(it), style) }) }
}

private fun DrawScope.drawAxis(axis: Axis, left: Float, top: Float, bottom: Float, grid: Color) {
    // Large font sizes would make neighbouring labels overlap.
    val labelStep = if ((bottom - top) / (axis.ticks.size - 1) < axis.labelHeight) 2 else 1
    axis.ticks.forEachIndexed { i, tick ->
        val y = axis.y(tick, top, bottom)
        val label = axis.labels[i]
        drawLine(grid, Offset(left, y), Offset(size.width, y), 1.dp.toPx())
        if (i % labelStep == 0) drawText(label, topLeft = Offset(axis.width - label.size.width, y - label.size.height / 2f))
    }
}

/** Date labels at their true positions, dropping any that would collide or leave the canvas. */
private fun DrawScope.drawDates(labels: List<Pair<Float, TextLayoutResult>>, left: Float, top: Float) {
    var end = Float.NEGATIVE_INFINITY
    labels.forEach { (x, label) ->
        val start = (x - label.size.width / 2f).coerceIn(left, (size.width - label.size.width).coerceAtLeast(left))
        if (start >= end) {
            drawText(label, topLeft = Offset(start, top))
            end = start + label.size.width + 12.dp.toPx()
        }
    }
}

/** Taps and horizontal drags report an x position; vertical drags stay with the scrolling list. */
@Composable
private fun Modifier.inspect(onInspect: (x: Float, width: Float, tap: Boolean) -> Unit): Modifier {
    val report by rememberUpdatedState(onInspect)
    return pointerInput(Unit) { detectTapGestures { report(it.x, size.width.toFloat(), true) } }
        .pointerInput(Unit) {
            detectHorizontalDragGestures(onDragStart = { report(it.x, size.width.toFloat(), false) }) { change, _ ->
                change.consume()
                report(change.position.x, size.width.toFloat(), false)
            }
        }
}

/**
 * One bar per week from a zero baseline. [targets] draws a muted bar behind each, for planned vs done.
 * Tapping the selected bar clears the selection.
 */
@Composable
internal fun WeekBars(
    weeks: List<LocalDate>,
    values: List<Double>,
    ticks: List<Double>,
    tickLabel: (Double) -> String,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
    targets: List<Double>? = null,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val axis = rememberAxis(measurer, style, ticks, tickLabel)
    val gap = with(density) { AxisGap.toPx() }
    val dates = remember(weeks, style, density) {
        // Anchored on the current week, the one people look for.
        val step = ((weeks.size + 3) / 4).coerceAtLeast(1)
        weeks.indices.reversed().step(step).map { it to measurer.measure(weeks[it].short(), style) }
    }
    val target = colors.onSurfaceVariant.copy(alpha = 0.35f)
    Canvas(
        modifier.fillMaxWidth().height(PlotHeight).semantics { contentDescription = description }
            .inspect { x, width, tap ->
                val left = axis.width + gap
                val index = ((x - left) / (width - left) * weeks.size).toInt().coerceIn(weeks.indices)
                onSelect(if (tap && index == selected) null else index)
            },
    ) {
        val left = axis.width + gap
        val top = axis.labelHeight / 2
        val bottom = size.height - axis.labelHeight - gap
        val slot = (size.width - left) / weeks.size
        val barWidth = min(slot - 2.dp.toPx(), 20.dp.toPx()).coerceAtLeast(1f)
        fun center(i: Int) = left + slot * (i + 0.5f)

        drawAxis(axis, left, top, bottom, colors.outlineVariant)
        weeks.indices.forEach { i ->
            val alpha = if (selected == null || selected == i) 1f else 0.4f
            targets?.let { drawBar(center(i), barWidth, axis.y(it[i], top, bottom), bottom, target.copy(alpha = target.alpha * alpha)) }
            drawBar(center(i), barWidth, axis.y(values[i], top, bottom), bottom, colors.primary.copy(alpha = alpha))
        }
        // Reversed order keeps the newest label when space runs out.
        var limit = Float.POSITIVE_INFINITY
        dates.forEach { (i, label) ->
            val x = (center(i) - label.size.width / 2f).coerceAtMost(size.width - label.size.width)
            if (x >= left && x + label.size.width <= limit) {
                drawText(label, topLeft = Offset(x, bottom + gap))
                limit = x - 12.dp.toPx()
            }
        }
    }
}

private fun DrawScope.drawBar(center: Float, width: Float, top: Float, bottom: Float, color: Color) {
    val height = bottom - top
    if (height <= 0f) return
    val r = CornerRadius(minOf(4.dp.toPx(), width / 2, height))
    val shape = RoundRect(Rect(center - width / 2, top, center + width / 2, bottom), topLeft = r, topRight = r)
    drawPath(Path().apply { addRoundRect(shape) }, color)
}

/** Line over real dates: a gap in training shows as a gap. [points] must be oldest first and not empty. */
@Composable
internal fun DateLine(
    points: List<MetricPoint>,
    ticks: List<Double>,
    tickLabel: (Double) -> String,
    selected: Int,
    onSelect: (Int) -> Unit,
    description: String,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val style = MaterialTheme.typography.labelSmall.copy(color = colors.onSurfaceVariant)
    val measurer = rememberTextMeasurer()
    val density = LocalDensity.current
    val axis = rememberAxis(measurer, style, ticks, tickLabel)
    val gap = with(density) { AxisGap.toPx() }
    // Keeps the outermost dots and their ring clear of the labels and the edge.
    val inset = with(density) { 8.dp.toPx() }
    val first = points.first().date
    val span = ChronoUnit.DAYS.between(first, points.last().date)
    val fractions = remember(points) { points.map { fraction(it.date, first, span) } }
    val dates = remember(points, style, density) {
        dateTicks(first, span).map { fraction(it, first, span) to measurer.measure(if (span > 300) it.month() else it.short(), style) }
    }
    Canvas(
        modifier.fillMaxWidth().height(PlotHeight + 40.dp).semantics { contentDescription = description }
            .inspect { x, width, _ ->
                val left = axis.width + gap + inset
                val at = (x - left) / (width - inset - left)
                onSelect(fractions.indices.minBy { abs(fractions[it] - at) })
            },
    ) {
        val left = axis.width + gap
        val top = axis.labelHeight / 2 + DotRadius.toPx()
        val bottom = size.height - axis.labelHeight - gap
        fun x(fraction: Float) = left + inset + fraction * (size.width - inset - left - inset)
        fun at(i: Int) = Offset(x(fractions[i]), axis.y(points[i].value, top, bottom))

        drawAxis(axis, left, top, bottom, colors.outlineVariant)
        drawDates(dates.map { (f, label) -> x(f) to label }, left, bottom + gap)

        val focus = at(selected)
        val band = 24.dp.toPx()
        // Cut at the plot edges, or it would stick out past the grid lines at the first and last point.
        val from = maxOf(focus.x - band / 2, left)
        drawRect(colors.primary.copy(alpha = 0.12f), Offset(from, top), Size(minOf(focus.x + band / 2, size.width) - from, bottom - top))
        drawLine(colors.primary, Offset(focus.x, top), Offset(focus.x, bottom), 1.dp.toPx())

        drawSeries(points.size, colors.primary, ::at)
        // Dots only while they stay apart; on a dense line they would merge into a thick smear.
        val radius = DotRadius.toPx()
        if (points.size * radius * 4 <= size.width - left) points.indices.forEach { drawDot(at(it), radius, colors.primary, colors.surfaceContainer) }
        drawDot(focus, radius * 1.25f, colors.primary, colors.surfaceContainer)
    }
}

/** Trend shape only: no axis, so the row must state the values in text. */
@Composable
internal fun Sparkline(points: List<MetricPoint>, modifier: Modifier = Modifier) {
    val color = MaterialTheme.colorScheme.primary
    Canvas(modifier) {
        val first = points.first().date
        val span = ChronoUnit.DAYS.between(first, points.last().date)
        val lo = points.minOf { it.value }
        val range = points.maxOf { it.value } - lo
        val pad = DotRadius.toPx()
        fun at(i: Int) = Offset(
            // A single point sits at the right, where the latest value always is.
            pad + (if (span == 0L) 1f else fraction(points[i].date, first, span)) * (size.width - 2 * pad),
            if (range == 0.0) size.height / 2 else size.height - pad - ((points[i].value - lo) / range).toFloat() * (size.height - 2 * pad),
        )
        drawSeries(points.size, color, ::at)
        drawCircle(color, pad * 0.75f, at(points.lastIndex))
    }
}

private fun DrawScope.drawSeries(count: Int, color: Color, at: (Int) -> Offset) {
    if (count < 2) return
    val path = Path()
    for (i in 0 until count) at(i).let { if (i == 0) path.moveTo(it.x, it.y) else path.lineTo(it.x, it.y) }
    drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

private fun DrawScope.drawDot(center: Offset, radius: Float, color: Color, ring: Color) {
    drawCircle(ring, radius + 2.dp.toPx(), center)
    drawCircle(color, radius, center)
}

/** A single date has no span and goes to the middle. */
private fun fraction(date: LocalDate, first: LocalDate, span: Long): Float =
    if (span == 0L) 0.5f else ChronoUnit.DAYS.between(first, date).toFloat() / span

/** Up to four evenly spaced dates including both ends. */
private fun dateTicks(first: LocalDate, span: Long): List<LocalDate> {
    val parts = span.coerceIn(1, 3)
    return (0..parts).map { first.plusDays(span * it / parts) }.distinct()
}
