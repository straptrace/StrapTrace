package io.github.straptrace.app

import android.content.Context
import androidx.core.content.edit
import io.github.straptrace.app.core.RecordingLength
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeChoice(val label: String) { SYSTEM("Match phone"), LIGHT("Light"), DARK("Dark") }

data class Settings(
    /** Opens technical details without asking, for people who always want them. */
    val advanced: Boolean = false,
    /** After the first connection, connecting skips the page about wearing the strap. */
    val hasConnected: Boolean = false,
    val length: RecordingLength = RecordingLength.STANDARD,
    val theme: ThemeChoice = ThemeChoice.SYSTEM,
)

class SettingsStore(context: Context) {
    private val preferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    val settings = _settings.asStateFlow()

    fun save(settings: Settings) {
        _settings.value = settings
        preferences.edit {
            putBoolean("advanced", settings.advanced)
            putBoolean("hasConnected", settings.hasConnected)
            putString("length", settings.length.name)
            putString("theme", settings.theme.name)
        }
    }

    private fun read(): Settings {
        val defaults = Settings()
        val length = preferences.getString("length", null)
        val theme = preferences.getString("theme", null)
        return Settings(
            advanced = preferences.getBoolean("advanced", defaults.advanced),
            hasConnected = preferences.getBoolean("hasConnected", defaults.hasConnected),
            length = RecordingLength.entries.find { it.name == length } ?: defaults.length,
            theme = ThemeChoice.entries.find { it.name == theme } ?: defaults.theme,
        )
    }
}
