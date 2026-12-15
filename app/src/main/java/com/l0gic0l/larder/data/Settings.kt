package com.l0gic0l.larder.data

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.dataStore by preferencesDataStore("settings")

enum class ThemeMode(val label: String) { SYSTEM("System"), LIGHT("Light"), DARK("Dark") }

data class AppSettings(
    val modelId: String = "",
    val useGpu: Boolean = false,
    val useAi: Boolean = true,
    val remindDays: Int = 2,
    val reminderHour: Int = 8,
    val dynamicColor: Boolean = true,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val downloadId: Long = -1,
    val downloadModelId: String = "",
    val onboarded: Boolean = false,
    /** Ask Open Food Facts about barcodes the bundled catalogues don't know. Off until the user allows it. */
    val onlineBarcodes: Boolean = false,
)

class SettingsStore(private val context: Context) {
    private object K {
        val model = stringPreferencesKey("model")
        val gpu = booleanPreferencesKey("gpu")
        val ai = booleanPreferencesKey("ai")
        val remind = intPreferencesKey("remind_days")
        val hour = intPreferencesKey("reminder_hour")
        val dyn = booleanPreferencesKey("dynamic_color")
        val theme = stringPreferencesKey("theme")
        val dl = longPreferencesKey("download_id")
        val dlModel = stringPreferencesKey("download_model")
        val onboarded = booleanPreferencesKey("onboarded")
        val online = booleanPreferencesKey("online_barcodes")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            modelId = p[K.model] ?: "",
            useGpu = p[K.gpu] ?: false,
            useAi = p[K.ai] ?: true,
            remindDays = p[K.remind] ?: 2,
            reminderHour = p[K.hour] ?: 8,
            dynamicColor = p[K.dyn] ?: true,
            theme = runCatching { ThemeMode.valueOf(p[K.theme] ?: "SYSTEM") }.getOrDefault(ThemeMode.SYSTEM),
            downloadId = p[K.dl] ?: -1,
            downloadModelId = p[K.dlModel] ?: "",
            onboarded = p[K.onboarded] ?: false,
            onlineBarcodes = p[K.online] ?: false,
        )
    }

    suspend fun current() = flow.first()

    suspend fun setModel(id: String) = context.dataStore.edit { it[K.model] = id }
    suspend fun setGpu(v: Boolean) = context.dataStore.edit { it[K.gpu] = v }
    suspend fun setAi(v: Boolean) = context.dataStore.edit { it[K.ai] = v }
    suspend fun setRemindDays(v: Int) = context.dataStore.edit { it[K.remind] = v }
    suspend fun setReminderHour(v: Int) = context.dataStore.edit { it[K.hour] = v }
    suspend fun setDynamicColor(v: Boolean) = context.dataStore.edit { it[K.dyn] = v }
    suspend fun setTheme(v: ThemeMode) = context.dataStore.edit { it[K.theme] = v.name }
    suspend fun setOnboarded() = context.dataStore.edit { it[K.onboarded] = true }
    suspend fun setOnlineBarcodes(v: Boolean) = context.dataStore.edit { it[K.online] = v }
    suspend fun setDownload(id: Long, modelId: String) = context.dataStore.edit { it[K.dl] = id; it[K.dlModel] = modelId }
}
