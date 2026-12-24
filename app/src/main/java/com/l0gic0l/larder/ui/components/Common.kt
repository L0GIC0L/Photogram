package com.l0gic0l.larder.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.MaterialShapes
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.toShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.domain.Category
import com.l0gic0l.larder.ui.theme.LocalFreshness
import com.l0gic0l.larder.ui.theme.corner
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

val money: NumberFormat = NumberFormat.getCurrencyInstance(Locale.US)
fun Double.asMoney(): String = money.format(this)

private val shortFmt = DateTimeFormatter.ofPattern("MMM d")
private val longFmt = DateTimeFormatter.ofPattern("MMM d, yyyy")
fun LocalDate.short(): String = if (year == LocalDate.now().year) format(shortFmt) else format(longFmt)
fun LocalDate.long(): String = format(longFmt)

fun LocalDate.toUtcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
fun Long.utcMillisToDate(): LocalDate = Instant.ofEpochMilli(this).atZone(ZoneOffset.UTC).toLocalDate()

fun relativeDays(date: LocalDate, today: LocalDate = LocalDate.now()): String {
    val d = ChronoUnit.DAYS.between(today, date)
    return when {
        d < -1 -> "${-d} days ago"
        d == -1L -> "yesterday"
        d == 0L -> "today"
        d == 1L -> "tomorrow"
        d < 14 -> "in $d days"
        d < 60 -> "in ${d / 7} weeks"
        d < 730 -> "in ${d / 30} months"
        else -> "in ${d / 365} years"
    }
}

/** Tonal badge with the category emoji. */
@Composable
fun CategoryBadge(category: Category, size: Dp = 44.dp) = EmojiBadge(category.emoji, size)

/** An emoji on one of Material's expressive shapes. */
@Composable
fun EmojiBadge(emoji: String, size: Dp = 44.dp) {
    Box(
        Modifier.size(size).background(MaterialTheme.colorScheme.secondaryContainer, MaterialShapes.Cookie9Sided.toShape()),
        contentAlignment = Alignment.Center,
    ) { Text(emoji, fontSize = (size.value * 0.48f).sp) }
}

/** "3 days", "Today", "Expired": time left before [item]'s date, with "~" when the date is an estimate. */
fun expiryLabel(item: ItemEntity, today: LocalDate = LocalDate.now()): String? {
    val exp = item.expiryDate ?: return null
    val days = ChronoUnit.DAYS.between(today, exp)
    val label = when {
        days < 0 -> "Expired"
        days == 0L -> "Today"
        days == 1L -> "1 day"
        days < 60 -> "$days days"
        days < 730 -> "${days / 30} mo"
        else -> "${days / 365} yr"
    }
    return (if (item.expiryEstimated) "~" else "") + label
}

/** [expiryLabel] as a chip coloured by urgency. */
@Composable
fun ExpiryPill(item: ItemEntity, today: LocalDate = LocalDate.now()) {
    val exp = item.expiryDate ?: return
    val days = ChronoUnit.DAYS.between(today, exp)
    val f = LocalFreshness.current
    val (bg, fg) = when {
        days < 0 -> f.expired to f.onExpired
        days <= 3 -> f.soon to f.onSoon
        else -> f.fresh to f.onFresh
    }
    Surface(color = bg, contentColor = fg, shape = CircleShape) {
        Text(
            expiryLabel(item, today).orEmpty(),
            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
        )
    }
}

@Composable
fun SectionHeader(text: String, count: Int? = null, modifier: Modifier = Modifier) {
    Row(modifier.fillMaxWidth().padding(start = 32.dp, end = 32.dp, top = 18.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
        if (count != null) {
            Spacer(Modifier.padding(4.dp))
            Text("$count", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun StatTile(label: String, value: String, modifier: Modifier = Modifier, emphasis: Boolean = false) {
    Surface(
        modifier = modifier,
        shape = corner(24.dp),
        color = if (emphasis) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(value, style = MaterialTheme.typography.headlineSmall)
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun EmptyState(emoji: String, title: String, body: String, modifier: Modifier = Modifier, action: (@Composable () -> Unit)? = null) {
    Column(
        modifier.fillMaxWidth().padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        EmojiBadge(emoji, 112.dp)
        Spacer(Modifier.height(20.dp))
        Text(title, style = MaterialTheme.typography.titleLarge, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, textAlign = TextAlign.Center)
        if (action != null) { Spacer(Modifier.height(16.dp)); action() }
    }
}

@Composable
fun DatePickDialog(initial: LocalDate?, onDismiss: () -> Unit, onPick: (LocalDate?) -> Unit, allowClear: Boolean = true) {
    val state = rememberDatePickerState(initialSelectedDateMillis = (initial ?: LocalDate.now()).toUtcMillis())
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton({ onPick(state.selectedDateMillis?.utcMillisToDate()) }) { Text("OK") } },
        dismissButton = {
            Row {
                if (allowClear) TextButton({ onPick(null) }) { Text("Clear") }
                TextButton(onDismiss) { Text("Cancel") }
            }
        },
    ) { DatePicker(state) }
}
