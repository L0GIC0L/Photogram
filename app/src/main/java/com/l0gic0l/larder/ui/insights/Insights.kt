package com.l0gic0l.larder.ui.insights

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.ui.Stats
import com.l0gic0l.larder.ui.components.EmptyState
import com.l0gic0l.larder.ui.components.StatTile
import com.l0gic0l.larder.ui.components.asMoney
import com.l0gic0l.larder.ui.theme.LocalFreshness
import java.time.LocalDate
import java.time.YearMonth
import com.l0gic0l.larder.domain.PriceInsights
import com.l0gic0l.larder.ui.components.PriceChangeRow
import com.l0gic0l.larder.ui.components.StoreComparisonRow
import com.l0gic0l.larder.ui.theme.corner
import java.time.format.DateTimeFormatter

@Composable
fun InsightsScreen(stats: Stats, hasData: Boolean, prices: PriceInsights = PriceInsights(), budget: Int = 0) {
    if (!hasData) {
        EmptyState("📊", "Nothing to chart yet", "Scan a few receipts to see your spending.")
        return
    }
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            StatTile("This month", stats.monthSpend.asMoney(), Modifier.weight(1f), emphasis = true)
            StatTile("Last month", stats.lastMonthSpend.asMoney(), Modifier.weight(1f))
        }
        if (budget > 0) {
            val today = LocalDate.now()
            val over = stats.monthSpend > budget
            Panel("Budget · ${today.format(DateTimeFormatter.ofPattern("MMMM"))}") {
                Text("${stats.monthSpend.asMoney()} of ${budget.toDouble().asMoney()}", style = MaterialTheme.typography.headlineSmall)
                LinearWavyProgressIndicator(
                    progress = { (stats.monthSpend / budget).toFloat().coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHighest,
                )
                Text(
                    budgetLeft(stats.monthSpend, budget, today),
                    color = if (over) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Panel("Spending by month") { MonthBars(stats.byMonth) }
        if (stats.byCategory.isNotEmpty()) Panel("By category · last 3 months") {
            val max = stats.byCategory.maxOf { it.second }.coerceAtLeast(0.01)
            stats.byCategory.take(10).forEach { (cat, total) -> BarRow("${cat.emoji} ${cat.label}", total, (total / max).toFloat()) }
        }
        if (stats.byStore.isNotEmpty()) Panel("By store · last 3 months") {
            val max = stats.byStore.maxOf { it.second }.coerceAtLeast(0.01)
            stats.byStore.take(8).forEach { (store, total, visits) -> BarRow("$store ($visits)", total, (total / max).toFloat()) }
        }
        if (prices.comparisons.isNotEmpty()) Panel("Cheaper elsewhere · last 6 months") {
            prices.comparisons.forEach { StoreComparisonRow(it) }
        }
        if (prices.changes.isNotEmpty()) Panel("Price changes · last 2 months") {
            prices.changes.forEach { PriceChangeRow(it) }
        }
        Panel("Food waste · last 90 days") {
            val total = stats.used90 + stats.wasted90
            if (total == 0) Text("Swipe food in the Pantry to mark it used or thrown out.", color = MaterialTheme.colorScheme.onSurfaceVariant)
            else {
                val rate = stats.wasted90.toFloat() / total
                val f = LocalFreshness.current
                Text("${(rate * 100).toInt()}% thrown out", style = MaterialTheme.typography.headlineSmall)
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(progress = { rate }, modifier = Modifier.fillMaxWidth().height(10.dp), color = f.onExpired, trackColor = f.fresh)
                Spacer(Modifier.height(8.dp))
                Text(
                    "${stats.used90} used · ${stats.wasted90} thrown out · ${stats.wastedValue90.asMoney()} wasted",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Spacer(Modifier.height(96.dp))
    }
}

/** "$88.00 left · 16 days to go", or "$12.00 over". */
internal fun budgetLeft(spent: Double, budget: Int, today: LocalDate): String {
    val left = budget - spent
    val days = today.lengthOfMonth() - today.dayOfMonth
    return if (left < 0) "${(-left).asMoney()} over"
    else "${left.asMoney()} left · " + if (days == 0) "last day" else "$days day${if (days == 1) "" else "s"} to go"
}

@Composable
private fun Panel(title: String, content: @Composable () -> Unit) {
    Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun BarRow(label: String, value: Double, frac: Float) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.width(150.dp), maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
        val c = MaterialTheme.colorScheme.primary
        val track = MaterialTheme.colorScheme.surfaceContainerHighest
        Canvas(Modifier.weight(1f).height(14.dp)) {
            drawRoundRect(track, cornerRadius = CornerRadius(7.dp.toPx()))
            drawRoundRect(c, size = Size(size.width * frac.coerceIn(0.02f, 1f), size.height), cornerRadius = CornerRadius(7.dp.toPx()))
        }
        Text(value.asMoney(), Modifier.width(84.dp), textAlign = TextAlign.End, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
private fun MonthBars(data: List<Pair<String, Double>>) {
    val now = YearMonth.now()
    val months = (5 downTo 0).map { now.minusMonths(it.toLong()) }
    val values = months.map { m -> data.firstOrNull { it.first == m.toString() }?.second ?: 0.0 }
    val max = values.maxOrNull()?.coerceAtLeast(0.01) ?: 1.0
    val bar = MaterialTheme.colorScheme.primary
    val dim = MaterialTheme.colorScheme.primaryContainer
    Column {
        Canvas(Modifier.fillMaxWidth().height(140.dp)) {
            val slot = size.width / months.size
            val w = slot * 0.56f
            values.forEachIndexed { i, v ->
                val h = (v / max).toFloat() * size.height
                drawRoundRect(
                    if (i == values.lastIndex) bar else dim,
                    topLeft = Offset(i * slot + (slot - w) / 2, size.height - h),
                    size = Size(w, h.coerceAtLeast(2f)),
                    cornerRadius = CornerRadius(8.dp.toPx()),
                )
            }
        }
        Row(Modifier.fillMaxWidth()) {
            months.forEachIndexed { i, m ->
                Box(Modifier.weight(1f), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(m.format(DateTimeFormatter.ofPattern("MMM")), style = MaterialTheme.typography.labelMedium)
                        Text("$" + values[i].toInt(), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}
