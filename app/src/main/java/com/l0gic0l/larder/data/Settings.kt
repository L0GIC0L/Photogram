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
import kotlinx.serialization.Serializable

private val Context.dataStore by preferencesDataStore("settings")

data class AppSettings(
    val modelId: String = "",
    /** The name of the model file the user imported. */
    val importedModel: String = "",
    val useGpu: Boolean = false,
    val useAi: Boolean = true,
    val remindDays: Int = 2,
    val reminderHour: Int = 8,
    val look: UiPrefs = UiPrefs(),
    val downloadId: Long = -1,
    val downloadModelId: String = "",
    val onboarded: Boolean = false,
    /** Ask Open Food Facts about barcodes the bundled catalogues don't know. Off until the user allows it. */
    val onlineBarcodes: Boolean = false,
    /** The folder (a document tree the user picked) for automatic backups and scan logs; blank until chosen. */
    val backupFolder: String = "",
    val autoBackup: Boolean = false,
    val lastBackupAt: Long = 0,
    val lastBackupName: String = "",
    val lastBackupSize: Long = 0,
    /** Why the last backup to the folder failed; blank when it worked. */
    val lastBackupError: String = "",
    /** Write a step-by-step log of each receipt scan to the backup folder. */
    val scanLogs: Boolean = false,
    /** Spending budget for a month, in whole dollars; 0 is no budget. */
    val monthlyBudget: Int = 0,
    /** The tab Larder opens on (a [com.l0gic0l.larder.ui.Tab] name). */
    val startTab: String = "HOME",
    /** Put food on the shopping list when it's marked used up. */
    val autoList: Boolean = false,
    /** Remind when a return window is about to close. */
    val returnReminders: Boolean = true,
)

/**
 * The preferences a backup carries to another phone. The backup folder, the model download and
 * backup history belong to this phone and stay as they are.
 */
@Serializable
data class BackupPrefs(
    val remindDays: Int = 2,
    val reminderHour: Int = 8,
    val theme: String = "SYSTEM",
    val dynamicColor: Boolean = true,
    val useAi: Boolean = true,
    val useGpu: Boolean = false,
    val onlineBarcodes: Boolean = false,
    val monthlyBudget: Int = 0,
    val startTab: String = "HOME",
    val autoList: Boolean = false,
    val returnReminders: Boolean = true,
    /** Everything about the look, [theme] and [dynamicColor] included; those two are for Larder 1.0, which knows no other. */
    val look: UiPrefs? = null,
)

class SettingsStore(private val context: Context) {
    private object K {
        val model = stringPreferencesKey("model")
        val imported = stringPreferencesKey("imported_model")
        val gpu = booleanPreferencesKey("gpu")
        val ai = booleanPreferencesKey("ai")
        val remind = intPreferencesKey("remind_days")
        val hour = intPreferencesKey("reminder_hour")
        val dl = longPreferencesKey("download_id")
        val dlModel = stringPreferencesKey("download_model")
        val onboarded = booleanPreferencesKey("onboarded")
        val online = booleanPreferencesKey("online_barcodes")
        val folder = stringPreferencesKey("backup_folder")
        val auto = booleanPreferencesKey("auto_backup")
        val lastAt = longPreferencesKey("last_backup_at")
        val lastName = stringPreferencesKey("last_backup_name")
        val lastSize = longPreferencesKey("last_backup_size")
        val lastError = stringPreferencesKey("last_backup_error")
        val scanLogs = booleanPreferencesKey("scan_logs")
        val budget = intPreferencesKey("monthly_budget")
        val startTab = stringPreferencesKey("start_tab")
        val autoList = booleanPreferencesKey("auto_list")
        val returns = booleanPreferencesKey("return_reminders")
    }

    val flow: Flow<AppSettings> = context.dataStore.data.map { p ->
        AppSettings(
            modelId = p[K.model] ?: "",
            importedModel = p[K.imported] ?: "",
            useGpu = p[K.gpu] ?: false,
            useAi = p[K.ai] ?: true,
            remindDays = p[K.remind] ?: 2,
            reminderHour = p[K.hour] ?: 8,
            look = p.look(),
            downloadId = p[K.dl] ?: -1,
            downloadModelId = p[K.dlModel] ?: "",
            onboarded = p[K.onboarded] ?: false,
            onlineBarcodes = p[K.online] ?: false,
            backupFolder = p[K.folder] ?: "",
            autoBackup = p[K.auto] ?: false,
            lastBackupAt = p[K.lastAt] ?: 0,
            lastBackupName = p[K.lastName] ?: "",
            lastBackupSize = p[K.lastSize] ?: 0,
            lastBackupError = p[K.lastError] ?: "",
            scanLogs = p[K.scanLogs] ?: false,
            monthlyBudget = p[K.budget] ?: 0,
            startTab = p[K.startTab] ?: "HOME",
            autoList = p[K.autoList] ?: false,
            returnReminders = p[K.returns] ?: true,
        )
    }

    suspend fun current() = flow.first()

    suspend fun setModel(id: String) = context.dataStore.edit { it[K.model] = id }
    suspend fun setImportedModel(name: String) = context.dataStore.edit { it[K.imported] = name }
    suspend fun setGpu(v: Boolean) = context.dataStore.edit { it[K.gpu] = v }
    suspend fun setAi(v: Boolean) = context.dataStore.edit { it[K.ai] = v }
    suspend fun setRemindDays(v: Int) = context.dataStore.edit { it[K.remind] = v }
    suspend fun setReminderHour(v: Int) = context.dataStore.edit { it[K.hour] = v }
    suspend fun changeLook(change: UiPrefs.() -> UiPrefs) = context.dataStore.edit { it.setLook(it.look().change()) }
    suspend fun setOnboarded() = context.dataStore.edit { it[K.onboarded] = true }
    suspend fun setOnlineBarcodes(v: Boolean) = context.dataStore.edit { it[K.online] = v }
    suspend fun setDownload(id: Long, modelId: String) = context.dataStore.edit { it[K.dl] = id; it[K.dlModel] = modelId }
    suspend fun setBackupFolder(uri: String) = context.dataStore.edit { it[K.folder] = uri; it[K.lastError] = "" }
    suspend fun setAutoBackup(v: Boolean) = context.dataStore.edit { it[K.auto] = v }
    suspend fun setScanLogs(v: Boolean) = context.dataStore.edit { it[K.scanLogs] = v }
    suspend fun setMonthlyBudget(v: Int) = context.dataStore.edit { it[K.budget] = v.coerceAtLeast(0) }
    suspend fun setStartTab(v: String) = context.dataStore.edit { it[K.startTab] = v }
    suspend fun setAutoList(v: Boolean) = context.dataStore.edit { it[K.autoList] = v }
    suspend fun setReturnReminders(v: Boolean) = context.dataStore.edit { it[K.returns] = v }
    suspend fun setBackupDone(at: Long, name: String, size: Long) = context.dataStore.edit {
        it[K.lastAt] = at; it[K.lastName] = name; it[K.lastSize] = size; it[K.lastError] = ""
    }
    suspend fun setBackupFailed(why: String) = context.dataStore.edit { it[K.lastError] = why }

    suspend fun prefs(): BackupPrefs = current().let {
        BackupPrefs(
            it.remindDays, it.reminderHour, it.look.theme.name, it.look.dynamicColor, it.useAi, it.useGpu, it.onlineBarcodes,
            it.monthlyBudget, it.startTab, it.autoList, it.returnReminders, it.look,
        )
    }

    suspend fun restorePrefs(p: BackupPrefs) = context.dataStore.edit {
        it[K.remind] = p.remindDays; it[K.hour] = p.reminderHour
        it.setLook(p.look ?: look(p.theme, p.dynamicColor))
        it[K.ai] = p.useAi; it[K.gpu] = p.useGpu; it[K.online] = p.onlineBarcodes
        it[K.budget] = p.monthlyBudget; it[K.startTab] = p.startTab; it[K.autoList] = p.autoList; it[K.returns] = p.returnReminders
    }

    /** Puts every setting back to its default. The backup folder, the AI model and what was learned stay. */
    suspend fun reset() = restorePrefs(BackupPrefs(look = UiPrefs()))
}
