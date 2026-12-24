@file:OptIn(ExperimentalMaterial3ExpressiveApi::class)

package com.l0gic0l.larder.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.FileOpen
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Science
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3ExpressiveApi
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.l0gic0l.larder.ai.DownloadState
import com.l0gic0l.larder.ai.ImportState
import com.l0gic0l.larder.ai.LlmState
import com.l0gic0l.larder.ai.ModelCatalog
import com.l0gic0l.larder.ai.ModelOption
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.Tab

/*
 * The rows of Settings that only Larder has.
 */

/** A setting with a button of its own at the end. */
@Composable
internal fun ButtonRow(title: String, subtitle: String, icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) {
    RowFrame(title, subtitle, icon) {
        FilledTonalButton(onClick, enabled = enabled, shapes = ButtonDefaults.shapes()) { Text(label) }
    }
}

/** The tab Larder opens on. */
@Composable
internal fun StartTabRow(current: String, onPick: (Tab) -> Unit) {
    Column {
        RowFrame("Open on", "The page Larder starts with", Icons.Rounded.Home)
        FlowRow(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Tab.entries.forEach { t -> FilterChip(current == t.name, { onPick(t) }, label = { Text(t.label) }) }
        }
    }
}

@Composable
internal fun RemindDaysRow(saved: Int, onChange: (Int) -> Unit) {
    var days by remember(saved) { mutableIntStateOf(saved) }
    SliderRow("Warn before food expires", if (days == 0) "On the day" else "$days day${if (days == 1) "" else "s"} before", Icons.Rounded.Timer, days, 0..7, { days = it }) { onChange(days) }
}

@Composable
internal fun ReminderHourRow(saved: Int, onChange: (Int) -> Unit) {
    var hour by remember(saved) { mutableIntStateOf(saved) }
    val time = "%d:00 %s".format(if (hour % 12 == 0) 12 else hour % 12, if (hour < 12) "AM" else "PM")
    SliderRow("Daily reminder", "At $time", Icons.Rounded.Notifications, hour, 5..21, { hour = it }) { onChange(hour) }
}

/** A whole number picked with a slider; it is saved when the finger lifts. */
@Composable
private fun SliderRow(title: String, value: String, icon: ImageVector, at: Int, range: IntRange, onSlide: (Int) -> Unit, onDone: () -> Unit) {
    Column {
        RowFrame(title, value, icon)
        Slider(
            at.toFloat(), { onSlide(it.toInt()) }, Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp).semantics { contentDescription = title },
            valueRange = range.first.toFloat()..range.last.toFloat(), steps = range.last - range.first - 1, onValueChangeFinished = onDone,
        )
    }
}

/** The last backup, with buttons to make one now and to restore an earlier one. */
@Composable
internal fun BackUpRow(state: SettingsState, failed: Boolean, act: SettingsActions) {
    Column {
        RowFrame("Backups in the folder", state.lastBackup, Icons.Rounded.Save, warning = failed)
        FlowRow(Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilledTonalButton(act.backUpNow, enabled = state.folder != null && !state.backingUp, shapes = ButtonDefaults.shapes()) { Text(if (state.backingUp) "Backing up…" else "Back up now") }
            OutlinedButton(act.restoreFromFolder, enabled = state.folder != null, shapes = ButtonDefaults.shapes()) { Text("Restore…") }
        }
    }
}

/** How the model is doing, and a try-out. */
@Composable
internal fun TestRow(vm: MainViewModel) {
    val llm by vm.llmState.collectAsStateWithLifecycle()
    val test by vm.testResult.collectAsStateWithLifecycle()
    val installed by vm.installedModels.collectAsStateWithLifecycle()
    val status = if (installed.isEmpty()) "No model installed" else when (val l = llm) {
        LlmState.Idle, LlmState.NotInstalled -> "Model not loaded (loads on first use)"
        LlmState.Loading -> "Loading model…"
        is LlmState.Ready -> "${l.modelName} ready on ${l.backend}"
        is LlmState.Error -> "Error: ${l.message}"
    }
    Column {
        ButtonRow("Test the model", status, Icons.Rounded.Science, "Test") { vm.testModel() }
        test?.let { Text(it, Modifier.padding(start = 70.dp, end = 14.dp, bottom = 14.dp), style = MaterialTheme.typography.bodySmall) }
    }
}

/** A model to download, use or delete. */
@Composable
internal fun ModelRow(vm: MainViewModel, opt: ModelOption, s: AppSettings) {
    val dl by vm.download.collectAsStateWithLifecycle()
    val installed = opt in vm.installedModels.collectAsStateWithLifecycle().value
    val selected = s.modelId == opt.id && installed
    val running = dl as? DownloadState.Running
    val failed = (dl as? DownloadState.Failed)?.takeIf { it.modelId == opt.id }
    Column {
        RowFrame(opt.name + if (opt.recommended) " · Recommended" else "", opt.blurb, Icons.Rounded.AutoAwesome, active = selected) {
            if (selected) Icon(Icons.Rounded.CheckCircle, "In use", Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when {
                running != null && running.modelId == opt.id -> {
                    LinearWavyProgressIndicator(progress = { if (running.total > 0) running.downloaded.toFloat() / running.total else 0f }, modifier = Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("%.0f / %.0f MB".format(running.downloaded / 1e6, opt.sizeBytes / 1e6), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        TextButton({ vm.cancelDownload() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                    }
                }
                installed -> Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (!selected) Button({ vm.setModel(opt.id) }, shapes = ButtonDefaults.shapes()) { Text("Use this model") }
                    OutlinedButton({ vm.deleteModel(opt) }, shapes = ButtonDefaults.shapes()) { Text("Delete") }
                }
                else -> {
                    if (failed != null) Text(failed.reason, color = MaterialTheme.colorScheme.error)
                    Button({ vm.download(opt) }, enabled = running == null, shapes = ButtonDefaults.shapes()) { Text("Download (%.1f GB)".format(opt.sizeBytes / 1e9)) }
                }
            }
        }
    }
}

/** The model file the user brings: a button to pick one, then the same choices as a downloaded model. */
@Composable
internal fun ImportRow(vm: MainViewModel, s: AppSettings, onPick: () -> Unit) {
    val opt = ModelCatalog.IMPORTED
    val importing by vm.importing.collectAsStateWithLifecycle()
    val installed = opt in vm.installedModels.collectAsStateWithLifecycle().value
    val selected = s.modelId == opt.id && installed
    Column {
        RowFrame(opt.name, if (installed) s.importedModel else opt.blurb, Icons.Rounded.FileOpen, active = selected) {
            if (selected) Icon(Icons.Rounded.CheckCircle, "In use", Modifier.size(28.dp), tint = MaterialTheme.colorScheme.primary)
        }
        Column(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, bottom = 14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (val i = importing) {
                is ImportState.Copying -> {
                    if (i.total > 0) LinearWavyProgressIndicator(progress = { i.done.toFloat() / i.total }, modifier = Modifier.fillMaxWidth())
                    else LinearWavyProgressIndicator(Modifier.fillMaxWidth())
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Copying, %.0f MB so far".format(i.done / 1e6), Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                        TextButton({ vm.cancelImport() }, shapes = ButtonDefaults.shapes()) { Text("Cancel") }
                    }
                }
                else -> {
                    if (i is ImportState.Failed) Text(i.reason, color = MaterialTheme.colorScheme.error)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (installed && !selected) Button({ vm.setModel(opt.id) }, shapes = ButtonDefaults.shapes()) { Text("Use this model") }
                        OutlinedButton(onPick, shapes = ButtonDefaults.shapes()) { Text(if (installed) "Replace" else "Import a file") }
                        if (installed) OutlinedButton({ vm.deleteModel(opt) }, shapes = ButtonDefaults.shapes()) { Text("Delete") }
                    }
                }
            }
        }
    }
}
