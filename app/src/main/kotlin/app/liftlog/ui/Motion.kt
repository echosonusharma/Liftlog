package app.liftlog.ui

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.slideOutVertically
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue

/** All movement in the app. Leaving is quicker than arriving, and nothing takes over 200 ms. */
object Motion {
    const val IN = 200
    const val OUT = 140
    private const val SWAP = 70

    fun <T> arrive() = tween<T>(IN, easing = FastOutSlowInEasing)
    fun <T> leave() = tween<T>(OUT, easing = FastOutSlowInEasing)

    val fadeIn: EnterTransition = fadeIn(arrive())
    val fadeOut: ExitTransition = fadeOut(leave())

    /** Between screens the old one goes first; shown together, their text would ghost over each other. */
    val screenIn: EnterTransition = fadeIn(tween(IN - SWAP, delayMillis = SWAP))
    val screenOut: ExitTransition = fadeOut(tween(SWAP))

    /** Opening a screen moves in from the right, going back returns that way. */
    val push: EnterTransition = screenIn + slideInHorizontally(arrive()) { it / 10 }
    val pop: ExitTransition = screenOut + slideOutHorizontally(leave()) { it / 10 }

    /** Sheets stay solid and travel their full height; only the backdrop fades. */
    val sheetIn: EnterTransition = slideInVertically(arrive()) { it }
    val sheetOut: ExitTransition = slideOutVertically(leave()) { it }
}

/** The last non-null value, so that something closing still has content while it fades out. */
@Composable
fun <T : Any> rememberLast(value: T?): T? {
    var last by remember { mutableStateOf(value) }
    if (value != null && value != last) last = value
    return value ?: last
}
