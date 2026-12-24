package app.liftlog.day

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.rememberUpdatedState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import kotlinx.coroutines.delay

/** Reports the current date on every resume and when midnight passes with the screen open. */
@Composable
fun OnToday(onToday: (LocalDate) -> Unit) {
    val report by rememberUpdatedState(onToday)
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    LaunchedEffect(lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                val now = ZonedDateTime.now()
                report(now.toLocalDate())
                val midnight = now.toLocalDate().plusDays(1).atStartOfDay(now.zone)
                delay(Duration.between(now, midnight).toMillis() + 1)
            }
        }
    }
}

@Composable
fun rememberElapsed(since: Instant): Duration {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val elapsed by produceState(Duration.between(since, Instant.now()), since, lifecycle) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                value = Duration.between(since, Instant.now())
                delay(1000)
            }
        }
    }
    return elapsed
}
