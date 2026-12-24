package app.liftlog.settings

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn

val SNOOZE_CHOICES = listOf(5, 10, 15, 30)

data class Settings(val reminders: Boolean = true, val snoozeMinutes: Int = 10)

class SettingsStore(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)

    val settings: Flow<Settings> = callbackFlow {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ -> trySend(current()) }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        send(current())
        awaitClose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }.conflate().distinctUntilChanged().flowOn(Dispatchers.IO)

    fun current(): Settings {
        val default = Settings()
        return Settings(
            reminders = prefs.getBoolean("reminders", default.reminders),
            snoozeMinutes = prefs.getInt("snoozeMinutes", default.snoozeMinutes),
        )
    }

    fun setReminders(on: Boolean) = prefs.edit { putBoolean("reminders", on) }
    fun setSnoozeMinutes(minutes: Int) = prefs.edit { putInt("snoozeMinutes", minutes) }
}
