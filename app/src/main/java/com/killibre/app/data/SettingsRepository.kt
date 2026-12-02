package com.killibre.app.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.io.IOException

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "killibre_settings")

class SettingsRepository(private val context: Context) {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val settingsKey = stringPreferencesKey("settings_json")
    private val logsKey = stringPreferencesKey("alert_logs_json")

    @Volatile
    private var cachedSettings: KillibreSettings? = null

    fun getCachedSettings(): KillibreSettings? = cachedSettings

    val settingsFlow: Flow<KillibreSettings> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            val raw = prefs[settingsKey]
            val parsed = if (raw == null) {
                KillibreSettings()
            } else {
                runCatching { json.decodeFromString<KillibreSettings>(raw) }
                    .getOrElse { KillibreSettings() }
            }
            cachedSettings = parsed
            parsed
        }

    val logsFlow: Flow<List<AlertLogEntry>> = context.dataStore.data
        .catch { e ->
            if (e is IOException) emit(emptyPreferences()) else throw e
        }
        .map { prefs ->
            val raw = prefs[logsKey] ?: return@map emptyList()
            runCatching { json.decodeFromString<List<AlertLogEntry>>(raw) }
                .getOrElse { emptyList() }
        }

    suspend fun getSettings(): KillibreSettings = settingsFlow.first()

    suspend fun updateSettings(transform: (KillibreSettings) -> KillibreSettings) {
        context.dataStore.edit { prefs ->
            val current = prefs[settingsKey]?.let { raw ->
                runCatching { json.decodeFromString<KillibreSettings>(raw) }
                    .getOrElse { KillibreSettings() }
            } ?: KillibreSettings()
            val updated = transform(current)
            cachedSettings = updated
            prefs[settingsKey] = json.encodeToString(updated)
        }
    }

    suspend fun updateCategoryConfig(
        category: AlertCategory,
        transform: (AlertCategoryConfig) -> AlertCategoryConfig
    ) {
        updateSettings { current ->
            val existing = current.configFor(category)
            val updatedConfig = transform(existing)
            current.copy(
                categories = current.categories + (category to updatedConfig)
            )
        }
    }

    suspend fun snoozeCategory(category: AlertCategory, minutes: Int, nowMs: Long = System.currentTimeMillis()) {
        val until = nowMs + (minutes.coerceAtLeast(1) * 60_000L)
        updateSettings { current ->
            current.copy(
                categorySnoozeUntilMs = current.categorySnoozeUntilMs + (category to until)
            )
        }
    }

    suspend fun snoozeAll(minutes: Int, nowMs: Long = System.currentTimeMillis()) {
        val until = nowMs + (minutes.coerceAtLeast(1) * 60_000L)
        updateSettings { current ->
            current.copy(globalSnoozeUntilMs = until)
        }
    }

    suspend fun clearAllSnoozes() {
        updateSettings { current ->
            current.copy(
                globalSnoozeUntilMs = 0L,
                categorySnoozeUntilMs = emptyMap()
            )
        }
    }

    suspend fun appendLog(entry: AlertLogEntry) {
        context.dataStore.edit { prefs ->
            val current = prefs[logsKey]?.let { raw ->
                runCatching { json.decodeFromString<List<AlertLogEntry>>(raw) }
                    .getOrElse { emptyList() }
            } ?: emptyList()
            val updated = (listOf(entry) + current).take(MAX_LOG_ENTRIES)
            prefs[logsKey] = json.encodeToString(updated)
        }
    }

    suspend fun clearLogs() {
        context.dataStore.edit { prefs ->
            prefs.remove(logsKey)
        }
    }

    companion object {
        private const val MAX_LOG_ENTRIES = 100
    }
}
