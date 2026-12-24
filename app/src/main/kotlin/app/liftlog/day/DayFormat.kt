package app.liftlog.day

import android.text.format.DateFormat
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import java.math.BigDecimal
import java.math.RoundingMode
import java.time.Duration
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

// The app's copy is English only, so dates are too, whatever the device language.
private val shortDate = DateTimeFormatter.ofPattern("EEE d MMM", Locale.ENGLISH)
private val longDate = DateTimeFormatter.ofPattern("EEEE d MMMM", Locale.ENGLISH)
private val longDateWithYear = DateTimeFormatter.ofPattern("EEEE d MMMM yyyy", Locale.ENGLISH)

fun shortDate(date: LocalDate): String = shortDate.format(date)

fun longDate(date: LocalDate, today: LocalDate): String =
    (if (date.year == today.year) longDate else longDateWithYear).format(date)

fun formatTime(time: LocalTime, is24Hour: Boolean): String =
    DateTimeFormatter.ofPattern(if (is24Hour) "HH:mm" else "h:mm a", Locale.ENGLISH).format(time)

@Composable
fun rememberIs24Hour(): Boolean {
    val context = LocalContext.current
    return remember(context, LocalConfiguration.current) { DateFormat.is24HourFormat(context) }
}

fun plural(count: Int, singular: String): String = if (count == 1) "1 $singular" else "$count ${singular}s"

fun formatKg(kg: Double): String =
    BigDecimal.valueOf(kg).setScale(2, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString()

fun formatVolume(kg: Double): String = String.format(Locale.ENGLISH, "%,d", Math.round(kg))

fun formatDuration(duration: Duration): String {
    val minutes = duration.toMinutes()
    return when {
        minutes < 1 -> "<1 min"
        minutes < 60 -> "$minutes min"
        minutes % 60 == 0L -> "${minutes / 60} h"
        else -> "${minutes / 60} h ${minutes % 60} min"
    }
}

fun formatSeconds(seconds: Int): String = when {
    seconds < 60 -> "$seconds s"
    seconds % 60 == 0 -> "${seconds / 60} min"
    else -> "${seconds / 60} min ${seconds % 60} s"
}

/** Running clock: "4:07", "1:04:07". */
fun formatElapsed(duration: Duration): String {
    // The wall clock can be set back during a session.
    val s = duration.seconds.coerceAtLeast(0)
    return if (s < 3600) "%d:%02d".format(Locale.ENGLISH, s / 60, s % 60)
    else "%d:%02d:%02d".format(Locale.ENGLISH, s / 3600, s / 60 % 60, s % 60)
}
