package com.l0gic0l.larder.ui.item

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Event
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.l0gic0l.larder.data.DraftItem
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.estimateExpiry
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.domain.Stores
import com.l0gic0l.larder.ui.components.DatePickDialog
import com.l0gic0l.larder.ui.components.long
import java.time.LocalDate

/** The editable subset shared by draft (review) items and saved items. */
data class EditFields(
    val name: String,
    val brand: String,
    val category: Category,
    val storage: Storage,
    val quantity: String,
    val price: String,
    val purchase: LocalDate,
    val expiry: LocalDate?,
    val expiryManual: Boolean,
    val returnBy: LocalDate?,
    val warrantyUntil: LocalDate?,
    val location: String,
    val notes: String,
    /** Where it was bought: return windows depend on the store. */
    val store: String = "",
)

fun DraftItem.toFields(purchase: LocalDate, store: String? = null) = EditFields(
    name, brand, category, storage, qty(quantity), "%.2f".format(price), purchase, expiry, expiryManual, returnBy, warrantyUntil, "", "",
    store.orEmpty(),
)
fun DraftItem.apply(f: EditFields) = copy(
    name = f.name.trim(), brand = f.brand.trim(), category = f.category,
    storage = if (f.category.kind == Kind.FOOD) f.storage else Storage.NONE,
    quantity = f.quantity.toDoubleOrNull() ?: quantity, price = f.price.toDoubleOrNull() ?: price,
    expiry = f.expiry, expiryManual = f.expiryManual, returnBy = f.returnBy, warrantyUntil = f.warrantyUntil, edited = true,
    include = f.category != Category.FEE || include,
)
fun ItemEntity.toFields() = EditFields(
    name, brand, category, storage, qty(quantity), "%.2f".format(price), purchaseDate, expiryDate, !expiryEstimated,
    returnBy, warrantyUntil, location, notes, store,
)
fun ItemEntity.apply(f: EditFields) = copy(
    name = f.name.trim(), brand = f.brand.trim(), category = f.category,
    storage = if (f.category.kind == Kind.FOOD) f.storage else Storage.NONE,
    quantity = f.quantity.toDoubleOrNull() ?: quantity, price = f.price.toDoubleOrNull() ?: price,
    purchaseDate = f.purchase, expiryDate = f.expiry, expiryEstimated = !f.expiryManual,
    returnBy = f.returnBy, warrantyUntil = f.warrantyUntil, location = f.location.trim(), notes = f.notes.trim(),
)

private fun qty(q: Double) = if (q % 1.0 == 0.0) q.toInt().toString() else "%.2f".format(q)

private enum class DateField { PURCHASE, EXPIRY, RETURN, WARRANTY }

/** Full-screen editor dialog. */
@Composable
fun ItemEditorDialog(
    title: String,
    initial: EditFields,
    showDetails: Boolean = true,
    onDismiss: () -> Unit,
    onSave: (EditFields) -> Unit,
) {
    var f by remember { mutableStateOf(initial) }
    var picking by remember { mutableStateOf<DateField?>(null) }

    Dialog(onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(title) },
                    navigationIcon = { IconButton(onDismiss) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                    actions = {
                        Button({ onSave(f) }, enabled = f.name.isNotBlank(), modifier = Modifier.padding(end = 12.dp)) { Text("Save") }
                    },
                )
            },
        ) { pad ->
            Column(
                Modifier.fillMaxSize().padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    f.name, { f = f.copy(name = it) }, label = { Text("Name") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                OutlinedTextField(
                    f.brand, { f = f.copy(brand = it) }, label = { Text("Brand") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        f.quantity, { f = f.copy(quantity = it) }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(1f),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                    OutlinedTextField(
                        f.price, { f = f.copy(price = it) }, label = { Text("Price") }, prefix = { Text("$") }, singleLine = true,
                        modifier = Modifier.weight(1f), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                    )
                }

                Text("Category", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                CategoryPicker(f.category) { c ->
                    val st = if (c.kind == Kind.FOOD) (if (f.storage == Storage.NONE || f.category.kind != Kind.FOOD) c.defaultStorage else f.storage) else Storage.NONE
                    f = f.copy(
                        category = c, storage = st,
                        expiry = if (f.expiryManual) f.expiry else estimateExpiry(c, st, f.purchase, f.name),
                        returnBy = if (c.returnDays == null) f.returnBy
                            else Stores.returnDays(f.store, c, f.brand)?.let { f.purchase.plusDays(it.toLong()) },
                        warrantyUntil = c.warrantyDays?.let { f.purchase.plusDays(it.toLong()) } ?: f.warrantyUntil,
                    )
                }

                if (f.category.kind == Kind.FOOD) {
                    Text("Kept in", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    StoragePicker(f.storage) { s ->
                        f = f.copy(storage = s, expiry = if (f.expiryManual) f.expiry else estimateExpiry(f.category, s, f.purchase, f.name))
                    }
                }

                Text("Dates", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    AssistChip({ picking = DateField.PURCHASE }, label = { Text("Bought ${f.purchase.long()}") }, leadingIcon = { Icon(Icons.Filled.Event, null) })
                    if (f.category.kind != Kind.DURABLE || f.expiry != null)
                        AssistChip({ picking = DateField.EXPIRY }, label = { Text(f.expiry?.let { "Use by ${it.long()}" } ?: "Set use-by date") })
                    if (f.category.kind != Kind.FOOD) {
                        AssistChip({ picking = DateField.RETURN }, label = { Text(f.returnBy?.let { "Return by ${it.long()}" } ?: "Set return window") })
                        AssistChip({ picking = DateField.WARRANTY }, label = { Text(f.warrantyUntil?.let { "Warranty to ${it.long()}" } ?: "Set warranty") })
                    }
                }

                if (showDetails) {
                    OutlinedTextField(
                        f.location, { f = f.copy(location = it) }, label = { Text("Where it is (optional)") },
                        placeholder = { Text("Garage shelf, top cupboard…") }, singleLine = true, modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        f.notes, { f = f.copy(notes = it) }, label = { Text("Notes") }, minLines = 2, modifier = Modifier.fillMaxWidth(),
                    )
                }
                Spacer(Modifier.height(32.dp))
            }
        }
    }

    picking?.let { which ->
        val init = when (which) {
            DateField.PURCHASE -> f.purchase; DateField.EXPIRY -> f.expiry
            DateField.RETURN -> f.returnBy; DateField.WARRANTY -> f.warrantyUntil
        }
        DatePickDialog(init, onDismiss = { picking = null }, allowClear = which != DateField.PURCHASE, onPick = { d ->
            f = when (which) {
                DateField.PURCHASE -> if (d == null) f else {
                    val shift = java.time.temporal.ChronoUnit.DAYS.between(f.purchase, d)
                    f.copy(purchase = d, expiry = if (f.expiryManual) f.expiry else f.expiry?.plusDays(shift))
                }
                DateField.EXPIRY -> f.copy(expiry = d, expiryManual = true)
                DateField.RETURN -> f.copy(returnBy = d)
                DateField.WARRANTY -> f.copy(warrantyUntil = d)
            }
            picking = null
        })
    }
}

@Composable
fun CategoryPicker(selected: Category, onPick: (Category) -> Unit) {
    var showAll by remember { mutableStateOf(false) }
    val groups = listOf(
        "Food & drink" to Category.food,
        "Household & personal" to Category.entries.filter { it.kind == Kind.CONSUMABLE },
        "Belongings" to Category.entries.filter { it.kind == Kind.DURABLE },
        "Not an item" to listOf(Category.FEE),
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val visible = if (showAll) groups else groups.filter { (_, cats) -> selected in cats }
        visible.forEach { (label, cats) ->
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                cats.forEach { c ->
                    FilterChip(selected = c == selected, onClick = { onPick(c) }, label = { Text("${c.emoji} ${c.label}") })
                }
            }
        }
        if (!showAll) AssistChip({ showAll = true }, label = { Text("Show all categories") })
    }
}

@Composable
fun StoragePicker(selected: Storage, onPick: (Storage) -> Unit) {
    val options = listOf(Storage.FRIDGE, Storage.FREEZER, Storage.PANTRY)
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, s ->
            SegmentedButton(
                selected = s == selected, onClick = { onPick(s) },
                shape = SegmentedButtonDefaults.itemShape(i, options.size),
                label = { Text("${s.emoji} ${s.label}") },
            )
        }
    }
}
