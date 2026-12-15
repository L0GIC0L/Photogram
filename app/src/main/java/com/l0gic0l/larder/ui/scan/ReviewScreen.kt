package com.l0gic0l.larder.ui.scan

import androidx.activity.compose.BackHandler
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import com.l0gic0l.larder.domain.Transcript
import com.l0gic0l.larder.ui.receipts.TranscriptCard
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Event
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.window.core.layout.WindowSizeClass
import coil3.compose.AsyncImage
import com.l0gic0l.larder.data.DraftItem
import com.l0gic0l.larder.data.MatchSource
import com.l0gic0l.larder.data.withStorage
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.ui.ScanState
import com.l0gic0l.larder.ui.ScanViewModel
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.components.DatePickDialog
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.long
import com.l0gic0l.larder.ui.components.short
import com.l0gic0l.larder.ui.item.ItemEditorDialog
import com.l0gic0l.larder.ui.item.apply
import com.l0gic0l.larder.ui.item.toFields
import com.l0gic0l.larder.ui.receipts.ZoomImage
import com.l0gic0l.larder.ui.theme.Mono
import java.io.File

@Composable
fun ReviewScreen(vm: ScanViewModel, onClose: () -> Unit, onSaved: () -> Unit, onScanAnother: () -> Unit) {
    val s by vm.state.collectAsStateWithLifecycle()
    var editing by remember { mutableStateOf<DraftItem?>(null) }
    var pickDate by remember { mutableStateOf(false) }
    var zoom by remember { mutableStateOf<String?>(null) }
    var confirmDiscard by remember { mutableStateOf(false) }
    var showTranscript by remember { mutableStateOf(false) }
    val wide = currentWindowAdaptiveInfo().windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_EXPANDED_LOWER_BOUND)

    LaunchedEffect(s.saved) { if (s.saved) { onSaved(); vm.close() } }
    BackHandler { vm.close(); onClose() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (s.busy) "Reading receipt" else "Check & add") },
                navigationIcon = { IconButton({ vm.close(); onClose() }) { Icon(Icons.Filled.Close, "Close") } },
                actions = {
                    if (s.jobId != null) IconButton({ confirmDiscard = true }) { Icon(Icons.Filled.Delete, "Discard scan") }
                },
            )
        },
        floatingActionButton = {
            if (!s.busy && s.drafts.isNotEmpty()) {
                val n = s.drafts.count { it.include && it.name.isNotBlank() }
                ExtendedFloatingActionButton(
                    onClick = { vm.save() },
                    text = { Text("Add $n item${if (n == 1) "" else "s"}") },
                    icon = { Icon(Icons.Filled.Add, null) },
                )
            }
        },
    ) { pad ->
        when {
            s.busy -> Working(
                s, Modifier.padding(pad), onSkipAi = vm::skipAi,
                onBackground = { vm.close(); onClose() },
                onScanAnother = onScanAnother,
            )
            else -> Row(Modifier.fillMaxSize().padding(pad)) {
                if (wide && s.images.isNotEmpty()) {
                    // Unfolded: receipt on the left, items on the right.
                    Column(Modifier.weight(0.42f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        s.images.forEach { p ->
                            AsyncImage(
                                model = File(p), contentDescription = "Receipt", contentScale = ContentScale.FillWidth,
                                modifier = Modifier.fillMaxWidth().clip(MaterialTheme.shapes.medium).clickable { zoom = p },
                            )
                        }
                    }
                }
                LazyColumn(Modifier.weight(0.58f).fillMaxHeight(), contentPadding = PaddingValues(bottom = 120.dp)) {
                    item { Header(s, vm, onPickDate = { pickDate = true }, onZoom = { zoom = it }, showThumb = !wide) }
                    s.duplicateOf?.let { dup ->
                        item {
                            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                    Text("This receipt may be a duplicate", style = MaterialTheme.typography.titleSmall)
                                    Text(dup, style = MaterialTheme.typography.bodyMedium)
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        TextButton(vm::dismissDuplicate) { Text("Keep both") }
                                        TextButton({ confirmDiscard = true }) { Text("Discard this scan") }
                                    }
                                }
                            }
                        }
                    }
                    if (s.error != null) item {
                        Card(Modifier.fillMaxWidth().padding(16.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                            Column(Modifier.padding(16.dp)) {
                                Text(s.error!!)
                                if (s.failed) TextButton(vm::retry) { Text("Try reading it again") }
                            }
                        }
                    }
                    items(s.drafts, key = { it.key }) { d ->
                        DraftRow(d, onToggle = { vm.toggle(d) }, onEdit = { editing = d }, onStorage = { st -> vm.update(d.withStorage(st, s.date)) })
                    }
                    item {
                        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            AssistChip({ vm.addBlank(); editing = vm.state.value.drafts.last() }, label = { Text("Add a missed line") }, leadingIcon = { Icon(Icons.Filled.Add, null) })
                        }
                    }
                    if (s.rows.isNotEmpty() || s.drafts.isNotEmpty()) item {
                        val transcript = remember(s.drafts, s.rows, s.store, s.date, s.total) {
                            Transcript.build(
                                s.store.ifBlank { "Unknown store" }, s.date,
                                s.drafts.filter { it.include }.map { Transcript.Line(it.name, it.raw, it.quantity, it.price) },
                                s.subtotal, s.tax, s.total, s.rows.joinToString("\n"),
                            )
                        }
                        TranscriptCard(transcript, open = showTranscript, onToggle = { showTranscript = !showTranscript })
                    }
                }
            }
        }
    }

    editing?.let { d ->
        ItemEditorDialog(
            title = if (d.raw.isBlank()) "Add item" else d.raw,
            initial = d.toFields(s.date, s.store), showDetails = false,
            onDismiss = { if (d.name.isBlank()) vm.remove(d); editing = null },
            onSave = { f -> vm.update(d.apply(f)); editing = null },
        )
    }
    if (pickDate) DatePickDialog(s.date, onDismiss = { pickDate = false }, allowClear = false, onPick = { it?.let(vm::setDate); pickDate = false })
    zoom?.let { ZoomImage(it) { zoom = null } }
    if (confirmDiscard) AlertDialog(
        onDismissRequest = { confirmDiscard = false },
        title = { Text("Discard this scan?") },
        text = { Text("The photo and anything read from it will be deleted. Nothing is added to your pantry.") },
        confirmButton = { TextButton({ confirmDiscard = false; vm.discard(); onClose() }) { Text("Discard") } },
        dismissButton = { TextButton({ confirmDiscard = false }) { Text("Keep") } },
    )
}

@Composable
private fun Working(s: ScanState, modifier: Modifier, onSkipAi: () -> Unit, onBackground: () -> Unit, onScanAnother: () -> Unit) {
    Column(modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        CircularProgressIndicator(Modifier.size(56.dp))
        Spacer(Modifier.height(24.dp))
        Text(s.step.ifBlank { "Working" } + "…", style = MaterialTheme.typography.titleMedium)
        s.aiProgress?.let { (done, total) ->
            Spacer(Modifier.height(16.dp))
            LinearProgressIndicator(progress = { if (total == 0) 0f else done.toFloat() / total }, modifier = Modifier.width(220.dp))
            Spacer(Modifier.height(8.dp))
            Text("Decoded $done of $total unfamiliar line${if (total == 1) "" else "s"} on-device", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = onSkipAi) { Text("Skip AI, use quick guesses") }
        }
        if (s.store.isNotBlank()) { Spacer(Modifier.height(8.dp)); Text("${s.store} · ${s.date.long()}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
        if (s.ahead > 0) {
            Spacer(Modifier.height(8.dp))
            Text("${s.ahead} receipt${if (s.ahead == 1) "" else "s"} ahead of this one", color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s.jobId != null) {
            Spacer(Modifier.height(32.dp))
            Button(onClick = onScanAnother) { Icon(Icons.Filled.DocumentScanner, null); Spacer(Modifier.width(8.dp)); Text("Scan another receipt") }
            Spacer(Modifier.height(8.dp))
            TextButton(onClick = onBackground) { Text("Keep reading in the background") }
            Text(
                "You'll find it at the top of the app, ready to check.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun Header(s: ScanState, vm: ScanViewModel, onPickDate: () -> Unit, onZoom: (String) -> Unit, showThumb: Boolean) {
    var totalText by remember(s.total) { mutableStateOf(s.total?.let { "%.2f".format(it) } ?: "") }
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (showThumb) s.images.firstOrNull()?.let { p ->
                AsyncImage(
                    model = File(p), contentDescription = "Receipt", contentScale = ContentScale.Crop,
                    modifier = Modifier.size(64.dp, 88.dp).clip(MaterialTheme.shapes.small).clickable { onZoom(p) },
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(s.store, vm::setStore, label = { Text("Store") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    AssistChip(onPickDate, label = { Text(s.date.long()) }, leadingIcon = { Icon(Icons.Filled.Event, null) })
                    OutlinedTextField(
                        totalText, { totalText = it; vm.setTotal(it.toDoubleOrNull()) }, label = { Text("Total") }, prefix = { Text("$") },
                        singleLine = true, modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }
            }
        }
        val sum = s.drafts.sumOf { it.price }
        val total = s.total
        val gap = total?.let { it - (s.tax ?: 0.0) - sum }
        if (gap != null && kotlin.math.abs(gap) > 0.05) {
            Surface(color = MaterialTheme.colorScheme.tertiaryContainer, shape = MaterialTheme.shapes.medium) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Warning, null); Spacer(Modifier.width(12.dp))
                    Text(
                        "Lines add up to ${sum.asMoney()}, but the receipt says ${total.asMoney()}${s.tax?.let { " incl. ${it.asMoney()} tax" } ?: ""}. " +
                            "A line may have been missed or misread; check against the photo.",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        val bySource = s.drafts.groupingBy { it.source }.eachCount()
        Text(
            "${s.drafts.size} lines · " + bySource.entries.joinToString(" · ") { "${it.value} ${if (it.key.name == "AI") "AI" else it.key.label.lowercase()}" } +
                ". Tap any line to fix it; Larder remembers your corrections.",
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    HorizontalDivider()
}

@Composable
private fun DraftRow(d: DraftItem, onToggle: () -> Unit, onEdit: () -> Unit, onStorage: (Storage) -> Unit) {
    Column(Modifier.fillMaxWidth().clickable(onClick = onEdit).alpha(if (d.include) 1f else 0.45f).padding(horizontal = 8.dp, vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(d.include, { onToggle() })
            CategoryBadge(d.category, 40.dp)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name.ifBlank { "Unnamed" }, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(d.raw, style = Mono, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                val info = buildList {
                    add(d.category.label)
                    if (d.brand.isNotBlank()) add(d.brand)
                    d.expiry?.let { add("use by ~${it.short()}") }
                    d.returnBy?.let { add("return by ${it.short()}") }
                }.joinToString(" · ")
                Text(info, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(d.price.asMoney(), style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                SourceTag(d.source)
            }
        }
        AnimatedVisibility(d.include && d.category.kind == Kind.FOOD) {
            Row(Modifier.padding(start = 100.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(Storage.FRIDGE, Storage.FREEZER, Storage.PANTRY).forEach { st ->
                    val sel = st == d.storage
                    Surface(
                        onClick = { onStorage(st) },
                        shape = MaterialTheme.shapes.extraLarge,
                        color = if (sel) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = if (sel) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    ) { Text("${st.emoji} ${st.label}", Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium) }
                }
            }
        }
    }
}

@Composable
private fun SourceTag(src: MatchSource) {
    val (bg, fg) = when (src) {
        MatchSource.LEARNED, MatchSource.CATALOG, MatchSource.BARCODE -> MaterialTheme.colorScheme.primaryContainer to MaterialTheme.colorScheme.onPrimaryContainer
        MatchSource.AI -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        else -> MaterialTheme.colorScheme.surfaceContainerHighest to MaterialTheme.colorScheme.onSurfaceVariant
    }
    Surface(color = bg, contentColor = fg, shape = MaterialTheme.shapes.extraSmall) {
        Text(src.label, Modifier.padding(horizontal = 6.dp, vertical = 1.dp), style = MaterialTheme.typography.labelSmall)
    }
}
