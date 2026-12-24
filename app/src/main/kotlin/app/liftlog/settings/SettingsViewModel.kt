package app.liftlog.settings

import android.app.Application
import android.net.Uri
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.liftlog.container
import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

enum class ExportFormat(val mime: String, val extension: String) {
    JSON("application/json", "json"),
    CSV("text/csv", "csv"),
}

data class ExportResult(val message: String, val failed: Boolean)

class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val container = app.container
    val store = container.settings
    val weekly = container.schedule.rules.map { container.schedule.weekly() }

    var exporting by mutableStateOf(false)
        private set
    var exportResult by mutableStateOf<ExportResult?>(null)
        private set

    fun export(format: ExportFormat, to: Uri) {
        exporting = true
        exportResult = null
        viewModelScope.launch {
            exportResult = try {
                // Leaving the screen must not cut the file short.
                val count = withContext(NonCancellable + Dispatchers.IO) { write(format, to) }
                ExportResult(if (count == 1) "Exported 1 workout" else "Exported $count workouts", failed = false)
            } catch (e: Exception) {
                exportFailure(e)
            }
            exporting = false
        }
    }

    fun exportFailed(e: Exception) {
        exportResult = exportFailure(e)
    }

    private fun exportFailure(e: Exception) =
        ExportResult("Export failed: ${e.localizedMessage ?: e.javaClass.simpleName}", failed = true)

    private suspend fun write(format: ExportFormat, to: Uri): Int {
        // Exercises are only ever added, so reading them last covers every set already read.
        val sessions = container.workouts.allSessions()
        val data = ExportData(
            rules = container.schedule.rules.first(),
            overrides = container.schedule.overrides.first(),
            sessions = sessions,
            exercises = container.workouts.exercises.first(),
            notes = container.workouts.allNotes(),
        )
        val text = when (format) {
            ExportFormat.JSON -> exportJson(data, Instant.now())
            ExportFormat.CSV -> exportCsv(data)
        }
        // "wt" truncates: a shorter export over an existing file would otherwise keep its old tail.
        val stream = getApplication<Application>().contentResolver.openOutputStream(to, "wt")
            ?: throw IOException("the chosen location can't be written to")
        stream.use { it.write(text.toByteArray()) }
        return sessions.size
    }
}
