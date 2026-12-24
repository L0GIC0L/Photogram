package com.l0gic0l.larder.ui.settings

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.ContextWrapper
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.AlertDialog
import androidx.compose.runtime.mutableStateOf
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.runtime.saveable.rememberSaveable
import com.l0gic0l.larder.data.Backup
import com.l0gic0l.larder.data.BackupFolder
import com.l0gic0l.larder.data.BackupInfo
import java.time.format.DateTimeFormatter
import com.l0gic0l.larder.ui.components.long
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.ui.MainViewModel
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.LoadingIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.l0gic0l.larder.widget.LarderWidgetReceiver

/** Settings with its dialogs and file pickers. [page] is the id of the page to start on, if not on the list of them. */
@Composable
fun LarderSettings(vm: MainViewModel, s: AppSettings, page: String? = null, onBack: () -> Unit) {
    var open by rememberSaveable { mutableStateOf(page) }
    var confirmReset by rememberSaveable { mutableStateOf(false) }
    val aliases by vm.aliasCount.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    // Shown after work on a background thread: a toast must go out from the main one.
    suspend fun toast(text: String) = withContext(Dispatchers.Main) { Toast.makeText(ctx, text, Toast.LENGTH_LONG).show() }
    val backupLauncher = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        if (uri != null) scope.launch {
            val r = runCatching { vm.backup(uri) }
            toast(r.fold({ "Backed up ${it.receipts} receipts and ${it.items} items" }, { "Backup failed: ${it.message}" }))
        }
    }
    var staged by remember { mutableStateOf<Result<BackupInfo>?>(null) }
    var checking by remember { mutableStateOf(false) }
    fun stage(uri: Uri) = scope.launch {
        checking = true
        staged = runCatching { vm.stageRestore(uri) }
        checking = false
    }
    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) stage(uri)
    }
    // Any type: Android has none for .litertlm files.
    val modelLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importModel(uri)
    }
    // Weekly backups were switched on before a folder was chosen: turn them on once it is.
    var autoAfterPick by rememberSaveable { mutableStateOf(false) }
    val folderLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            vm.setBackupFolder(uri)
            if (autoAfterPick) vm.setAutoBackup(true)
        }
        autoAfterPick = false
    }
    var backingUp by remember { mutableStateOf(false) }
    var editBudget by remember { mutableStateOf(false) }
    if (editBudget) BudgetDialog(s.monthlyBudget, onDismiss = { editBudget = false }) { vm.setMonthlyBudget(it); editBudget = false }
    var inFolder by remember { mutableStateOf<List<BackupFolder.Entry>?>(null) }
    if (checking) {
        AlertDialog(
            onDismissRequest = {},
            title = { Text("Checking the backup…") },
            text = { Row(verticalAlignment = Alignment.CenterVertically) { LoadingIndicator(); Spacer(Modifier.width(16.dp)); Text("Checking it before anything changes.") } },
            confirmButton = {},
        )
    }
    inFolder?.let { list ->
        AlertDialog(
            onDismissRequest = { inFolder = null },
            title = { Text("Restore which backup?") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    list.forEach { e ->
                        ListItem(
                            headlineContent = { Text(whenMade(e.modified)) },
                            supportingContent = { Text("${e.name} · ${android.text.format.Formatter.formatShortFileSize(ctx, e.size)}") },
                            modifier = Modifier.clickable { inFolder = null; stage(e.uri) },
                            colors = ListItemDefaults.colors(containerColor = androidx.compose.ui.graphics.Color.Transparent),
                        )
                    }
                }
            },
            confirmButton = { TextButton({ inFolder = null }) { Text("Cancel") } },
        )
    }
    staged?.let { r ->
        r.onSuccess { info ->
            val made = runCatching { Instant.parse(info.created).atZone(ZoneId.systemDefault()).toLocalDate().long() }.getOrDefault(info.created)
            AlertDialog(
                onDismissRequest = { vm.discardRestore(); staged = null },
                title = { Text("Replace everything with this backup?") },
                text = {
                    Text(
                        "Made $made with Larder ${info.appVersion}: ${info.receipts} receipts, ${info.items} items. " +
                            "It replaces everything in Larder, settings included. Receipts waiting to be scanned stay. Larder restarts to finish.",
                    )
                },
                confirmButton = {
                    TextButton({
                        vm.confirmRestore(info)
                        generateSequence(ctx) { (it as? ContextWrapper)?.baseContext }.filterIsInstance<Activity>().firstOrNull()
                            ?.let(Backup::restart)
                    }) { Text("Restore and restart") }
                },
                dismissButton = { TextButton({ vm.discardRestore(); staged = null }) { Text("Cancel") } },
            )
        }.onFailure { e ->
            AlertDialog(
                onDismissRequest = { staged = null },
                title = { Text("Can't restore that file") },
                text = { Text(e.message ?: "Unknown error") },
                confirmButton = { TextButton({ staged = null }) { Text("OK") } },
            )
        }
    }

    if (confirmReset) ResetDialog(onReset = { vm.resetSettings() }, onDismiss = { confirmReset = false })

    val hasFolder = s.backupFolder.isNotBlank()
    // Asks the launcher to place the widget; the launcher shows its own confirmation.
    val widgets = remember { AppWidgetManager.getInstance(ctx) }
    val actions = SettingsActions(
        editBudget = { editBudget = true },
        addWidget = if (widgets.isRequestPinAppWidgetSupported) ({ widgets.requestPinAppWidget(ComponentName(ctx, LarderWidgetReceiver::class.java), null, null) }) else null,
        pickFolder = { folderLauncher.launch(null) },
        pickModel = { modelLauncher.launch(arrayOf("*/*")) },
        setAutoBackup = { on -> if (on && !hasFolder) { autoAfterPick = true; folderLauncher.launch(null) } else vm.setAutoBackup(on) },
        setScanLogs = { on -> if (on && !hasFolder) Toast.makeText(ctx, "Choose a backup folder first", Toast.LENGTH_LONG).show() else vm.setScanLogs(on) },
        backUpNow = {
            scope.launch {
                backingUp = true
                val r = runCatching { vm.backUpToFolder() }
                backingUp = false
                toast(r.fold({ "Saved ${it.name}" }, { it.message ?: "Backup failed" }))
            }
        },
        restoreFromFolder = {
            scope.launch {
                val list = vm.backupsInFolder()
                if (list.isEmpty()) toast("No Larder backups in that folder yet") else inFolder = list
            }
        },
        saveFile = { backupLauncher.launch("Larder backup ${LocalDate.now()}.zip") },
        restoreFile = { restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) },
        exportCsv = {
            scope.launch {
                val f = vm.exportCsv()
                val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                ctx.startActivity(Intent.createChooser(send, "Export Larder data"))
            }
        },
        reset = { confirmReset = true },
    )
    val state = SettingsState(
        folder = if (hasFolder) BackupFolder.label(Uri.parse(s.backupFolder)) else null,
        lastBackup = when {
            s.lastBackupError.isNotBlank() -> "Last try didn't work: ${s.lastBackupError}"
            s.lastBackupAt > 0 -> "Last backup ${whenMade(s.lastBackupAt)} · " + android.text.format.Formatter.formatShortFileSize(ctx, s.lastBackupSize)
            else -> "Not backed up yet"
        },
        backingUp = backingUp, learned = aliases,
    )
    SettingsScreen(settingsPages(s, state, vm, actions), open, onOpen = { open = it }, onBack = onBack)
}

private val made = DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a")

/** "Dec 15, 2026, 11:30 AM" */
private fun whenMade(millis: Long): String = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(made)

@Composable
private fun BudgetDialog(current: Int, onDismiss: () -> Unit, onSave: (Int) -> Unit) {
    var text by remember { mutableStateOf(if (current > 0) current.toString() else "") }
    val amount = text.filter { it.isDigit() }.take(7).toIntOrNull() ?: 0
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Monthly budget") },
        text = {
            OutlinedTextField(
                text, { text = it.filter { c -> c.isDigit() }.take(7) },
                label = { Text("Dollars a month") }, prefix = { Text("$") }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
            )
        },
        confirmButton = { TextButton({ onSave(amount) }, enabled = amount > 0) { Text("Save") } },
        dismissButton = {
            Row {
                if (current > 0) TextButton({ onSave(0) }) { Text("Turn off") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    )
}
