package app.liftlog.workout

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.liftlog.core.ExerciseDef
import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParsedUtterance
import app.liftlog.core.parse.WorkoutParser
import app.liftlog.data.SetEntity
import app.liftlog.data.WorkoutRepository
import app.liftlog.speech.SpeechInput
import app.liftlog.speech.SpeechState
import java.time.Instant
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

data class LoggedExercise(val def: ExerciseDef, val sets: List<SetEntity>, val last: List<SetEntity>)

data class WorkoutUi(val startedAt: Instant, val exercises: List<LoggedExercise>) {
    val sets get() = exercises.flatMap { it.sets }
}

sealed interface PickerTarget {
    data object NewExercise : PickerTarget
    data class Change(val exerciseKey: Int) : PickerTarget
}

typealias ParseTranscript = (catalog: List<ExerciseDef>, transcript: String, contextExerciseId: Long?) -> ParsedUtterance

class WorkoutViewModel(
    private val repo: WorkoutRepository,
    val speech: SpeechInput,
    private val background: CoroutineDispatcher = Dispatchers.Default,
    private val parse: ParseTranscript = { catalog, text, context -> WorkoutParser(catalog).parse(text, context) },
) : ViewModel() {
    private class Note(val id: Long, val transcript: String)

    // Here rather than in the UI so it runs once per visit, not on recomposition or rotation.
    private val sessionId = viewModelScope.async { repo.startOrResume() }

    val catalog: StateFlow<List<ExerciseDef>> = repo.exercises.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _workout = MutableStateFlow<WorkoutUi?>(null)
    val workout: StateFlow<WorkoutUi?> = _workout.asStateFlow()

    /** The session was finished or discarded, here or elsewhere. */
    private val _closed = MutableStateFlow(false)
    val closed: StateFlow<Boolean> = _closed.asStateFlow()

    private val _draft = MutableStateFlow<Draft?>(null)
    val draft: StateFlow<Draft?> = _draft.asStateFlow()

    private val _picker = MutableStateFlow<PickerTarget?>(null)
    val picker: StateFlow<PickerTarget?> = _picker.asStateFlow()

    private val _saving = MutableStateFlow(false)
    val saving: StateFlow<Boolean> = _saving.asStateFlow()

    private val _saveFailed = MutableStateFlow(false)
    val saveFailed: StateFlow<Boolean> = _saveFailed.asStateFlow()

    /** Transcripts that arrived while another entry was open. */
    private val waiting = ArrayDeque<Note>()
    private val showingNote = Mutex()

    private val lastPerformances = MutableStateFlow<Map<Long, List<SetEntity>>>(emptyMap())

    init {
        viewModelScope.launch {
            val id = sessionId.await()
            combine(repo.active, repo.exercises, lastPerformances) { active, defs, last -> Triple(active, defs, last) }
                .collect { (active, defs, last) ->
                    if (active == null || active.session.id != id) {
                        speech.cancel()
                        _closed.value = true
                        return@collect
                    }
                    val byExercise = active.sets.sortedBy { it.id }.groupBy { it.exerciseId }
                    _workout.value = WorkoutUi(
                        active.session.startedAt,
                        byExercise.mapNotNull { (exerciseId, sets) ->
                            defs.find { it.id == exerciseId }?.let { LoggedExercise(it, sets, last[exerciseId].orEmpty()) }
                        },
                    )
                    val unknown = byExercise.keys - last.keys
                    if (unknown.isNotEmpty()) {
                        val loaded = unknown.associateWith { repo.lastPerformance(it) }
                        lastPerformances.update { it + loaded }
                    }
                }
        }
        viewModelScope.launch {
            speech.state.collect {
                if (it is SpeechState.Result) {
                    speech.consume()
                    onTranscript(it.transcript)
                } else if (it is SpeechState.Error) {
                    // "Try again" may have been chosen with another note still waiting.
                    showNextNote()
                }
            }
        }
    }

    // Voice

    fun startListening() {
        if (_draft.value != null || _picker.value != null) return
        speech.start(catalog.value.let { all -> all.map { it.name } + all.flatMap { it.aliases } }.distinct())
    }

    fun onTranscript(transcript: String) {
        if (transcript.isBlank()) return
        viewModelScope.launch {
            val id = sessionId.await()
            if (_closed.value) return@launch
            waiting += Note(repo.saveNote(id, transcript), transcript)
            showNextNote()
        }
    }

    private suspend fun showNextNote() = showingNote.withLock {
        if (_draft.value != null || _picker.value != null) return@withLock
        val note = waiting.firstOrNull() ?: return@withLock
        val defs = repo.exercises.first()
        val lastSet = repo.active.first()?.sets?.maxByOrNull { it.id }
        val parsed = withContext(background) {
            // The words are the user's; a parser failure must still leave them something to work from.
            runCatching { parse(defs, note.transcript, lastSet?.exerciseId) }.getOrElse { ParsedUtterance(note.transcript) }
        }
        // The user may have opened manual entry meanwhile; the note then waits for its turn.
        if (_draft.value == null && _picker.value == null) {
            waiting.removeFirst()
            _draft.value = draftFromUtterance(parsed.copy(transcript = note.transcript), note.id, lastSet, defs)
        }
    }

    // Entry sheet

    fun editDraft(change: Draft.() -> Draft) {
        if (!_saving.value) _draft.update { it?.change() }
    }

    fun openSet(set: SetEntity) {
        val def = catalog.value.find { it.id == set.exerciseId } ?: return
        if (_draft.value == null) _draft.value = draftForSet(set, def)
    }

    fun closeDraft() {
        if (_saving.value) return
        clearDraft()
        viewModelScope.launch { showNextNote() }
    }

    /** Drops an unrecognised note's sheet so the user can speak again. */
    fun tryAgain() {
        clearDraft()
    }

    private fun clearDraft() {
        _draft.value = null
        _saveFailed.value = false
    }

    fun save() {
        val draft = _draft.value ?: return
        val defs = catalog.value
        if (_saving.value || draft.missing(defs).isNotEmpty()) return
        _saving.value = true
        viewModelScope.launch {
            val done = mutableSetOf<Int>()
            var corrected = false
            val result = runCatching {
                // Leaving the screen mid-save must not log half an entry.
                withContext(NonCancellable) {
                    val id = sessionId.await()
                    draft.correction?.let { repo.updateSet(it.applied()) }
                    corrected = true
                    draft.exercises.forEach { ex ->
                        val def = defs.first { it.id == ex.exerciseId }
                        repo.addSets(id, def.id, ex.sets.map { it.toParsed(def.kind) })
                        done += ex.key
                    }
                    draft.noteId?.let { repo.acceptNote(it) }
                }
            }
            _saving.value = false
            if (result.isSuccess) {
                closeDraft()
            } else {
                // Keep only what is not logged yet, so saving again cannot duplicate sets.
                _draft.value = draft.copy(
                    exercises = draft.exercises.filterNot { it.key in done },
                    correction = draft.correction.takeUnless { corrected },
                )
                _saveFailed.value = true
            }
        }
    }

    fun deleteSet(set: SetEntity) {
        viewModelScope.launch {
            repo.deleteSet(set.id)
            closeDraft()
        }
    }

    // Exercise picker

    fun openPicker(target: PickerTarget) {
        _picker.value = target
    }

    fun closePicker() {
        _picker.value = null
        viewModelScope.launch { showNextNote() }
    }

    fun choose(exerciseId: Long) {
        val target = _picker.value ?: return
        viewModelScope.launch {
            val last = repo.lastPerformance(exerciseId)
            // A second tap while loading finds the picker already closed.
            if (_picker.value != target) return@launch
            when (target) {
                PickerTarget.NewExercise -> _draft.value = (_draft.value ?: Draft()).addExercise(exerciseId, last)
                is PickerTarget.Change -> editDraft { changeExercise(target.exerciseKey, exerciseId, last) }
            }
            _picker.value = null
        }
    }

    fun createExercise(name: String, muscleGroup: String, kind: ExerciseKind) {
        if (name.isBlank() || _saving.value) return
        _saving.value = true
        viewModelScope.launch {
            val id = findByName(catalog.value, name)?.id ?: repo.addExercise(name, muscleGroup, kind)
            // The sheet looks the exercise up by id, so wait until the catalog has it.
            catalog.first { all -> all.any { it.id == id } }
            _saving.value = false
            choose(id)
        }
    }

    // Session

    fun finish() = endSession { repo.finish(it) }

    fun discard() = endSession { repo.discard(it) }

    private fun endSession(end: suspend (Long) -> Unit) {
        speech.cancel()
        viewModelScope.launch { withContext(NonCancellable) { end(sessionId.await()) } }
    }

    override fun onCleared() = speech.destroy()
}
