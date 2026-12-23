package com.doodleflow.core.data.repository

import android.content.Context
import android.content.SharedPreferences
import com.doodleflow.core.domain.repository.SettingsRepository
import com.doodleflow.core.model.AppSettings
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import javax.inject.Singleton
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.updateAndGet

/** Settings are read synchronously at startup so the first frame already has the right theme. */
@Singleton
class PreferencesSettingsRepository @Inject constructor(@ApplicationContext context: Context) : SettingsRepository {
    private val preferences: SharedPreferences = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _settings = MutableStateFlow(read())
    override val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    override fun update(transform: (AppSettings) -> AppSettings) {
        val updated = _settings.updateAndGet(transform)
        preferences.edit()
            .putString(THEME, updated.themeMode.name)
            .putString(NAME, updated.displayName)
            .putString(SPEED, updated.drawingSpeed.name)
            .apply { updated.shareUsage?.let { putBoolean(SHARE_USAGE, it) } }
            .apply()
    }

    private fun read(): AppSettings {
        val defaults = AppSettings()
        return AppSettings(
            themeMode = enumOrDefault(THEME, defaults.themeMode),
            displayName = preferences.getString(NAME, null) ?: defaults.displayName,
            drawingSpeed = enumOrDefault(SPEED, defaults.drawingSpeed),
            shareUsage = if (preferences.contains(SHARE_USAGE)) preferences.getBoolean(SHARE_USAGE, false) else null,
        )
    }

    private inline fun <reified T : Enum<T>> enumOrDefault(key: String, default: T): T =
        enumValues<T>().firstOrNull { it.name == preferences.getString(key, null) } ?: default

    private companion object {
        const val THEME = "theme"
        const val NAME = "display_name"
        const val SHARE_USAGE = "share_usage"
        const val SPEED = "drawing_speed"
    }
}
