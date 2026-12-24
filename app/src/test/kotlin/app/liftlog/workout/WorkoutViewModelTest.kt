package app.liftlog.workout

import app.liftlog.core.ExerciseKind
import app.liftlog.core.parse.ParsedExercise
import app.liftlog.core.parse.ParsedSet
import app.liftlog.core.parse.ParsedUtterance
import app.liftlog.core.parse.SetCorrection
import app.liftlog.data.DatedSet
import app.liftlog.data.ExerciseEntity
import app.liftlog.data.SessionEntity
import app.liftlog.data.SessionWithSets
import app.liftlog.data.SetEntity
import app.liftlog.data.VoiceNoteEntity
import app.liftlog.data.WorkoutDao
import app.liftlog.data.WorkoutRepository
import app.liftlog.speech.SpeechInput
import app.liftlog.speech.SpeechModel
import app.liftlog.speech.SpeechState
import java.time.Instant
import java.time.LocalDate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class WorkoutViewModelTest {
    private val dispatcher = UnconfinedTestDispatcher()
    private val dao = FakeDao()
    private val speech = FakeSpeech()
    private val replies = mutableMapOf<String, ParsedUtterance>()

    @Before fun setUp() = Dispatchers.setMain(dispatcher)
    @After fun tearDown() = Dispatchers.resetMain()

    private fun viewModel() = WorkoutViewModel(WorkoutRepository(dao), speech, dispatcher) { _, text, _ ->
        replies[text] ?: ParsedUtterance(text)
    }

    private fun bench(reps: Int) = ParsedUtterance("", listOf(ParsedExercise(1, "bench", listOf(ParsedSet(reps, 60.0)))))

    @Test fun `opens one session and resumes it next time`() {
        viewModel()
        viewModel()
        assertEquals(1, dao.sessions.value.size)
    }

    @Test fun `spoken note is logged only after saving`() {
        replies["a"] = bench(10)
        val vm = viewModel()
        speech.state.value = SpeechState.Result("a")
        assertEquals(SpeechState.Idle, speech.state.value)
        assertEquals(listOf(false), dao.notes.map { it.accepted })
        assertTrue(dao.sets.value.isEmpty())

        vm.save()
        assertNull(vm.draft.value)
        assertEquals(listOf(10), dao.sets.value.map { it.reps })
        assertEquals(listOf(true), dao.notes.map { it.accepted })
        assertEquals("Bench Press", vm.workout.value!!.exercises.single().def.name)
    }

    @Test fun `a note arriving during another entry waits its turn`() {
        replies["a"] = bench(10)
        replies["b"] = bench(5)
        val vm = viewModel()
        vm.onTranscript("a")
        vm.onTranscript("b")
        assertEquals("a", vm.draft.value!!.transcript)
        vm.save()
        assertEquals("b", vm.draft.value!!.transcript)
        vm.closeDraft()
        assertNull(vm.draft.value)
        assertEquals(listOf(true, false), dao.notes.map { it.accepted })
    }

    @Test fun `correction updates the last set`() {
        replies["a"] = bench(10)
        replies["fix"] = ParsedUtterance("fix", correction = SetCorrection(ParsedSet(reps = 8)))
        val vm = viewModel()
        vm.onTranscript("a")
        vm.save()
        vm.onTranscript("fix")
        vm.save()
        assertEquals(listOf(8 to 60.0), dao.sets.value.map { it.reps to it.weightKg })
    }

    @Test fun `failed save keeps only what is not logged yet`() {
        replies["two"] = ParsedUtterance(
            "two",
            listOf(ParsedExercise(1, "bench", listOf(ParsedSet(10))), ParsedExercise(2, "squat", listOf(ParsedSet(5)))),
        )
        val vm = viewModel()
        vm.onTranscript("two")
        dao.failInsertFor = 2
        vm.save()
        assertTrue(vm.saveFailed.value)
        assertEquals(listOf(2L), vm.draft.value!!.exercises.map { it.exerciseId })
        dao.failInsertFor = null
        vm.save()
        assertNull(vm.draft.value)
        assertEquals(listOf(1L, 2L), dao.sets.value.map { it.exerciseId })
    }

    @Test fun `parser crash still shows the transcript`() {
        val vm = WorkoutViewModel(WorkoutRepository(dao), speech, dispatcher) { _, _, _ -> error("boom") }
        vm.onTranscript("hello")
        assertEquals("hello", vm.draft.value!!.transcript)
        assertTrue(vm.draft.value!!.isEmpty)
    }

    @Test fun `manual entry can create an exercise`() {
        val vm = viewModel()
        vm.openPicker(PickerTarget.NewExercise)
        vm.createExercise("Farmer's Walk", "Core", ExerciseKind.DURATION)
        assertNull(vm.picker.value)
        val id = dao.exerciseList.value.last().id
        assertEquals(id, vm.draft.value!!.exercises.single().exerciseId)
        assertFalse(vm.saving.value)
    }

    @Test fun `closes when finished and when discarded`() {
        val first = viewModel()
        first.finish()
        assertTrue(first.closed.value)
        assertNotNull(dao.sessions.value.single().endedAt)

        val second = viewModel()
        assertFalse(second.closed.value)
        second.discard()
        assertTrue(second.closed.value)
        assertEquals(1, dao.sessions.value.size)
    }

    @Test fun `does not listen while an entry is open`() {
        val vm = viewModel()
        vm.onTranscript("nothing")
        vm.startListening()
        assertEquals(0, speech.starts)
        vm.tryAgain()
        vm.startListening()
        assertEquals(1, speech.starts)
    }
}

private class FakeSpeech : SpeechInput {
    override val state = MutableStateFlow<SpeechState>(SpeechState.Idle)
    override val model = MutableStateFlow<SpeechModel>(SpeechModel.Available)
    var starts = 0
    override fun start(biasing: List<String>) { starts++ }
    override fun stop() = Unit
    override fun cancel() = Unit
    override fun consume() { state.value = SpeechState.Idle }
    override fun downloadModel() = Unit
    override fun onForeground() = Unit
    override fun onBackground() = Unit
    override fun destroy() = Unit
}

private class FakeDao : WorkoutDao {
    val exerciseList = MutableStateFlow(
        listOf(
            ExerciseEntity(1, "Bench Press", emptyList(), "Chest", ExerciseKind.WEIGHT_REPS),
            ExerciseEntity(2, "Squat", emptyList(), "Legs", ExerciseKind.WEIGHT_REPS),
        ),
    )
    val sessions = MutableStateFlow<List<SessionEntity>>(emptyList())
    val sets = MutableStateFlow<List<SetEntity>>(emptyList())
    val notes = mutableListOf<VoiceNoteEntity>()
    var failInsertFor: Long? = null
    private var nextId = 100L

    override fun exercises(): Flow<List<ExerciseEntity>> = exerciseList
    override suspend fun insertExercise(e: ExerciseEntity): Long = (nextId++).also { exerciseList.value += e.copy(id = it) }
    override fun sessions(from: LocalDate, to: LocalDate) = sessions
    override fun sessionsOn(date: LocalDate): Flow<List<SessionWithSets>> = flowOf(emptyList())
    override fun active(): Flow<SessionWithSets?> = combine(sessions, sets) { all, s ->
        all.find { it.endedAt == null }?.let { open -> SessionWithSets(open, s.filter { it.sessionId == open.id }) }
    }
    override suspend fun activeNow(): SessionWithSets? = active().first()
    override suspend fun allNotes(): List<VoiceNoteEntity> = notes
    override suspend fun allSessions(): List<SessionWithSets> = emptyList()
    override fun finishedSets(): Flow<List<DatedSet>> = flowOf(emptyList())
    override suspend fun lastPerformance(exerciseId: Long): List<SetEntity> = emptyList()
    override suspend fun insertSession(s: SessionEntity): Long = (nextId++).also { sessions.value += s.copy(id = it) }
    override suspend fun endSession(id: Long, at: Instant) {
        sessions.value = sessions.value.map { if (it.id == id) it.copy(endedAt = at) else it }
    }
    override suspend fun deleteSession(id: Long) { sessions.value = sessions.value.filterNot { it.id == id } }
    override suspend fun insertSets(sets: List<SetEntity>) {
        check(sets.none { it.exerciseId == failInsertFor }) { "disk full" }
        this.sets.value += sets.map { it.copy(id = nextId++) }
    }
    override suspend fun updateSet(set: SetEntity) { sets.value = sets.value.map { if (it.id == set.id) set else it } }
    override suspend fun deleteSet(id: Long) { sets.value = sets.value.filterNot { it.id == id } }
    override suspend fun insertNote(n: VoiceNoteEntity): Long = (nextId++).also { notes += n.copy(id = it) }
    override suspend fun acceptNote(id: Long) { notes.replaceAll { if (it.id == id) it.copy(accepted = true) else it } }
}
