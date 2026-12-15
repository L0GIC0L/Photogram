package com.l0gic0l.larder.ui.settings

import android.content.Intent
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
import kotlinx.coroutines.launch
import com.l0gic0l.larder.domain.Stores

@Composable
fun SettingsScreen(vm: MainViewModel, s: AppSettings, onBack: () -> Unit) {
    val dl by vm.download.collectAsStateWithLifecycle()
    val llm by vm.llmState.collectAsStateWithLifecycle()
    val test by vm.testResult.collectAsStateWithLifecycle()
    val aliases by vm.aliasCount.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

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
                "A small language model decodes receipt shorthand the built-in catalogue doesn't know, and answers questions about your stock. " +
                    "It runs fully offline on this phone. Only the one-time model download uses the internet.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            ModelCatalog.options.forEach { opt -> ModelCard(vm, opt, s, dl) }
            Toggle("Use AI when scanning", "Off = catalogue + rules only (instant, less accurate on odd lines)", s.useAi, vm::setAi)
            Toggle("Use the GPU (experimental)", "The first load can take several minutes while the GPU code compiles. CPU is the reliable choice.", s.useGpu, vm::setGpu)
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

            Heading("Appearance")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemeMode.entries.forEach { m -> FilterChip(s.theme == m, { vm.setTheme(m) }, label = { Text(m.label) }) }
            }
            Toggle("Match wallpaper colours", "Material You dynamic colour", s.dynamicColor, vm::setDynamic)

            Heading("Data")
            ListItem(
                headlineContent = { Text("Export everything as CSV") },
                supportingContent = { Text("Opens the share sheet: save to Drive, email, open in Sheets") },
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
                "Larder ${com.l0gic0l.larder.BuildConfig.VERSION_NAME} · Text recognition by Google ML Kit (on-device). AI by LiteRT-LM. " +
                    "Product catalogues for Aldi, Walmart, Target, Kroger, Costco and ${Stores.all.count { it.catalog != null } - 5} more stores " +
                    "from Open Food Facts (openfoodfacts.org), available under the Open Database License. " +
                    "Return windows follow each store's published policy (December 2026); your receipt has the final word. " +
                    "Shelf-life estimates are typical values, not safety advice: when in doubt, check the package.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(32.dp))
        }
    }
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
