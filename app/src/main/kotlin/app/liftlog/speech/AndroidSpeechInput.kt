package app.liftlog.speech

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.speech.ModelDownloadListener
import android.speech.RecognitionListener
import android.speech.RecognitionSupport
import android.speech.RecognitionSupportCallback
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.annotation.MainThread
import java.util.Locale
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Uses only the on-device recognizer: audio must never leave the phone, so there is no network fallback. */
@MainThread
class AndroidSpeechInput(context: Context) : SpeechInput {
    private val context = context.applicationContext
    private val main = Handler(Looper.getMainLooper())
    private val supported = SpeechRecognizer.isOnDeviceRecognitionAvailable(this.context)

    private val _state = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val state: StateFlow<SpeechState> = _state.asStateFlow()
    private val _model = MutableStateFlow(if (supported) SpeechModel.Unknown else SpeechModel.Unsupported)
    override val model: StateFlow<SpeechModel> = _model.asStateFlow()

    private var recognizer: SpeechRecognizer? = null
    private var language = preferredLanguage(Locale.getDefault())
    private var destroyed = false

    /** Callbacks from an older session can arrive late; they are recognised by a stale number. */
    private var session = 0
    private var downloadAskedAt: Long? = null

    private val refreshLater = Runnable { refresh() }
    private val giveUpWaiting = Runnable { end(SpeechError.NoMatch) }

    override fun start(biasing: List<String>) {
        if (destroyed || _state.value is SpeechState.Listening) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            _state.value = SpeechState.Error(SpeechError.PermissionMissing)
            return
        }
        val r = recognizer()
        if (r == null) {
            _state.value = SpeechState.Error(SpeechError.Unsupported)
            return
        }
        main.removeCallbacks(giveUpWaiting)
        r.setRecognitionListener(Listener(++session))
        _state.value = SpeechState.Listening()
        r.startListening(
            intent()
                .putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                .putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
                .putStringArrayListExtra(RecognizerIntent.EXTRA_BIASING_STRINGS, ArrayList(biasing.take(MAX_BIASING)))
                // Lifters pause for breath mid-sentence; the default cuts them off.
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 5_000)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 4_000)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 4_000),
        )
    }

    override fun stop() {
        val now = _state.value as? SpeechState.Listening ?: return
        if (now.finishing) return
        _state.value = now.copy(level = 0f, finishing = true)
        recognizer?.stopListening()
        // Some recognizers never answer a stop; without this the screen would wait forever.
        main.postDelayed(giveUpWaiting, STOP_TIMEOUT_MS)
    }

    override fun cancel() {
        if (_state.value !is SpeechState.Listening) return
        session++
        main.removeCallbacks(giveUpWaiting)
        recognizer?.cancel()
        _state.value = SpeechState.Idle
    }

    override fun consume() {
        if (_state.value is SpeechState.Result) _state.value = SpeechState.Idle
    }

    override fun downloadModel() {
        if (destroyed) return
        val r = recognizer() ?: return
        downloadAskedAt = SystemClock.elapsedRealtime()
        _model.value = SpeechModel.Downloading()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            r.triggerModelDownload(intent(), context.mainExecutor, object : ModelDownloadListener {
                override fun onProgress(completedPercent: Int) {
                    if (!destroyed) _model.value = SpeechModel.Downloading(completedPercent)
                }

                override fun onSuccess() {
                    downloadAskedAt = null
                    refresh()
                }

                // The system will download later; polling notices when it is done.
                override fun onScheduled() = Unit

                override fun onError(error: Int) {
                    if (destroyed || error == SpeechRecognizer.ERROR_CANNOT_LISTEN_TO_DOWNLOAD_EVENTS) return
                    downloadAskedAt = null
                    main.removeCallbacks(refreshLater)
                    _model.value = SpeechModel.Downloadable(lastTryFailed = true)
                }
            })
        } else {
            r.triggerModelDownload(intent())
        }
        pollSoon()
    }

    override fun onForeground() = refresh()

    override fun onBackground() {
        main.removeCallbacks(refreshLater)
        // The microphone is cut in the background; keep what was already said.
        stop()
    }

    override fun destroy() {
        destroyed = true
        session++
        main.removeCallbacksAndMessages(null)
        dropRecognizer()
        _state.value = SpeechState.Idle
    }

    private fun refresh() {
        main.removeCallbacks(refreshLater)
        if (destroyed || !supported || _state.value is SpeechState.Listening) return
        recognizer()?.checkRecognitionSupport(intent(), context.mainExecutor, object : RecognitionSupportCallback {
            override fun onSupportResult(support: RecognitionSupport) {
                if (destroyed) return
                val (tag, found) = chooseModel(
                    preferredLanguage(Locale.getDefault()),
                    support.installedOnDeviceLanguages,
                    support.pendingOnDeviceLanguages,
                    support.supportedOnDeviceLanguages,
                )
                language = tag
                onModelFound(found)
            }

            // Not every recognizer can answer. A missing model then shows up as an error when listening.
            override fun onError(error: Int) = Unit
        })
    }

    private fun onModelFound(found: SpeechModel) {
        val current = _model.value
        val justAsked = downloadAskedAt?.let { SystemClock.elapsedRealtime() - it < DOWNLOAD_GRACE_MS } == true
        when {
            // A requested download takes a while to be listed as pending.
            found is SpeechModel.Downloading || (found is SpeechModel.Downloadable && justAsked) -> {
                if (current !is SpeechModel.Downloading) _model.value = SpeechModel.Downloading()
                pollSoon()
            }
            found is SpeechModel.Downloadable && current is SpeechModel.Downloadable -> Unit
            else -> {
                downloadAskedAt = null
                _model.value = found
            }
        }
    }

    private fun pollSoon() {
        main.removeCallbacks(refreshLater)
        main.postDelayed(refreshLater, POLL_MS)
    }

    private fun recognizer(): SpeechRecognizer? {
        if (!supported) return null
        recognizer?.let { return it }
        return try {
            SpeechRecognizer.createOnDeviceSpeechRecognizer(context).also { recognizer = it }
        } catch (_: UnsupportedOperationException) {
            _model.value = SpeechModel.Unsupported
            null
        }
    }

    private fun dropRecognizer() {
        recognizer?.destroy()
        recognizer = null
    }

    private fun intent() = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        .putExtra(RecognizerIntent.EXTRA_LANGUAGE, language)
        .putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)

    private fun end(error: SpeechError?, transcript: String? = null) {
        val heard = transcript?.takeIf { it.isNotBlank() }
            ?: (_state.value as? SpeechState.Listening)?.partial?.takeIf { it.isNotBlank() }
        session++
        main.removeCallbacks(giveUpWaiting)
        // Words already heard are worth keeping even if the session broke; the user reviews them anyway.
        _state.value = if (heard != null) SpeechState.Result(heard.trim()) else SpeechState.Error(error ?: SpeechError.NoMatch)
    }

    private inner class Listener(private val id: Int) : RecognitionListener {
        private fun update(change: (SpeechState.Listening) -> SpeechState.Listening) {
            val now = _state.value
            if (id == session && now is SpeechState.Listening) _state.value = change(now)
        }

        private fun text(results: Bundle?) =
            results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()

        override fun onReadyForSpeech(params: Bundle?) = Unit
        override fun onBeginningOfSpeech() = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit

        override fun onRmsChanged(rmsdB: Float) = update {
            if (it.finishing) it else it.copy(level = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f))
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val text = text(partialResults)
            // Recognizers send empty partials between phrases; keep the last words on screen.
            if (text.isNotBlank()) update { it.copy(partial = text) }
        }

        override fun onEndOfSpeech() {
            if (id != session) return
            update { it.copy(level = 0f, finishing = true) }
            main.removeCallbacks(giveUpWaiting)
            main.postDelayed(giveUpWaiting, STOP_TIMEOUT_MS)
        }

        override fun onResults(results: Bundle?) {
            if (id == session) end(null, text(results))
        }

        override fun onError(error: Int) {
            if (id != session) return
            val reason = when (error) {
                SpeechRecognizer.ERROR_NO_MATCH -> SpeechError.NoMatch
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> SpeechError.NoSpeech
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY, SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> SpeechError.Busy
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> SpeechError.PermissionMissing
                SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> SpeechError.ModelMissing
                SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> SpeechError.Unsupported
                SpeechRecognizer.ERROR_AUDIO -> SpeechError.Audio
                else -> SpeechError.Failed
            }
            end(reason)
            when (reason) {
                SpeechError.ModelMissing -> _model.value = SpeechModel.Downloadable()
                SpeechError.Unsupported ->
                    // The closest locale may be missing while US English works.
                    if (language != FALLBACK_LANGUAGE) language = FALLBACK_LANGUAGE else _model.value = SpeechModel.Unsupported
                // A recognizer that is stuck or disconnected does not recover; the next start gets a new one.
                SpeechError.Busy, SpeechError.Failed -> dropRecognizer()
                else -> Unit
            }
        }
    }

    private companion object {
        const val MAX_BIASING = 300
        const val STOP_TIMEOUT_MS = 6_000L
        const val POLL_MS = 4_000L
        const val DOWNLOAD_GRACE_MS = 120_000L
    }
}
