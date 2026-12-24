package com.l0gic0l.larder.ui.pantry

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.AssistChip
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.domain.Kind
import com.l0gic0l.larder.domain.Storage
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.components.EmptyState
import com.l0gic0l.larder.ui.components.ExpiryPill
import com.l0gic0l.larder.ui.components.SectionHeader
import com.l0gic0l.larder.ui.components.StatTile
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.short
import com.l0gic0l.larder.ui.expressive.stackShape
import com.l0gic0l.larder.ui.theme.LocalFreshness
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import java.time.LocalDate

private enum class PantryFilter(val label: String, val storage: Storage?) {
    ALL("All", null), FRIDGE("🧊 Fridge", Storage.FRIDGE), FREEZER("❄️ Freezer", Storage.FREEZER), PANTRY("🥫 Pantry", Storage.PANTRY)
}

@Composable
fun PantryList(
    vm: MainViewModel,
    items: List<ItemEntity>?,
    selectedId: Long?,
    undo: UndoBar,
    onOpen: (Long) -> Unit,
    onRecipes: () -> Unit,
    onScan: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(PantryFilter.ALL) }
    var categoryFilter by rememberSaveable { mutableStateOf<Category?>(null) }
    val today = LocalDate.now()
    val food = items.orEmpty().filter { it.kind == Kind.FOOD }
    val shown = food.filter { filter.storage == null || it.storage == filter.storage }
        .filter { categoryFilter == null || it.category == categoryFilter }
    val expired = shown.filter { it.expiryDate?.isBefore(today) == true }
    val soon = shown.filter { it.expiryDate?.let { d -> !d.isBefore(today) && !d.isAfter(today.plusDays(3)) } == true }
    val week = shown.filter { it.expiryDate?.let { d -> d.isAfter(today.plusDays(3)) && !d.isAfter(today.plusDays(10)) } == true }
    val later = shown.filter { it.expiryDate?.isAfter(today.plusDays(10)) == true }
    val noDate = shown.filter { it.expiryDate == null }

    if (items != null && food.isEmpty()) {
        EmptyState("🥫", "Your pantry is empty", "Scan a grocery receipt to fill it.") {
            AssistChip(onScan, label = { Text("Scan a receipt") })
        }
        return
    }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Past date", "${food.count { it.expiryDate?.isBefore(today) == true }}", Modifier.weight(1f))
                StatTile("Use soon", "${food.count { it.expiryDate?.let { d -> !d.isBefore(today) && !d.isAfter(today.plusDays(3)) } == true }}", Modifier.weight(1f), emphasis = true)
                StatTile("In stock", "${food.size}", Modifier.weight(1f))
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(PantryFilter.entries) { f ->
                    val n = if (f.storage == null) food.size else food.count { it.storage == f.storage }
                    FilterChip(f == filter, { filter = f }, label = { Text("${f.label}  $n") })
                }
                item {
                    AssistChip(onRecipes, label = { Text("What can I cook?") }, leadingIcon = { Icon(Icons.Filled.AutoAwesome, null) })
                }
            }
        }
        item {
            val cats = food.map { it.category }.distinct().sortedBy { it.ordinal }
            if (cats.size > 1) LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(cats) { c ->
                    FilterChip(c == categoryFilter, { categoryFilter = if (categoryFilter == c) null else c }, label = { Text("${c.emoji} ${c.label}") })
                }
            }
        }
        fun section(title: String, list: List<ItemEntity>) {
            if (list.isEmpty()) return
            item(key = "h-$title") { SectionHeader(title, list.size) }
            stack(vm, list, selectedId, undo, onOpen)
        }
        section("Past its date", expired)
        section("Use soon", soon)
        section("This week", week)
        section("Later", later)
        section("No date", noDate)
    }
}

private enum class ThingsFilter(val label: String) { ALL("All"), SUPPLIES("Household supplies"), OWNED("Belongings"), RETURNS("Returnable now") }

@Composable
fun ThingsList(
    vm: MainViewModel,
    items: List<ItemEntity>?,
    selectedId: Long?,
    undo: UndoBar,
    onOpen: (Long) -> Unit,
    onScan: () -> Unit,
) {
    var filter by rememberSaveable { mutableStateOf(ThingsFilter.ALL) }
    val today = LocalDate.now()
    val things = items.orEmpty().filter { it.kind == Kind.CONSUMABLE || it.kind == Kind.DURABLE }
    if (items != null && things.isEmpty()) {
        EmptyState("🧰", "Nothing here yet", "Things that aren't food go here, with return windows and warranties.") {
            AssistChip(onScan, label = { Text("Scan a receipt") })
        }
        return
    }
    val shown = when (filter) {
        ThingsFilter.ALL -> things
        ThingsFilter.SUPPLIES -> things.filter { it.kind == Kind.CONSUMABLE }
        ThingsFilter.OWNED -> things.filter { it.kind == Kind.DURABLE }
        ThingsFilter.RETURNS -> things.filter { it.returnBy?.isBefore(today) == false }.sortedBy { it.returnBy }
    }
    val grouped = shown.groupBy { it.category }.toSortedMap(compareBy { it.ordinal })
    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 112.dp)) {
        item {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Owned", "${things.size}", Modifier.weight(1f))
                StatTile("Returnable", "${things.count { it.returnBy?.isBefore(today) == false }}", Modifier.weight(1f), emphasis = true)
                StatTile("Value", "\$" + "%,.0f".format(things.sumOf { it.price }), Modifier.weight(1f))
            }
        }
        item {
            LazyRow(contentPadding = PaddingValues(horizontal = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(ThingsFilter.entries) { f -> FilterChip(f == filter, { filter = f }, label = { Text(f.label) }) }
            }
        }
        grouped.forEach { (cat, list) ->
            item(key = "h-${cat.name}") { SectionHeader("${cat.emoji} ${cat.label}", list.size) }
            stack(vm, list, selectedId, undo, onOpen)
        }
    }
}

/** Items in a stack of cards, each to swipe on its own. */
private fun LazyListScope.stack(vm: MainViewModel, list: List<ItemEntity>, selectedId: Long?, undo: UndoBar, onOpen: (Long) -> Unit) =
    itemsIndexed(list, key = { _, item -> item.id }) { i, item ->
        val shape = stackShape(i, list.size)
        Box(Modifier.animateItem().padding(horizontal = 16.dp, vertical = 1.dp)) {
            SwipeRow(vm, item, undo, shape) { ItemRow(item, item.id == selectedId, shape, onOpen) }
        }
    }

@Composable
fun ItemRow(item: ItemEntity, selected: Boolean, shape: Shape, onOpen: (Long) -> Unit) {
    val today = LocalDate.now()
    val supporting = buildList {
        if (item.kind == Kind.FOOD) add(item.storage.label)
        if (item.brand.isNotBlank()) add(item.brand)
        add(if (item.store.isNotBlank()) "${item.store} · ${item.purchaseDate.short()}" else item.purchaseDate.short())
        if (item.openedDate != null) add("opened")
        if (item.location.isNotBlank()) add(item.location)
    }.joinToString(" · ")
    ListItem(
        modifier = Modifier
            .clip(shape)
            .clickable { onOpen(item.id) },
        colors = ListItemDefaults.colors(
            containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainer,
        ),
        leadingContent = { CategoryBadge(item.category) },
        headlineContent = { Text(item.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = { Text(supporting, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        trailingContent = {
            when {
                item.expiryDate != null -> ExpiryPill(item)
                item.returnBy != null && !item.returnBy.isBefore(today) -> Pill("Return " + item.returnBy.format(java.time.format.DateTimeFormatter.ofPattern("MMM d")))
                else -> Text(item.price.asMoney(), style = MaterialTheme.typography.labelLarge)
            }
        },
    )
}

@Composable
private fun Pill(text: String) {
    Surface(color = MaterialTheme.colorScheme.tertiaryContainer, contentColor = MaterialTheme.colorScheme.onTertiaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}

/**
 * The Undo bar. It belongs to the screen, not to the row that was swiped: that row leaves the list at
 * once, and anything it started stops with it.
 */
class UndoBar(private val host: SnackbarHostState, private val scope: CoroutineScope) {
    fun show(message: String, undo: () -> Unit) {
        scope.launch {
            // A newer action replaces the bar rather than queueing behind it.
            host.currentSnackbarData?.dismiss()
            val r = host.showSnackbar(message, actionLabel = "Undo", withDismissAction = true, duration = SnackbarDuration.Short)
            if (r == SnackbarResult.ActionPerformed) undo()
        }
    }
}

@Composable
fun rememberUndoBar(host: SnackbarHostState): UndoBar {
    val scope = rememberCoroutineScope()
    return remember(host, scope) { UndoBar(host, scope) }
}

/** Swipe right = used up, swipe left = thrown out / gone, with Undo. */
@Composable
fun SwipeRow(vm: MainViewModel, item: ItemEntity, undo: UndoBar, shape: Shape, content: @Composable () -> Unit) {
    val leftStatus = if (item.kind == Kind.FOOD) ItemStatus.WASTED else if (item.kind == Kind.DURABLE) ItemStatus.GONE else ItemStatus.USED
    val state = rememberSwipeToDismissBoxState()
    val f = LocalFreshness.current
    SwipeToDismissBox(
        state = state,
        onDismiss = { value ->
            val status = if (value == SwipeToDismissBoxValue.StartToEnd) ItemStatus.USED else leftStatus
            vm.setStatus(item, status)
            undo.show("${item.name}: ${status.label.lowercase()}") { vm.restore(item) }
        },
        backgroundContent = {
            val dir = state.dismissDirection
            val color by animateColorAsState(
                when (dir) {
                    SwipeToDismissBoxValue.StartToEnd -> f.fresh
                    SwipeToDismissBoxValue.EndToStart -> f.expired
                    else -> Color.Transparent
                }, label = "swipe",
            )
            Box(
                Modifier.fillMaxSize().background(color, shape).padding(horizontal = 24.dp),
                contentAlignment = if (dir == SwipeToDismissBoxValue.StartToEnd) Alignment.CenterStart else Alignment.CenterEnd,
            ) {
                if (dir == SwipeToDismissBoxValue.StartToEnd) Icon(Icons.Filled.CheckCircle, "Used", tint = f.onFresh)
                else if (dir == SwipeToDismissBoxValue.EndToStart) Icon(Icons.Filled.DeleteSweep, "Discard", tint = f.onExpired)
            }
        },
    ) { content() }
}
