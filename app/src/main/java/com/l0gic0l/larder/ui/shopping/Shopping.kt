package com.l0gic0l.larder.ui.shopping

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.ShoppingEntity
import com.l0gic0l.larder.domain.PriceInsights
import com.l0gic0l.larder.domain.Prices
import com.l0gic0l.larder.domain.StoreComparison
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.components.unitLabel
import com.l0gic0l.larder.ui.components.EmptyState
import com.l0gic0l.larder.ui.components.SectionHeader
import com.l0gic0l.larder.ui.expressive.stackShape

@Composable
fun ShoppingScreen(vm: MainViewModel, list: List<ShoppingEntity>, restock: List<ItemEntity>, prices: PriceInsights = PriceInsights()) {
    var text by rememberSaveable { mutableStateOf("") }
    val open = list.filter { !it.done }
    val done = list.filter { it.done }
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
        item {
            OutlinedTextField(
                text, { text = it }, Modifier.fillMaxWidth().padding(16.dp),
                placeholder = { Text("Add to the list") }, singleLine = true,
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { vm.addShopping(text); text = "" }),
                trailingIcon = { IconButton({ vm.addShopping(text); text = "" }, enabled = text.isNotBlank()) { Icon(Icons.Filled.Add, "Add") } },
            )
        }
        if (restock.isNotEmpty()) item {
            SectionHeader("Recently used up")
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(restock, key = { it.id }) { i ->
                    SuggestionChip({ vm.addShopping(i.name) }, label = { Text("${i.category.emoji} ${i.name}") })
                }
            }
        }
        if (open.isEmpty() && done.isEmpty()) item {
            EmptyState("📝", "List is empty", "Add things here or from any item. A scanned receipt ticks them off.")
        }
        if (open.isNotEmpty()) {
            val grouped = open.groupBy { it.category }.toSortedMap(compareBy { it.ordinal })
            grouped.forEach { (cat, l) ->
                item(key = "h-${cat.name}") { SectionHeader("${cat.emoji} ${cat.label}", l.size) }
                itemsIndexed(l, key = { _, s -> s.id }) { i, s -> ShopRow(vm, s, stackShape(i, l.size), Modifier.animateItem(), prices.cheapestFor(s.name)) }
            }
        }
        if (done.isNotEmpty()) {
            item(key = "done") {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    SectionHeader("Done", done.size, Modifier.weight(1f))
                    TextButton(vm::clearDone, Modifier.padding(end = 12.dp)) { Text("Clear") }
                }
            }
            itemsIndexed(done, key = { _, s -> s.id }) { i, s -> ShopRow(vm, s, stackShape(i, done.size), Modifier.animateItem()) }
        }
    }
}

@Composable
private fun ShopRow(vm: MainViewModel, s: ShoppingEntity, shape: Shape, modifier: Modifier, cheapest: StoreComparison? = null) {
    ListItem(
        modifier = modifier.padding(horizontal = 16.dp, vertical = 1.dp).clip(shape).clickable { vm.toggleShopping(s) },
        colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        leadingContent = { Checkbox(s.done, { vm.toggleShopping(s) }) },
        headlineContent = {
            Text(
                s.name,
                textDecoration = if (s.done) TextDecoration.LineThrough else null,
                color = if (s.done) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.onSurface,
            )
        },
        supportingContent = cheapest?.let { c ->
            {
                val same = Prices.key(c.cheapest.name) == Prices.key(s.name)
                Text("Cheapest lately at ${c.cheapest.store}: ${c.cheapest.unitLabel()}" + if (same) "" else " (${c.cheapest.name})")
            }
        },
        trailingContent = { IconButton({ vm.deleteShopping(s) }) { Icon(Icons.Filled.Close, "Remove") } },
    )
}
