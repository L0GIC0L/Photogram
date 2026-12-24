package com.l0gic0l.larder.ui.receipts

import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Share
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import com.l0gic0l.larder.domain.Transcript
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import coil3.compose.AsyncImage
import com.l0gic0l.larder.data.ReceiptSummary
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.components.EmojiBadge
import com.l0gic0l.larder.ui.components.EmptyState
import com.l0gic0l.larder.ui.components.ExpiryPill
import com.l0gic0l.larder.ui.components.SectionHeader
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.long
import com.l0gic0l.larder.ui.expressive.stackShape
import com.l0gic0l.larder.ui.theme.Mono
import com.l0gic0l.larder.ui.theme.corner
import java.io.File
import java.time.format.DateTimeFormatter

@Composable
fun ReceiptList(
    receipts: List<ReceiptSummary>?,
    selectedId: Long?,
    onOpen: (Long) -> Unit,
    onScan: () -> Unit,
) {
    if (receipts != null && receipts.isEmpty()) {
        EmptyState("🧾", "No receipts yet", "Scanned receipts are kept here with their photos.") {
            AssistChip(onScan, label = { Text("Scan a receipt") })
        }
        return
    }
    val byMonth = receipts.orEmpty().groupBy { it.date.format(DateTimeFormatter.ofPattern("MMMM yyyy")) }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
        byMonth.forEach { (month, list) ->
            item(key = "h-$month") {
                SectionHeader(month, null)
                Text(
                    list.sumOf { it.total ?: 0.0 }.asMoney() + " across ${list.size} receipt${if (list.size > 1) "s" else ""}",
                    Modifier.padding(start = 32.dp, end = 32.dp, bottom = 8.dp), style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            itemsIndexed(list, key = { _, r -> r.id }) { i, r ->
                ListItem(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(stackShape(i, list.size)).clickable { onOpen(r.id) },
                    colors = ListItemDefaults.colors(
                        containerColor = if (r.id == selectedId) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
                    ),
                    leadingContent = {
                        val img = r.imagePaths.split('|').firstOrNull { it.isNotBlank() }
                        if (img != null) AsyncImage(
                            model = File(img), contentDescription = null, contentScale = ContentScale.Crop,
                            modifier = Modifier.size(48.dp).clip(MaterialTheme.shapes.small),
                        ) else EmojiBadge("🧾", 48.dp)
                    },
                    headlineContent = { Text(r.store, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text("${r.date.long()} · ${r.itemCount} items") },
                    trailingContent = { Text(r.total?.asMoney() ?: "—", style = MaterialTheme.typography.titleMedium) },
                )
            }
        }
    }
}

@Composable
fun ReceiptDetailPane(
    vm: MainViewModel,
    receiptId: Long,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenItem: (Long) -> Unit,
) {
    val receipt by remember(receiptId) { vm.receipt(receiptId) }.collectAsState(initial = null)
    val items by remember(receiptId) { vm.receiptItems(receiptId) }.collectAsState(initial = emptyList())
    val r = receipt ?: return
    var zoom by remember { mutableStateOf<String?>(null) }
    var showText by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    var alsoItems by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(r.store) },
                navigationIcon = { if (showBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete receipt") } },
            )
        },
    ) { pad ->
        LazyColumn(Modifier.fillMaxSize().padding(pad), contentPadding = PaddingValues(bottom = 120.dp)) {
            item {
                Column(Modifier.padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(r.date.long(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(r.total?.asMoney() ?: "No total found", style = MaterialTheme.typography.displaySmall)
                    val parts = listOfNotNull(r.subtotal?.let { "Subtotal ${it.asMoney()}" }, r.tax?.let { "Tax ${it.asMoney()}" })
                    if (parts.isNotEmpty()) Text(parts.joinToString(" · "), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            if (r.images.isNotEmpty()) item {
                LazyRow(contentPadding = PaddingValues(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(r.images) { p ->
                        AsyncImage(
                            model = File(p), contentDescription = "Receipt page", contentScale = ContentScale.Crop,
                            modifier = Modifier.width(140.dp).height(200.dp).clip(MaterialTheme.shapes.medium).clickable { zoom = p },
                        )
                    }
                }
            }
            item { SectionHeader("Items", items.size) }
            itemsIndexed(items, key = { _, i -> i.id }) { at, i ->
                ListItem(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(stackShape(at, items.size)).clickable { onOpenItem(i.id) },
                    colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    leadingContent = { CategoryBadge(i.category, 36.dp) },
                    headlineContent = { Text(i.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    supportingContent = { Text(i.rawName.ifBlank { i.category.label }, style = Mono) },
                    trailingContent = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            ExpiryPill(i); Spacer(Modifier.width(8.dp))
                            Text(i.price.asMoney(), style = MaterialTheme.typography.labelLarge)
                        }
                    },
                )
            }
            item {
                val transcript = remember(r, items) {
                    Transcript.build(
                        r.store, r.date, items.map { Transcript.Line(it.name, it.rawName, it.quantity, it.price) },
                        r.subtotal, r.tax, r.total, r.rawText,
                    )
                }
                TranscriptCard(transcript, open = showText, onToggle = { showText = !showText })
            }
        }
    }

    zoom?.let { ZoomImage(it) { zoom = null } }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete this receipt?") },
            text = {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.clickable { alsoItems = !alsoItems }) {
                    Checkbox(alsoItems, { alsoItems = it }); Text("Also delete its ${items.size} items")
                }
            },
            confirmButton = { TextButton({ vm.deleteReceipt(r, alsoItems); confirmDelete = false; onBack() }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

/** Full-screen pinch-to-zoom viewer. */
@Composable
fun ZoomImage(path: String, onClose: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    Dialog(onClose, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Box(Modifier.fillMaxSize().clip(MaterialTheme.shapes.extraSmall)) {
            AsyncImage(
                model = File(path), contentDescription = "Receipt", contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, z, _ ->
                            scale = (scale * z).coerceIn(1f, 6f)
                            offset = if (scale == 1f) Offset.Zero else offset + pan
                        }
                    }
                    .graphicsLayer { scaleX = scale; scaleY = scale; translationX = offset.x; translationY = offset.y },
            )
            IconButton(onClose, Modifier.align(Alignment.TopEnd).padding(16.dp)) { Icon(Icons.Filled.Close, "Close") }
        }
    }
}

/** The receipt as plain text, with copy and share. */
@Composable
fun TranscriptCard(text: String, open: Boolean, onToggle: () -> Unit) {
    val ctx = LocalContext.current
    val clipboard = LocalClipboardManager.current
    Card(
        Modifier.fillMaxWidth().padding(16.dp),
        shape = corner(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Transcript", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).padding(start = 4.dp))
                IconButton({ clipboard.setText(AnnotatedString(text)); Toast.makeText(ctx, "Transcript copied", Toast.LENGTH_SHORT).show() }) {
                    Icon(Icons.Filled.ContentCopy, "Copy transcript")
                }
                IconButton({
                    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
                    ctx.startActivity(Intent.createChooser(send, "Share transcript"))
                }) { Icon(Icons.Filled.Share, "Share transcript") }
            }
            TextButton(onToggle) { Text(if (open) "Hide transcript" else "Show transcript") }
            if (open) SelectionContainer {
                Text(text, style = Mono, modifier = Modifier.horizontalScroll(rememberScrollState()).padding(4.dp))
            }
        }
    }
}
