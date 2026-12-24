package app.liftlog.settings

import java.time.DayOfWeek
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.time.format.TextStyle
import java.util.Locale

/** "Mon, Wed, Fri at 18:00"; days with another time follow after a semicolon. */
fun scheduleSummary(weekly: Map<DayOfWeek, LocalTime>, time: DateTimeFormatter): String =
    if (weekly.isEmpty()) "No days chosen yet"
    else weekly.toSortedMap().entries.groupBy({ it.value }, { it.key }).entries.joinToString("; ") { (at, days) ->
        "${days.joinToString(", ") { it.getDisplayName(TextStyle.SHORT, Locale.ENGLISH) }} at ${time.format(at)}"
    }
