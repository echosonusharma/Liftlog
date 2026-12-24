package app.liftlog.calendar

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.liftlog.core.schedule.DayState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

fun DayOfWeek.shortName(): String = getDisplayName(TextStyle.SHORT, Locale.ENGLISH)

/**
 * One date. Fill and mark tell the state, an outer ring the selection, and an inverted
 * number today, so the three can be combined and none relies on colour alone.
 */
@Composable
fun RowScope.DayCell(
    date: LocalDate,
    mark: DayMark?,
    today: LocalDate,
    selected: Boolean,
    is24Hour: Boolean,
    showWeekday: Boolean,
    onSelect: (LocalDate) -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.small
    val state = mark?.state
    val description = describeDay(date, today, mark, is24Hour)
    val fill = when {
        state == DayState.DONE -> colors.primary
        showWeekday -> colors.surfaceContainer
        else -> Color.Transparent
    }
    val content = when (state) {
        DayState.DONE -> colors.onPrimary
        DayState.MISSED -> colors.onSurfaceVariant
        else -> colors.onSurface
    }
    // The clickable cell spans the full column: seven of them only just reach 48dp on a 360dp screen.
    Box(
        Modifier.weight(1f).heightIn(min = 48.dp).clip(MaterialTheme.shapes.medium)
            .selectable(selected) { onSelect(date) }
            .semantics { contentDescription = description }
            .then(if (selected) Modifier.border(2.dp, colors.onSurface, MaterialTheme.shapes.medium) else Modifier)
            .padding(4.dp),
        propagateMinConstraints = true,
    ) {
        Column(
            Modifier.clip(shape).background(fill)
                .then(if (state == DayState.PLANNED) Modifier.border(1.5.dp, colors.primary, shape) else Modifier)
                .padding(vertical = if (showWeekday) 8.dp else 3.dp)
                .clearAndSetSemantics {},
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(if (showWeekday) 4.dp else 0.dp),
        ) {
            if (showWeekday) Text(
                date.dayOfWeek.shortName(), maxLines = 1, softWrap = false,
                style = MaterialTheme.typography.labelSmall,
                color = if (state == DayState.DONE) colors.onPrimary else colors.onSurfaceVariant,
            )
            DateNumber(date.dayOfMonth, isToday = date == today, content, inverse = if (state == DayState.DONE) colors.primary else colors.surface)
            StateMark(state, content)
        }
    }
}

@Composable
private fun DateNumber(day: Int, isToday: Boolean, color: Color, inverse: Color) {
    // Sized from text so that two digits still fit in the circle at large font scales.
    val size = with(LocalDensity.current) { 25.sp.toDp() }
    Box(
        Modifier.size(size).then(if (isToday) Modifier.background(color, CircleShape) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            day.toString(), maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Medium,
            color = if (isToday) inverse else color,
        )
    }
}

/** Always takes the same space, so cells do not resize when their state arrives. */
@Composable
fun StateMark(state: DayState?, color: Color) = Box(Modifier.size(14.dp), contentAlignment = Alignment.Center) {
    when (state) {
        DayState.DONE -> Icon(Icons.Outlined.Check, contentDescription = null, tint = color)
        DayState.MISSED -> Icon(Icons.Outlined.Close, contentDescription = null, tint = color)
        DayState.PLANNED -> Box(Modifier.size(6.dp).background(MaterialTheme.colorScheme.primary, CircleShape))
        DayState.REST, null -> Unit
    }
}

@Composable
fun WeekdayRow(modifier: Modifier = Modifier) = Row(modifier.fillMaxWidth().clearAndSetSemantics {}) {
    DayOfWeek.entries.forEach {
        Text(
            it.shortName(), Modifier.weight(1f), textAlign = TextAlign.Center, maxLines = 1, softWrap = false,
            style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
