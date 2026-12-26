package com.fileflow.core.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore(name = "fileflow_settings")

/** Preferências do usuário. */
data class AppSettings(
    /** "dark" | "light" | "auto" — escuro é o padrão. */
    val themeMode: String = "dark",
    /** "system" | "pt-BR" | "en" | "es". */
    val language: String = "system",
    /** Nome do aparelho; nulo usa o modelo do aparelho. */
    val deviceName: String? = null,
    /** Tree URI da pasta de destino escolhida (SAF); nulo usa o padrão. */
    val destinationUri: String? = null,
    /** "ASK" | "RENAME" | "OVERWRITE" | "SKIP". */
    val duplicatePolicy: String = "ASK",
    /** Aceitar automaticamente transferências de dispositivos confiáveis. */
    val autoAcceptTrusted: Boolean = true,
)

/** Persistência de preferências via DataStore. */
class SettingsStore(private val context: Context) {

    private object Keys {
        val THEME = stringPreferencesKey("theme_mode")
        val LANGUAGE = stringPreferencesKey("language")
        val DEVICE_NAME = stringPreferencesKey("device_name")
        val DESTINATION = stringPreferencesKey("destination_uri")
        val DUPLICATES = stringPreferencesKey("duplicate_policy")
        val AUTO_ACCEPT = booleanPreferencesKey("auto_accept_trusted")
    }

    val settings: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            themeMode = p[Keys.THEME] ?: "dark",
            language = p[Keys.LANGUAGE] ?: "system",
            deviceName = p[Keys.DEVICE_NAME],
            destinationUri = p[Keys.DESTINATION],
            duplicatePolicy = p[Keys.DUPLICATES] ?: "ASK",
            autoAcceptTrusted = p[Keys.AUTO_ACCEPT] ?: true,
        )
    }

    suspend fun current(): AppSettings = settings.first()

    suspend fun setThemeMode(value: String) = edit { it[Keys.THEME] = value }
    suspend fun setLanguage(value: String) = edit { it[Keys.LANGUAGE] = value }
    suspend fun setDeviceName(value: String?) = edit {
        if (value.isNullOrBlank()) it.remove(Keys.DEVICE_NAME) else it[Keys.DEVICE_NAME] = value
    }
    suspend fun setDestinationUri(value: String?) = edit {
        if (value.isNullOrBlank()) it.remove(Keys.DESTINATION) else it[Keys.DESTINATION] = value
    }
    suspend fun setDuplicatePolicy(value: String) = edit { it[Keys.DUPLICATES] = value }
    suspend fun setAutoAcceptTrusted(value: Boolean) = edit { it[Keys.AUTO_ACCEPT] = value }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        context.dataStore.edit { block(it) }
    }
}
