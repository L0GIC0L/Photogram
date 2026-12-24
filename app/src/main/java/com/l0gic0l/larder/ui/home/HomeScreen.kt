package com.l0gic0l.larder.ui.home

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.staggeredgrid.LazyVerticalStaggeredGrid
import androidx.compose.foundation.lazy.staggeredgrid.StaggeredGridCells
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.Overview
import com.l0gic0l.larder.data.ShoppingEntity
import com.l0gic0l.larder.domain.CookIdea
import com.l0gic0l.larder.domain.ItemStatus
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.Stats
import com.l0gic0l.larder.ui.Tab
import com.l0gic0l.larder.ui.components.CategoryBadge
import com.l0gic0l.larder.ui.components.EmojiBadge
import com.l0gic0l.larder.ui.components.EmptyState
import com.l0gic0l.larder.ui.components.ExpiryPill
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.components.relativeDays
import com.l0gic0l.larder.ui.insights.budgetLeft
import com.l0gic0l.larder.ui.motion.pressScale
import com.l0gic0l.larder.ui.pantry.SwipeRow
import com.l0gic0l.larder.ui.pantry.UndoBar
import com.l0gic0l.larder.ui.theme.corner
import java.time.LocalDate
import java.time.format.DateTimeFormatter

/** The dashboard: food to use soon, what to cook with it, return windows, the shopping list and this month's spending. */
@Composable
fun HomeScreen(
    vm: MainViewModel,
    undo: UndoBar,
    overview: Overview?,
    /** Everything in stock, to find the food a cooked meal used. */
    stock: List<ItemEntity>,
    shopping: List<ShoppingEntity>,
    stats: Stats,
    budget: Int,
    empty: Boolean,
    hasReceipts: Boolean,
    onOpenItem: (ItemEntity) -> Unit,
    onGo: (Tab) -> Unit,
    onCook: (CookIdea) -> Unit,
    onMoreIdeas: () -> Unit,
    onScan: () -> Unit,
) {
    if (empty) {
        EmptyState("🧺", "Nothing in stock yet", "Scan a grocery receipt to see what to use up and cook.") {
            AssistChip(onScan, label = { Text("Scan a receipt") })
        }
        return
    }
    if (overview == null) return
    // One column folded, two side by side unfolded.
    LazyVerticalStaggeredGrid(
        columns = StaggeredGridCells.Adaptive(320.dp),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 112.dp),
        verticalItemSpacing = 12.dp,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item(key = "soon") { UseSoonCard(vm, undo, overview, onOpenItem, onGo) }
        item(key = "cook") {
            val byId = remember(stock) { stock.associateBy { it.id } }
            CookCard(overview.ideas, onCook, onMoreIdeas) { used ->
                // Each one as if swiped: on the shopping list if that's switched on, and all back with Undo.
                val food = used.mapNotNull { byId[it] }
                food.forEach { vm.setStatus(it, ItemStatus.USED) }
                undo.show(if (food.size == 1) "${food[0].name}: used up" else "${food.size} items used up") { food.forEach(vm::restore) }
            }
        }
        if (overview.returns.isNotEmpty()) item(key = "returns") { ReturnsCard(overview.returns, onOpenItem) }
        item(key = "list") { ShoppingCard(shopping.filter { !it.done }) { onGo(Tab.LIST) } }
        if (hasReceipts) item(key = "month") { MonthCard(stats, budget) { onGo(Tab.INSIGHTS) } }
    }
}

@Composable
private fun UseSoonCard(vm: MainViewModel, undo: UndoBar, o: Overview, onOpenItem: (ItemEntity) -> Unit, onGo: (Tab) -> Unit) {
    HomeCard("Use soon", count = o.useSoon.size) {
        if (o.useSoon.isEmpty()) Note("Nothing due in the next ${Overview.SOON_DAYS} days.")
        o.useSoon.take(SHOWN).forEach { item ->
            // Swiped like in the pantry: right for used up, left for thrown out. Keyed, so a row's swipe stays with its food.
            key(item.id) {
                SwipeRow(vm, item, undo, RectangleShape) {
                    Line(
                        item.name, onClick = { onOpenItem(item) }, leading = { CategoryBadge(item.category, 36.dp) }, trailing = { ExpiryPill(item) },
                        color = MaterialTheme.colorScheme.surfaceContainer,
                    )
                }
            }
        }
        if (o.useSoon.size > SHOWN) TextButton({ onGo(Tab.PANTRY) }, Modifier.padding(start = 8.dp)) { Text("See all ${o.useSoon.size}") }
        if (o.pastDate > 0) {
            Line(
                o.pastDateNote.orEmpty(),
                onClick = { onGo(Tab.PANTRY) },
                leading = { Icon(Icons.Filled.ErrorOutline, null, Modifier.padding(horizontal = 6.dp), tint = MaterialTheme.colorScheme.error) },
            )
        }
    }
}

@Composable
private fun CookCard(ideas: List<CookIdea>, onCook: (CookIdea) -> Unit, onMore: () -> Unit, onUsedUp: (List<Long>) -> Unit) {
    var cooked by remember { mutableStateOf<CookIdea?>(null) }
    HomeCard("What to cook") {
        if (ideas.isEmpty()) Note("No ideas from what's in stock yet.")
        ideas.forEach { idea ->
            Line(
                idea.name,
                supporting = idea.uses.joinToString(" · ") { it.name },
                onClick = { onCook(idea) },
                leading = { EmojiBadge(idea.emoji, 36.dp) },
                trailing = {
                    TextButton({ cooked = idea }, Modifier.semantics { contentDescription = "Cooked ${idea.name}" }) { Text("Cooked") }
                },
            )
        }
        TextButton(onMore, Modifier.padding(start = 8.dp)) {
            Icon(Icons.Filled.AutoAwesome, null, Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("More ideas")
        }
    }
    cooked?.let { idea -> CookedDialog(idea, onDismiss = { cooked = null }) { ids -> cooked = null; onUsedUp(ids) } }
}

/** After cooking: tick the food that's finished. Nothing is ticked to start with; most meals leave some eggs or cheese. */
@Composable
private fun CookedDialog(idea: CookIdea, onDismiss: () -> Unit, onUsedUp: (List<Long>) -> Unit) {
    var ticked by remember(idea) { mutableStateOf(emptySet<Long>()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(idea.name) },
        text = {
            Column {
                Text("Tick what's used up.", style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(8.dp))
                idea.uses.forEach { food ->
                    Row(
                        Modifier.fillMaxWidth()
                            .toggleable(food.id in ticked, role = Role.Checkbox) { on -> ticked = if (on) ticked + food.id else ticked - food.id }
                            .padding(vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(food.id in ticked, onCheckedChange = null)
                        Spacer(Modifier.width(12.dp))
                        Text(food.name, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                }
            }
        },
        confirmButton = { TextButton({ onUsedUp(ticked.toList()) }, enabled = ticked.isNotEmpty()) { Text("Used up") } },
        dismissButton = { TextButton(onDismiss) { Text("Cancel") } },
    )
}

@Composable
private fun ReturnsCard(returns: List<ItemEntity>, onOpenItem: (ItemEntity) -> Unit) {
    val day = DateTimeFormatter.ofPattern("MMM d")
    HomeCard("Return windows", count = returns.size) {
        returns.take(SHOWN).forEach { item ->
            val by = item.returnBy ?: return@forEach
            Line(
                item.name,
                supporting = "Return by ${by.format(day)}",
                onClick = { onOpenItem(item) },
                leading = { CategoryBadge(item.category, 36.dp) },
                trailing = { Pill(relativeDays(by)) },
            )
        }
    }
}

@Composable
private fun ShoppingCard(open: List<ShoppingEntity>, onClick: () -> Unit) {
    HomeCard("Shopping list", count = open.size, onClick = onClick) {
        Note(if (open.isEmpty()) "Nothing on the list." else open.take(5).joinToString(" · ") { it.name } + if (open.size > 5) " …" else "")
    }
}

@Composable
private fun MonthCard(stats: Stats, budget: Int, onClick: () -> Unit) {
    val today = LocalDate.now()
    HomeCard("Spent in ${today.format(DateTimeFormatter.ofPattern("MMMM"))}", onClick = onClick) {
        Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(stats.monthSpend.asMoney(), style = MaterialTheme.typography.headlineSmall)
            if (budget > 0) {
                val over = stats.monthSpend > budget
                LinearWavyProgressIndicator(
                    progress = { (stats.monthSpend / budget).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text(
                    budgetLeft(stats.monthSpend, budget, today),
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (stats.lastMonthSpend > 0) {
                Text("${stats.lastMonthSpend.asMoney()} last month", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

private const val SHOWN = 5

@Composable
private fun HomeCard(title: String, count: Int = 0, onClick: (() -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    val colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
    val body: @Composable ColumnScope.() -> Unit = {
        Column(Modifier.fillMaxWidth().padding(vertical = 12.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                if (count > 0) Pill("$count")
            }
            content()
        }
    }
    if (onClick != null) {
        val interaction = remember { MutableInteractionSource() }
        Card(onClick = onClick, modifier = Modifier.pressScale(interaction, to = 0.97f), shape = corner(24.dp), colors = colors, interactionSource = interaction, content = body)
    } else Card(shape = corner(24.dp), colors = colors, content = body)
}

@Composable
private fun Line(
    text: String,
    supporting: String? = null,
    onClick: () -> Unit,
    leading: @Composable () -> Unit,
    trailing: (@Composable () -> Unit)? = null,
    /** Solid under a swipe, so the colour behind shows only where the row has moved away. */
    color: Color = Color.Transparent,
) {
    ListItem(
        modifier = Modifier.clickable(onClick = onClick),
        colors = ListItemDefaults.colors(containerColor = color),
        leadingContent = leading,
        headlineContent = { Text(text, maxLines = 1, overflow = TextOverflow.Ellipsis) },
        supportingContent = supporting?.let { { Text(it, maxLines = 2, overflow = TextOverflow.Ellipsis) } },
        trailingContent = trailing,
    )
}

@Composable
private fun Note(text: String) {
    Text(
        text,
        Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Pill(text: String) {
    Surface(color = MaterialTheme.colorScheme.secondaryContainer, contentColor = MaterialTheme.colorScheme.onSecondaryContainer, shape = MaterialTheme.shapes.extraLarge) {
        Text(text, Modifier.padding(horizontal = 10.dp, vertical = 4.dp), style = MaterialTheme.typography.labelMedium)
    }
}
