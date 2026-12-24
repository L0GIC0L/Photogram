package com.l0gic0l.larder.ui.item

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
import androidx.compose.material.icons.automirrored.filled.AssignmentReturn
import androidx.compose.material.icons.filled.AcUnit
import androidx.compose.material.icons.filled.AddShoppingCart
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.DocumentScanner
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Kitchen
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Inventory2
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.rememberDocumentScanner
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.components.ExpiryPill
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.long
import com.l0gic0l.larder.ui.components.relativeDays
import com.l0gic0l.larder.ui.theme.LocalFreshness
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import com.l0gic0l.larder.ui.components.PriceHistoryCard
import com.l0gic0l.larder.ui.theme.corner
import java.time.LocalDate
import java.time.temporal.ChronoUnit

@Composable
fun ItemDetailPane(
    vm: MainViewModel,
    itemId: Long,
    showBack: Boolean,
    onBack: () -> Unit,
    onOpenReceipt: (Long) -> Unit,
) {
    // Nothing until the first answer; then the item, or null if it was deleted after a widget or search showed it.
    val loaded by remember(itemId) { vm.item(itemId).map { Loaded(it) } }.collectAsState(initial = null)
    val found = loaded ?: return
    val it = found.item ?: return Gone(showBack, onBack)
    var editing by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scanDate = rememberDocumentScanner(pageLimit = 1) { uris ->
        scope.launch {
            val d = vm.readExpiry(uris.first())
            if (d != null) {
                vm.setExpiry(it, d)
                android.widget.Toast.makeText(ctx, "Use-by set to ${d.long()}", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                android.widget.Toast.makeText(ctx, "Couldn't find a date. Try closer, or set it by hand.", android.widget.Toast.LENGTH_LONG).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {},
                navigationIcon = { if (showBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = {
                    IconButton({ editing = true }) { Icon(Icons.Filled.Edit, "Edit") }
                    IconButton({ confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                },
            )
        },
    ) { pad ->
        Column(
            Modifier.fillMaxSize().padding(pad).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CategoryBadge(it.category, 64.dp)
                Spacer(Modifier.width(16.dp))
                Column(Modifier.weight(1f)) {
                    Text(it.name, style = MaterialTheme.typography.headlineSmall)
                    val sub = listOf(it.brand, it.category.label).filter { s -> s.isNotBlank() }.joinToString(" · ")
                    Text(sub, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }

            if (it.status != ItemStatus.ACTIVE) {
                Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    Row(Modifier.padding(16.dp).fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${it.status.label}${it.statusDate?.let { d -> " · ${d.long()}" } ?: ""}", Modifier.weight(1f))
                        TextButton({ vm.setStatus(it, ItemStatus.ACTIVE) }) { Icon(Icons.Filled.Restore, null); Spacer(Modifier.width(6.dp)); Text("Back in stock") }
                    }
                }
            }

            if (it.kind == Kind.FOOD || it.expiryDate != null) ExpiryCard(it, onScan = scanDate)
            if (it.kind != Kind.FOOD) OwnershipCard(it)

            if (it.status == ItemStatus.ACTIVE) {
                Text("Actions", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (it.kind == Kind.FOOD) {
                        Action(Icons.Filled.CheckCircle, "Used up") { vm.setStatus(it, ItemStatus.USED) }
                        Action(Icons.Filled.DeleteSweep, "Thrown out") { vm.setStatus(it, ItemStatus.WASTED) }
                        if (it.openedDate == null) Action(Icons.Filled.LockOpen, "Opened") { vm.opened(it) }
                        if (it.storage != Storage.FRIDGE) Action(Icons.Filled.Kitchen, "To fridge") { vm.move(it, Storage.FRIDGE) }
                        if (it.storage != Storage.FREEZER) Action(Icons.Filled.AcUnit, "Freeze it") { vm.move(it, Storage.FREEZER) }
                        if (it.storage != Storage.PANTRY) Action(Icons.Filled.Inventory2, "To pantry") { vm.move(it, Storage.PANTRY) }
                    } else if (it.kind == Kind.CONSUMABLE) {
                        Action(Icons.Filled.CheckCircle, "Used up") { vm.setStatus(it, ItemStatus.USED) }
                    } else {
                        Action(Icons.AutoMirrored.Filled.AssignmentReturn, "Returned") { vm.setStatus(it, ItemStatus.RETURNED) }
                        Action(Icons.Filled.DeleteSweep, "Sold / gone") { vm.setStatus(it, ItemStatus.GONE) }
                    }
                    Action(Icons.Filled.AddShoppingCart, "Add to list") { vm.setStatus(it, it.status, addToList = true) }
                }
            }

            Text("Purchase", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
            Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Fact("Bought", "${it.purchaseDate.long()} (${relativeDays(it.purchaseDate)})")
                    if (it.store.isNotBlank()) Fact("Store", it.store)
                    Fact("Paid", it.price.asMoney() + if (it.quantity != 1.0) "  ×${"%.2f".format(it.quantity).trimEnd('0').trimEnd('.')}" else "")
                    if (it.location.isNotBlank()) Fact("Where", it.location)
                    if (it.rawName.isNotBlank()) Fact("Receipt line", it.rawName)
                    Fact("Identified by", it.source.label)
                    if (it.notes.isNotBlank()) { HorizontalDivider(); Text(it.notes) }
                    it.receiptId?.let { rid ->
                        OutlinedButton({ onOpenReceipt(rid) }) { Text("View receipt") }
                    }
                }
            }
            val history by remember(it.name) { vm.priceHistory(it.name) }.collectAsState(initial = emptyList())
            if (history.size >= 2) {
                Text("Price history", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                PriceHistoryCard(history)
            }
            Spacer(Modifier.height(120.dp))
        }
    }

    if (editing) {
        ItemEditorDialog("Edit item", it.toFields(), onDismiss = { editing = false }) { f ->
            vm.save(it.apply(f)); editing = false
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Delete ${it.name}?") },
            text = { Text("This deletes it for good. To keep its history, mark it used or thrown out.") },
            confirmButton = { TextButton({ vm.delete(it); confirmDelete = false; onBack() }) { Text("Delete") } },
            dismissButton = { TextButton({ confirmDelete = false }) { Text("Cancel") } },
        )
    }
}

private data class Loaded(val item: ItemEntity?)

@Composable
private fun Gone(showBack: Boolean, onBack: () -> Unit) {
    Scaffold(
        topBar = { TopAppBar(title = {}, navigationIcon = { if (showBack) IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } }) },
    ) { pad ->
        com.l0gic0l.larder.ui.components.EmptyState("🗑️", "No longer in Larder", "It was deleted.", Modifier.padding(pad))
    }
}

@Composable
private fun Action(icon: ImageVector, label: String, onClick: () -> Unit) {
    FilledTonalButton(onClick) { Icon(icon, null); Spacer(Modifier.width(8.dp)); Text(label) }
}

@Composable
private fun Fact(label: String, value: String) {
    Row {
        Text(label, Modifier.width(120.dp), color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun ExpiryCard(item: ItemEntity, onScan: () -> Unit) {
    val today = LocalDate.now()
    val exp = item.expiryDate
    val f = LocalFreshness.current
    Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(item.storage.let { "${it.emoji} ${it.label}" }, style = MaterialTheme.typography.labelLarge)
                    Text(
                        exp?.let { if (it.isBefore(today)) "Past its date" else "Good until ${it.long()}" } ?: "No use-by date",
                        style = MaterialTheme.typography.titleLarge,
                    )
                    exp?.let { Text(relativeDays(it) + if (item.expiryEstimated) " · estimated" else " · from the package", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                    item.openedDate?.let { Text("Opened ${it.long()}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                }
                ExpiryPill(item)
            }
            if (exp != null) {
                val life = ChronoUnit.DAYS.between(item.purchaseDate, exp).coerceAtLeast(1)
                val left = ChronoUnit.DAYS.between(today, exp).coerceIn(0, life)
                val frac = left.toFloat() / life
                LinearProgressIndicator(
                    progress = { frac }, modifier = Modifier.fillMaxWidth(),
                    color = when { frac <= 0f -> f.onExpired; frac < 0.25f -> f.onSoon; else -> MaterialTheme.colorScheme.primary },
                )
            }
            AssistChip(onScan, label = { Text("Scan date on package") }, leadingIcon = { Icon(Icons.Filled.DocumentScanner, null) })
        }
    }
}

@Composable
private fun OwnershipCard(item: ItemEntity) {
    val today = LocalDate.now()
    if (item.returnBy == null && item.warrantyUntil == null) return
    Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            item.returnBy?.let { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.AutoMirrored.Filled.AssignmentReturn, null); Spacer(Modifier.width(12.dp))
                    Column {
                        Text(if (d.isBefore(today)) "Return window closed" else "Returnable until ${d.long()}", style = MaterialTheme.typography.titleMedium)
                        Text(relativeDays(d), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            item.warrantyUntil?.let { d ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.Verified, null); Spacer(Modifier.width(12.dp))
                    Column {
                        Text(if (d.isBefore(today)) "Warranty ended" else "Warranty until ${d.long()}", style = MaterialTheme.typography.titleMedium)
                        Text("Typical maker's warranty: check the box for exact terms", color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
