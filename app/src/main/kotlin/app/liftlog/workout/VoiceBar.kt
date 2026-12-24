package app.liftlog.workout

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Mic
import androidx.compose.material.icons.outlined.Stop
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.liftlog.speech.SpeechError
import app.liftlog.speech.SpeechModel
import app.liftlog.speech.SpeechState
import app.liftlog.ui.PrimaryButton
import app.liftlog.ui.ScreenPadding

/** Bottom bar: microphone first when voice works, manual entry first when it does not. */
@Composable
fun VoiceBar(
    state: SpeechState,
    model: SpeechModel,
    microphoneBlocked: Boolean,
    onMic: () -> Unit,
    onDownload: () -> Unit,
    onOpenSettings: () -> Unit,
    onAddExercise: () -> Unit,
) {
    Column(
        Modifier.fillMaxWidth().background(MaterialTheme.colorScheme.surfaceContainerLow)
            .navigationBarsPadding().padding(horizontal = ScreenPadding, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (!model.canListen && state !is SpeechState.Listening) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Hint(modelLine(model), Modifier.weight(1f, fill = false))
                if (model is SpeechModel.Downloadable) TextButton(onDownload) { Text("Download") }
            }
            PrimaryButton("Add exercise", onAddExercise, icon = Icons.Outlined.Add)
            return@Column
        }

        when {
            state is SpeechState.Listening && state.partial.isNotEmpty() ->
                // The newest words matter most, so a long note loses its start, not its end.
                Text(state.partial.takeLast(160), style = MaterialTheme.typography.bodyLarge, textAlign = TextAlign.Center)
            state is SpeechState.Listening -> Hint("Try \"bench press, 3 sets of 10 at 60 kilos\"")
            microphoneBlocked -> Row(verticalAlignment = Alignment.CenterVertically) {
                Hint("Microphone access is off", Modifier.weight(1f, fill = false))
                TextButton(onOpenSettings) { Text("Open settings") }
            }
            state is SpeechState.Error -> Hint(errorLine(state.reason))
        }

        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                FilledTonalButton(
                    onAddExercise,
                    Modifier.heightIn(min = 48.dp),
                    enabled = state !is SpeechState.Listening,
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                ) { Text("Add exercise", style = MaterialTheme.typography.labelMedium, textAlign = TextAlign.Center) }
            }
            MicButton(state as? SpeechState.Listening, onMic)
            Hint(
                when {
                    state !is SpeechState.Listening -> "Tap to speak"
                    state.finishing -> "One moment"
                    else -> "Tap to stop"
                },
                Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun MicButton(listening: SpeechState.Listening?, onClick: () -> Unit) {
    val level by animateFloatAsState(listening?.level ?: 0f, tween(100), label = "level")
    val halo = MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)
    Box(Modifier.size(96.dp), contentAlignment = Alignment.Center) {
        if (listening != null) Box(
            Modifier.size(72.dp).graphicsLayer {
                scaleX = 1f + level / 3
                scaleY = 1f + level / 3
            }.background(halo, CircleShape),
        )
        FilledIconButton(onClick, Modifier.size(72.dp), enabled = listening?.finishing != true, shape = CircleShape) {
            Icon(
                if (listening == null) Icons.Outlined.Mic else Icons.Outlined.Stop,
                contentDescription = if (listening == null) "Log by voice" else "Stop listening",
                modifier = Modifier.size(32.dp),
            )
        }
    }
}

@Composable
private fun Hint(text: String, modifier: Modifier = Modifier) = Text(
    text, modifier,
    style = MaterialTheme.typography.bodySmall,
    color = MaterialTheme.colorScheme.onSurfaceVariant,
    textAlign = TextAlign.Center,
)

private fun modelLine(model: SpeechModel) = when (model) {
    is SpeechModel.Downloadable ->
        if (model.lastTryFailed) "The voice download failed" else "Voice logging needs a one-time download"
    is SpeechModel.Downloading -> "Downloading voice" + (model.percent?.let { ", $it%" } ?: "")
    else -> "Voice logging isn't available on this phone"
}

private fun errorLine(reason: SpeechError) = when (reason) {
    SpeechError.NoMatch -> "Didn't catch that. Try again"
    SpeechError.NoSpeech -> "Didn't hear anything. Try again"
    SpeechError.Busy -> "Voice is busy. Try again in a moment"
    SpeechError.PermissionMissing -> "Allow the microphone to log by voice"
    SpeechError.ModelMissing -> "Voice logging needs a one-time download"
    SpeechError.Unsupported -> "This language didn't work. Try again"
    SpeechError.Audio -> "The microphone didn't work. Try again"
    SpeechError.Failed -> "Voice stopped working. Try again"
}
