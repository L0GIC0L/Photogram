package com.l0gic0l.larder.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.l0gic0l.larder.domain.PriceChange
import com.l0gic0l.larder.domain.Purchase
import com.l0gic0l.larder.domain.StoreComparison
import com.l0gic0l.larder.ui.theme.corner
import kotlin.math.abs
import kotlin.math.roundToInt

/** "$2.89", or "$0.54/lb" for something bought by weight. */
fun Purchase.unitLabel(): String = unitPrice.asMoney() + if (weighed) "/lb" else ""

private fun pct(x: Double) = "${(abs(x) * 100).roundToInt()}%"

/** A product name with a detail line under it and a short figure on the right. */
@Composable
fun PriceRow(title: String, detail: String, figure: String, figureColor: Color = MaterialTheme.colorScheme.onSurface) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Text(figure, style = MaterialTheme.typography.labelLarge, color = figureColor, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
fun PriceChangeRow(c: PriceChange) {
    val up = c.change > 0
    PriceRow(
        c.after.name, "${c.after.store}: ${c.before.unitLabel()} → ${c.after.unitLabel()}",
        (if (up) "▲ " else "▼ ") + pct(c.change),
        if (up) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
    )
}

@Composable
fun StoreComparisonRow(c: StoreComparison) {
    PriceRow(
        c.cheapest.name, "${c.cheapest.store} ${c.cheapest.unitLabel()} · ${c.dearest.store} ${c.dearest.unitLabel()}",
        "${pct(c.saving)} less", MaterialTheme.colorScheme.primary,
    )
}

/** Past purchases of the same thing, newest first, with the change from one to the next. */
@Composable
fun PriceHistoryCard(history: List<Purchase>) {
    Card(shape = corner(24.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            val shown = history.take(8)
            shown.forEachIndexed { i, p ->
                val older = history.getOrNull(i + 1)?.takeIf { it.weighed == p.weighed && it.store.equals(p.store, true) }
                val change = older?.let { (p.unitPrice - it.unitPrice) / it.unitPrice }?.takeIf { abs(it) >= 0.01 }
                PriceRow(
                    p.date.short() + (if (p.store.isNotBlank()) " · ${p.store}" else ""),
                    listOf(p.brand, if (p.quantity != 1.0) "${"%.2f".format(p.quantity).trimEnd('0').trimEnd('.')} for ${p.price.asMoney()}" else "")
                        .filter { it.isNotBlank() }.joinToString(" · ").ifBlank { " " },
                    p.unitLabel() + (change?.let { (if (it > 0) "  ▲" else "  ▼") + pct(it) } ?: ""),
                    when {
                        change == null -> MaterialTheme.colorScheme.onSurface
                        change > 0 -> MaterialTheme.colorScheme.error
                        else -> MaterialTheme.colorScheme.primary
                    },
                )
            }
            val stores = history.filter { it.store.isNotBlank() }.groupBy { it.store.lowercase() }
            if (stores.size >= 2) {
                val best = stores.values.map { it.first() }.minBy { it.unitPrice }
                Text(
                    "Cheapest lately: ${best.store}, ${best.unitLabel()}",
                    style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary,
                )
            }
        }
    }
}
