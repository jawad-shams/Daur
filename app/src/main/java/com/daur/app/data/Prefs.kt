package com.daur.app.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json

/** Settings live as one JSON value in shared preferences file "daur" (included in Google's backup). */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("daur", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true }

    private val _state = MutableStateFlow(read())
    val state: StateFlow<Settings> = _state.asStateFlow()
    val now: Settings get() = _state.value

    private fun read(): Settings {
        val raw = sp.getString(KEY, null) ?: return Settings()
        return try {
            json.decodeFromString(Settings.serializer(), raw)
        } catch (e: Exception) {
            Settings()
        }
    }

    fun update(block: (Settings) -> Settings) {
        val next = block(_state.value)
        if (next == _state.value) return
        _state.value = next
        sp.edit().putString(KEY, json.encodeToString(Settings.serializer(), next)).apply()
    }

    fun toJson(): String = json.encodeToString(Settings.serializer(), _state.value)

    /** Restore settings from a backup, keeping this phone's setup state. */
    fun restoreFrom(raw: String) {
        val s = try {
            json.decodeFromString(Settings.serializer(), raw)
        } catch (e: Exception) {
            return
        }
        // Keep this phone's own setup and Google sign-in; take everything else from the backup.
        update { cur ->
            s.copy(
                onboarded = cur.onboarded || s.onboarded,
                driveEmail = cur.driveEmail,
                driveLastMs = cur.driveLastMs,
                driveStatus = cur.driveStatus,
            )
        }
    }

    private companion object {
        const val KEY = "settings"
    }
}
