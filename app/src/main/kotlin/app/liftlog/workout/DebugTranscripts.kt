package app.liftlog.workout

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ApplicationInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.LifecycleStartEffect

private const val ACTION_DEBUG_TRANSCRIPT = "app.liftlog.DEBUG_TRANSCRIPT"

/**
 * Emulators have no usable microphone, so debug builds accept a transcript by broadcast:
 * `adb shell "am broadcast -a app.liftlog.DEBUG_TRANSCRIPT --es text 'bench press 3 sets of 10'"`.
 * Never registered in release builds, where any app could otherwise send one.
 */
@Composable
fun DebugTranscripts(onTranscript: (String) -> Unit) {
    val context = LocalContext.current
    if (context.applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE == 0) return
    val deliver by rememberUpdatedState(onTranscript)
    LifecycleStartEffect(context) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                intent.getStringExtra("text")?.let(deliver)
            }
        }
        context.registerReceiver(receiver, IntentFilter(ACTION_DEBUG_TRANSCRIPT), Context.RECEIVER_EXPORTED)
        onStopOrDispose { context.unregisterReceiver(receiver) }
    }
}
