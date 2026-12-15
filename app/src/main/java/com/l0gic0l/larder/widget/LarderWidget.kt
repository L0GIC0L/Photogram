package com.l0gic0l.larder.widget

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.ColorFilter
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.Image
import androidx.glance.ImageProvider
import androidx.glance.LocalContext
import androidx.glance.LocalSize
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.appwidget.SizeMode
import androidx.glance.appwidget.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.appwidget.updateAll
import androidx.glance.background
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.Row
import androidx.glance.layout.Spacer
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.fillMaxWidth
import androidx.glance.layout.height
import androidx.glance.layout.padding
import androidx.glance.layout.size
import androidx.glance.layout.width
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.l0gic0l.larder.LarderApp
import com.l0gic0l.larder.MainActivity
import com.l0gic0l.larder.R
import com.l0gic0l.larder.data.ItemEntity
import com.l0gic0l.larder.data.Overview
import com.l0gic0l.larder.domain.CookIdea
import com.l0gic0l.larder.domain.CookIdeas
import com.l0gic0l.larder.ui.components.expiryLabel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Home-screen widget: food to use soon, and something to cook with it. */
class LarderWidget : GlanceAppWidget() {
    // Drawn for each size the launcher uses, so a bigger widget shows more.
    override val sizeMode = SizeMode.Exact

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val repo = (context.applicationContext as LarderApp).container.repo
        val first = repo.items.activeNow()
        provideContent {
            val items by remember { repo.items.active() }.collectAsState(first)
            val today = LocalDate.now()
            val overview = remember(items, today) { Overview.of(items, today) }
            GlanceTheme { WidgetContent(overview, today, empty = items.isEmpty()) }
        }
    }

    companion object {
        /** Redraws placed widgets whenever what's in stock changes, once the changes settle. */
        @OptIn(FlowPreview::class)
        suspend fun follow(context: Context, items: Flow<List<ItemEntity>>) {
            items.distinctUntilChanged().debounce(1_000).collectLatest {
                if (!placed(context)) return@collectLatest
                try {
                    LarderWidget().updateAll(context)
                } catch (e: CancellationException) {
                    throw e // a newer change took over
                } catch (e: Exception) {
                    Log.w("Larder", "Widget update failed", e)
                }
            }
        }

        private fun placed(context: Context) = runCatching {
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, LarderWidgetReceiver::class.java)).isNotEmpty()
        }.getOrDefault(false)
    }
}

class LarderWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = LarderWidget()
}

/** What a tap on the widget opens. Each carries its own data: Android merges links that differ only in extras. */
object WidgetLinks {
    private fun open(context: Context, action: String, path: String) = Intent(context, MainActivity::class.java)
        .setAction(action)
        .setData(Uri.parse("larder://widget/$path"))
        // Reach the open app rather than stacking another copy of it.
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    fun home(context: Context) = open(context, MainActivity.ACTION_HOME, "home")
    fun scan(context: Context) = open(context, MainActivity.ACTION_SCAN, "scan")
    fun item(context: Context, id: Long) = open(context, MainActivity.ACTION_ITEM, "item/$id").putExtra(MainActivity.EXTRA_ITEM, id)
    fun cook(context: Context, idea: CookIdea) = open(context, MainActivity.ACTION_ASK, "cook/" + Uri.encode(idea.name))
        .putExtra(MainActivity.EXTRA_PROMPT, CookIdeas.recipePrompt(idea))
}

/** Padding, title row and the gap under it, in dp. */
private const val TOP = 68f

/** Heights in dp, measured from the drawn widget. Text grows with the phone's font size. */
private class Fit(fontScale: Float) {
    val row = 10f + 18.6f * fontScale
    val idea = 16f + 34.6f * fontScale
    val note = 4f + 17.3f * fontScale
}

@Composable
fun WidgetContent(overview: Overview, today: LocalDate, empty: Boolean) {
    val context = LocalContext.current
    val colors = GlanceTheme.colors
    // What fits, most useful first: the soonest food, something to cook, a second food, then the past-date count.
    val fit = Fit(context.resources.configuration.fontScale)
    val idea = overview.ideas.firstOrNull()
    var room = LocalSize.current.height.value - TOP
    val showIdea = idea != null && room >= fit.row + fit.idea
    if (showIdea) room -= fit.idea
    val pastNote = overview.pastDateNote?.takeIf { room >= overview.useSoon.size.coerceIn(1, 2) * fit.row + fit.note }
    if (pastNote != null) room -= fit.note
    val rows = (room / fit.row).toInt().coerceAtLeast(1)

    Column(
        GlanceModifier.fillMaxSize().appWidgetBackground().background(colors.widgetBackground).cornerRadius(24.dp)
            .padding(start = 16.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)
            .clickable(actionStartActivity(WidgetLinks.home(context))),
    ) {
        Row(GlanceModifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text("Use soon", style = TextStyle(color = colors.onSurface, fontSize = 16.sp, fontWeight = FontWeight.Medium))
            if (overview.useSoon.isNotEmpty()) {
                Spacer(GlanceModifier.width(8.dp))
                Text("${overview.useSoon.size}", style = TextStyle(color = colors.primary, fontSize = 15.sp, fontWeight = FontWeight.Medium))
            }
            Spacer(GlanceModifier.defaultWeight())
            Image(
                ImageProvider(R.drawable.ic_widget_scan),
                contentDescription = "Scan receipt",
                colorFilter = ColorFilter.tint(colors.onPrimaryContainer),
                modifier = GlanceModifier.size(40.dp).background(colors.primaryContainer).cornerRadius(20.dp).padding(9.dp)
                    .clickable(actionStartActivity(WidgetLinks.scan(context))),
            )
        }
        Spacer(GlanceModifier.height(4.dp))
        when {
            empty -> Note("Scan a receipt to see what to use up.")
            overview.useSoon.isEmpty() -> Note("Nothing due in the next 3 days.")
            else -> overview.useSoon.take(rows).forEach { FoodRow(it, today) }
        }
        pastNote?.let { Text(it, GlanceModifier.padding(top = 4.dp), style = TextStyle(color = colors.error, fontSize = 13.sp), maxLines = 1) }
        if (showIdea && idea != null) {
            Spacer(GlanceModifier.defaultWeight())
            IdeaRow(idea)
        }
    }
}

@Composable
private fun FoodRow(item: ItemEntity, today: LocalDate) {
    val colors = GlanceTheme.colors
    val days = item.expiryDate?.let { ChronoUnit.DAYS.between(today, it) } ?: 0
    Row(
        GlanceModifier.fillMaxWidth().padding(vertical = 5.dp).clickable(actionStartActivity(WidgetLinks.item(LocalContext.current, item.id))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(item.category.emoji, style = TextStyle(fontSize = 14.sp))
        Spacer(GlanceModifier.width(8.dp))
        Text(item.name, GlanceModifier.defaultWeight(), style = TextStyle(color = colors.onSurface, fontSize = 14.sp), maxLines = 1)
        Spacer(GlanceModifier.width(8.dp))
        Text(
            expiryLabel(item, today).orEmpty(),
            style = TextStyle(color = if (days <= 0) colors.error else colors.primary, fontSize = 13.sp, fontWeight = FontWeight.Medium),
            maxLines = 1,
        )
    }
}

@Composable
private fun IdeaRow(idea: CookIdea) {
    val colors = GlanceTheme.colors
    Row(
        GlanceModifier.fillMaxWidth().background(colors.secondaryContainer).cornerRadius(16.dp).padding(horizontal = 12.dp, vertical = 8.dp)
            .clickable(actionStartActivity(WidgetLinks.cook(LocalContext.current, idea))),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(idea.emoji, style = TextStyle(fontSize = 18.sp))
        Spacer(GlanceModifier.width(10.dp))
        Column(GlanceModifier.defaultWeight()) {
            Text(idea.name, style = TextStyle(color = colors.onSecondaryContainer, fontSize = 14.sp, fontWeight = FontWeight.Medium), maxLines = 1)
            Text(
                idea.uses.joinToString(" · ") { it.name },
                style = TextStyle(color = colors.onSecondaryContainer, fontSize = 12.sp),
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun Note(text: String) {
    Text(text, GlanceModifier.padding(vertical = 4.dp), style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 14.sp))
}
