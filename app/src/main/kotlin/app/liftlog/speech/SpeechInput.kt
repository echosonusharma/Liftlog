package app.liftlog.speech

import java.util.Locale
import kotlinx.coroutines.flow.StateFlow

enum class SpeechError { NoMatch, NoSpeech, Busy, PermissionMissing, ModelMissing, Unsupported, Audio, Failed }

sealed interface SpeechState {
    data object Idle : SpeechState

    /** [level] is 0..1. [finishing] is set after stop, while the last words are still being worked out. */
    data class Listening(val partial: String = "", val level: Float = 0f, val finishing: Boolean = false) : SpeechState
    data class Result(val transcript: String) : SpeechState
    data class Error(val reason: SpeechError) : SpeechState
}

/** Whether the on-device English model can be used. */
sealed interface SpeechModel {
    /** Not known yet, or the recognizer cannot say. Listening is still worth trying. */
    data object Unknown : SpeechModel
    data object Available : SpeechModel
    data class Downloadable(val lastTryFailed: Boolean = false) : SpeechModel
    data class Downloading(val percent: Int? = null) : SpeechModel
    data object Unsupported : SpeechModel

    val canListen get() = this == Unknown || this == Available
}

/** Push-to-talk speech to text. Call from the main thread. */
interface SpeechInput {
    val state: StateFlow<SpeechState>
    val model: StateFlow<SpeechModel>

    fun start(biasing: List<String>)

    /** Ends listening; what was said so far still arrives as a result. */
    fun stop()

    /** Ends listening and drops what was said. */
    fun cancel()

    /** Returns to Idle once a result has been taken. */
    fun consume()
    fun downloadModel()
    fun onForeground()
    fun onBackground()
    fun destroy()
}

internal const val FALLBACK_LANGUAGE = "en-US"

/** Built by hand because toLanguageTag() can carry extensions such as "-u-mu-celsius" that recognizers don't list. */
internal fun preferredLanguage(locale: Locale): String =
    if (locale.language == "en" && locale.country.isNotEmpty()) "en-${locale.country}" else FALLBACK_LANGUAGE

/** A usable model beats a closer locale that would first need a download. */
internal fun chooseModel(
    preferred: String,
    installed: List<String>,
    pending: List<String>,
    supported: List<String>,
): Pair<String, SpeechModel> {
    fun find(tags: List<String>) = listOf(preferred, FALLBACK_LANGUAGE).firstNotNullOfOrNull { wanted ->
        tags.firstOrNull { it.replace('_', '-').equals(wanted, ignoreCase = true) }
    }
    find(installed)?.let { return it to SpeechModel.Available }
    find(pending)?.let { return it to SpeechModel.Downloading() }
    find(supported)?.let { return it to SpeechModel.Downloadable() }
    return preferred to SpeechModel.Unsupported
}
