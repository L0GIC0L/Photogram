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
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.saveable.rememberSaveable
import com.l0gic0l.larder.data.Backup
import com.l0gic0l.larder.data.BackupFolder
import com.l0gic0l.larder.data.BackupInfo
import java.time.format.DateTimeFormatter
import com.l0gic0l.larder.ui.components.long
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.larder.ai.DownloadState
import com.l0gic0l.larder.ai.LlmState
import com.l0gic0l.larder.ai.ModelCatalog
import com.l0gic0l.larder.ai.ModelOption
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.ThemeMode
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.Tab
import com.l0gic0l.larder.ui.components.asMoney
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.text.input.KeyboardType
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.l0gic0l.larder.domain.Stores

@Composable
fun SettingsScreen(vm: MainViewModel, s: AppSettings, onBack: () -> Unit) {
    val dl by vm.download.collectAsStateWithLifecycle()
    val llm by vm.llmState.collectAsStateWithLifecycle()
    val test by vm.testResult.collectAsStateWithLifecycle()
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
            text = { Row(verticalAlignment = Alignment.CenterVertically) { CircularProgressIndicator(); Spacer(Modifier.width(16.dp)); Text("Checking it before anything changes.") } },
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Heading("On-device AI")
            Text(
                "Decodes receipt shorthand and answers questions about your stock. Runs offline; only the download uses the internet.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ModelCatalog.options.forEach { opt -> ModelCard(vm, opt, s, dl) }
            Toggle("Use AI when scanning", "Off: catalogue and rules only. Faster, less accurate.", s.useAi, vm::setAi)
            Toggle("Use the GPU (experimental)", "First load can take minutes. CPU is more reliable.", s.useGpu, vm::setGpu)
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)) {
                Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        when (val l = llm) {
                            LlmState.Idle -> "Model not loaded (loads on first use)"
                            LlmState.Loading -> "Loading model…"
                            LlmState.NotInstalled -> "No model installed"
                            is LlmState.Ready -> "${l.modelName} ready on ${l.backend}"
                            is LlmState.Error -> "Error: ${l.message}"
                        },
                    )
                    OutlinedButton(vm::testModel) { Text("Test the model") }
                    test?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                }
            }

            Heading("Reminders")
            var days by remember(s.remindDays) { mutableIntStateOf(s.remindDays) }
            Text("Warn me $days day${if (days == 1) "" else "s"} before food expires")
            Slider(days.toFloat(), { days = it.toInt() }, valueRange = 0f..7f, steps = 6, onValueChangeFinished = { vm.setRemindDays(days) })
            var hour by remember(s.reminderHour) { mutableIntStateOf(s.reminderHour) }
            Text("Daily reminder at ${"%d:00 %s".format(if (hour % 12 == 0) 12 else hour % 12, if (hour < 12) "AM" else "PM")}")
            Slider(hour.toFloat(), { hour = it.toInt() }, valueRange = 5f..21f, steps = 15, onValueChangeFinished = { vm.setReminderHour(hour) })
            Toggle("Return windows", "Remind me 3 days before one closes", s.returnReminders, vm::setReturnReminders)

            Heading("Appearance")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m -> FilterChip(s.theme == m, { vm.setTheme(m) }, label = { Text(m.label) }) }
            }
            Toggle("Match wallpaper colours", "Material You dynamic colour", s.dynamicColor, vm::setDynamic)
            Text("Open on")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Tab.entries.forEach { t -> FilterChip(s.startTab == t.name, { vm.setStartTab(t) }, label = { Text(t.label) }) }
            }
            // Asks the launcher to place the widget; the launcher shows its own confirmation. Hidden where it can't.
            val widgets = remember { AppWidgetManager.getInstance(ctx) }
            if (widgets.isRequestPinAppWidgetSupported) {
                ListItem(
                    headlineContent = { Text("Home-screen widget") },
                    supportingContent = { Text("Food to use soon and what to cook") },
                    trailingContent = {
                        OutlinedButton({ widgets.requestPinAppWidget(ComponentName(ctx, com.l0gic0l.larder.widget.LarderWidgetReceiver::class.java), null, null) }) {
                            Text("Add")
                        }
                    },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                )
            }

            Heading("Shopping list")
            Toggle("Add used-up food", "Food you mark used up goes on the list", s.autoList, vm::setAutoList)

            Heading("Budget")
            ListItem(
                headlineContent = { Text("Monthly budget") },
                supportingContent = { Text(if (s.monthlyBudget > 0) "${s.monthlyBudget.toDouble().asMoney()} · tracked in Insights" else "Off") },
                trailingContent = { OutlinedButton({ editBudget = true }) { Text(if (s.monthlyBudget > 0) "Change" else "Set") } },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )

            Heading("Barcodes")
            Toggle(
                "Look up unknown barcodes online",
                "Ask Open Food Facts about barcodes Larder doesn't know. Only the number is sent.",
                s.onlineBarcodes, vm::setOnlineBarcodes,
            )

            Heading("Backups")
            Text(
                "Pick a folder, such as one Syncthing syncs. Full backups go there, with photos and settings; " +
                    "the newest ${BackupFolder.KEEP} are kept. To restore on a new phone, pick the same folder.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val hasFolder = s.backupFolder.isNotBlank()
            ListItem(
                headlineContent = { Text("Backup folder") },
                supportingContent = { Text(if (hasFolder) BackupFolder.label(Uri.parse(s.backupFolder)) else "Not chosen yet") },
                trailingContent = { OutlinedButton({ folderLauncher.launch(null) }) { Text(if (hasFolder) "Change" else "Choose") } },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
            ListItem(
                headlineContent = { Text("Back up every week") },
                supportingContent = {
                    Text(
                        when {
                            s.lastBackupError.isNotBlank() -> "Last try didn't work: ${s.lastBackupError}"
                            s.lastBackupAt > 0 -> "Last backup ${whenMade(s.lastBackupAt)} · " +
                                android.text.format.Formatter.formatShortFileSize(ctx, s.lastBackupSize)
                            else -> "Not backed up yet"
                        },
                        color = if (s.lastBackupError.isNotBlank()) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                },
                trailingContent = {
                    Switch(s.autoBackup && hasFolder, { on ->
                        if (on && !hasFolder) { autoAfterPick = true; folderLauncher.launch(null) } else vm.setAutoBackup(on)
                    })
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
            Row(Modifier.padding(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    {
                        scope.launch {
                            backingUp = true
                            val r = runCatching { vm.backUpToFolder() }
                            backingUp = false
                            toast(r.fold({ "Saved ${it.name}" }, { it.message ?: "Backup failed" }))
                        }
                    },
                    enabled = hasFolder && !backingUp,
                ) { Text(if (backingUp) "Backing up…" else "Back up now") }
                OutlinedButton(
                    {
                        scope.launch {
                            val list = vm.backupsInFolder()
                            if (list.isEmpty()) toast("No Larder backups in that folder yet") else inFolder = list
                        }
                    },
                    enabled = hasFolder,
                ) { Text("Restore…") }
            }
            ListItem(
                headlineContent = { Text("Detailed scan logs") },
                supportingContent = {
                    Text("Save a step-by-step log of each scan in a Logs folder in the backup folder")
                },
                trailingContent = {
                    Switch(s.scanLogs && hasFolder, { on ->
                        if (on && !hasFolder) Toast.makeText(ctx, "Choose a backup folder first", Toast.LENGTH_LONG).show()
                        else vm.setScanLogs(on)
                    })
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )

            Heading("Data")
            ListItem(
                headlineContent = { Text("Save a backup file elsewhere") },
                supportingContent = { Text("One file, wherever you like: Drive, Downloads, a USB stick") },
                trailingContent = { OutlinedButton({ backupLauncher.launch("Larder backup ${LocalDate.now()}.zip") }) { Text("Save") } },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
            ListItem(
                headlineContent = { Text("Restore from a file") },
                supportingContent = { Text("Replaces everything in Larder") },
                trailingContent = {
                    OutlinedButton({ restoreLauncher.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")) }) {
                        Text("Restore")
                    }
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
            ListItem(
                headlineContent = { Text("Export everything as CSV") },
                supportingContent = { Text("Share a spreadsheet of everything") },
                trailingContent = {
                    OutlinedButton({
                        scope.launch {
                            val f = vm.exportCsv()
                            val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", f)
                            val send = Intent(Intent.ACTION_SEND).setType("text/csv").putExtra(Intent.EXTRA_STREAM, uri)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            ctx.startActivity(Intent.createChooser(send, "Export Larder data"))
                        }
                    }) { Text("Export") }
                },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )
            ListItem(
                headlineContent = { Text("Learned corrections") },
                supportingContent = { Text("$aliases receipt lines remembered from your edits") },
                trailingContent = { TextButton(vm::clearAliases, enabled = aliases > 0) { Text("Forget") } },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
            )

            Heading("About")
            Text(
                "Larder ${com.l0gic0l.larder.BuildConfig.VERSION_NAME} · Text recognition: Google ML Kit, on this phone. AI: LiteRT-LM. " +
                    "Product catalogues for Aldi, Walmart, Target, Kroger, Costco and ${Stores.all.count { it.catalog != null } - 5} more stores " +
                    "come from Open Food Facts (openfoodfacts.org) under the Open Database License. " +
                    "Return windows follow store policies as of December 2026; your receipt has the final word. " +
                    "Use-by dates are estimates, not safety advice.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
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

@Composable
private fun Heading(text: String) {
    Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
}

@Composable
private fun Toggle(title: String, sub: String, value: Boolean, onChange: (Boolean) -> Unit) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(sub) },
        trailingContent = { Switch(value, onChange) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
    )
}

@Composable
private fun ModelCard(vm: MainViewModel, opt: ModelOption, s: AppSettings, dl: DownloadState) {
    val installed = vm.isInstalled(opt) || (dl is DownloadState.Done && dl.modelId == opt.id)
    val selected = s.modelId == opt.id && installed
    val running = dl as? DownloadState.Running
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
    ) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(opt.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (opt.recommended) Text("Recommended", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                if (selected) { Spacer(Modifier.width(8.dp)); Icon(Icons.Filled.CheckCircle, "In use", tint = MaterialTheme.colorScheme.primary) }
            }
            Text(opt.blurb, style = MaterialTheme.typography.bodySmall)
            when {
                running != null && running.modelId == opt.id -> {
                    val frac = if (running.total > 0) running.downloaded.toFloat() / running.total else 0f
                    LinearProgressIndicator(progress = { frac }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("%.0f / %.0f MB".format(running.downloaded / 1e6, opt.sizeBytes / 1e6), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        TextButton(vm::cancelDownload) { Text("Cancel") }
                    }
                }
                installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!selected) Button({ vm.setModel(opt.id) }) { Text("Use this model") }
                    OutlinedButton({ vm.deleteModel(opt) }) { Text("Delete") }
                }
                else -> {
                    if (dl is DownloadState.Failed && dl.modelId == opt.id) Text(dl.reason, color = MaterialTheme.colorScheme.error)
                    Button({ vm.download(opt) }, enabled = running == null) { Text("Download (%.1f GB)".format(opt.sizeBytes / 1e9)) }
                }
            }
        }
    }
}
