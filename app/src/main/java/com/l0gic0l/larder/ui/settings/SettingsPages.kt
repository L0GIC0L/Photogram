package com.l0gic0l.larder.ui.settings

import android.os.Build
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.AssignmentReturn
import androidx.compose.material.icons.automirrored.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.AddShoppingCart
import androidx.compose.material.icons.rounded.Animation
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.ColorLens
import androidx.compose.material.icons.rounded.Contrast
import androidx.compose.material.icons.rounded.CreateNewFolder
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.EventRepeat
import androidx.compose.material.icons.rounded.Gesture
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.InvertColors
import androidx.compose.material.icons.rounded.LightMode
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.RoundedCorner
import androidx.compose.material.icons.rounded.Savings
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.SettingsBackupRestore
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.TableChart
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.Wallpaper
import androidx.compose.material.icons.rounded.Widgets
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.vector.ImageVector
import com.l0gic0l.larder.BuildConfig
import com.l0gic0l.larder.ai.ModelCatalog
import com.l0gic0l.larder.data.AccentColor
import com.l0gic0l.larder.data.AppSettings
import com.l0gic0l.larder.data.BackupFolder
import com.l0gic0l.larder.data.Contrast
import com.l0gic0l.larder.data.Corners
import com.l0gic0l.larder.data.MotionSpeed
import com.l0gic0l.larder.data.MotionStyle
import com.l0gic0l.larder.data.PaletteStyle
import com.l0gic0l.larder.data.ThemeMode
import com.l0gic0l.larder.data.UiPrefs
import com.l0gic0l.larder.domain.Stores
import com.l0gic0l.larder.ui.MainViewModel
import com.l0gic0l.larder.ui.Tab
import com.l0gic0l.larder.ui.components.asMoney

/** One setting. The search looks through [title] and [words]. */
internal class SettingRow(val title: String, val words: String, val content: @Composable () -> Unit)

internal class SettingGroup(val title: String?, val rows: List<SettingRow>)

/**
 * One page of Settings: groups of rows, under a [preview] that shows what they do. [turn] is how far
 * round the color wheel the page's colors are from the theme's own.
 */
internal class SettingPage(
    val id: String,
    val title: String,
    val summary: String,
    val icon: ImageVector,
    val turn: Float,
    val preview: (@Composable () -> Unit)? = null,
    val groups: List<SettingGroup>,
)

/** What the rows ask of the screen they are on, which holds the dialogs and Android's file pickers. */
internal class SettingsActions(
    val editBudget: () -> Unit,
    /** Null where the launcher cannot place a widget when asked. */
    val addWidget: (() -> Unit)?,
    val pickFolder: () -> Unit,
    val pickModel: () -> Unit,
    val setAutoBackup: (Boolean) -> Unit,
    val setScanLogs: (Boolean) -> Unit,
    val backUpNow: () -> Unit,
    val restoreFromFolder: () -> Unit,
    val saveFile: () -> Unit,
    val restoreFile: () -> Unit,
    val exportCsv: () -> Unit,
    val reset: () -> Unit,
)

/** What the rows show besides the settings themselves. */
internal class SettingsState(val folder: String?, val lastBackup: String, val backingUp: Boolean, val learned: Int)

private class Rows(private val vm: MainViewModel) {
    val list = mutableListOf<SettingRow>()

    fun look(change: UiPrefs.() -> UiPrefs) { vm.changeLook(change) }

    fun row(title: String, words: String = "", content: @Composable () -> Unit) {
        list += SettingRow(title, words, content)
    }

    fun switch(title: String, subtitle: String?, icon: ImageVector, on: Boolean, set: (Boolean) -> Unit) =
        row(title, subtitle.orEmpty()) { SwitchRow(title, subtitle, icon, on, onChange = set) }

    fun <T> choice(
        title: String, icon: ImageVector, options: List<T>, current: T, label: (T) -> String,
        subtitle: String? = null, icons: List<ImageVector>? = null, set: (T) -> Unit,
    ) = row(title, subtitle.orEmpty() + " " + options.joinToString(" ", transform = label)) {
        ChoiceRow(title, subtitle, icon, options.map(label), options.indexOf(current), icons) { i -> set(options[i]) }
    }

    /** A setting with a button of its own at the end. */
    fun button(title: String, subtitle: String, icon: ImageVector, label: String, enabled: Boolean = true, onClick: () -> Unit) =
        row(title, "$subtitle $label") { ButtonRow(title, subtitle, icon, label, enabled, onClick) }

    fun action(title: String, subtitle: String?, icon: ImageVector, onClick: () -> Unit) = row(title, subtitle.orEmpty()) { ActionRow(title, subtitle, icon, onClick) }
}

/** The pages other screens link to. */
internal const val PAGE_AI = "ai"
internal const val PAGE_BACKUPS = "backups"

/** Every page with the current values, built again whenever one of them changes. */
internal fun settingsPages(s: AppSettings, state: SettingsState, vm: MainViewModel, act: SettingsActions): List<SettingPage> {
    fun group(title: String? = null, build: Rows.() -> Unit) = SettingGroup(title, Rows(vm).apply(build).list)
    // Wallpaper colors came with Android 12.
    val hasWallpaper = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val p = s.look
    return listOf(
        SettingPage(
            "look", "Look", "Theme, colors, contrast and corners", Icons.Rounded.Palette, 112f, { LookPreview() },
            listOf(
                group("Color") {
                    choice("Theme", Icons.Rounded.BrightnessMedium, ThemeMode.entries, p.theme, { it.name.lowercase().replaceFirstChar(Char::uppercase) },
                        icons = listOf(Icons.Rounded.BrightnessMedium, Icons.Rounded.LightMode, Icons.Rounded.DarkMode)) { look { copy(theme = it) } }
                    if (hasWallpaper) switch("Dynamic color", "Colors from your wallpaper", Icons.Rounded.Wallpaper, p.dynamicColor) { look { copy(dynamicColor = it) } }
                    row("Accent color", AccentColor.entries.joinToString(" ") { it.label } + " hue") {
                        AccentRow(p.accent, p.customHue, enabled = !(p.dynamicColor && hasWallpaper), onPick = { a -> look { copy(accent = a) } }, onHue = { h -> look { copy(customHue = h) } })
                    }
                    choice("Palette", Icons.Rounded.ColorLens, PaletteStyle.entries, p.palette, PaletteStyle::label, "How colorful everything is") { look { copy(palette = it) } }
                    choice("Contrast", Icons.Rounded.Contrast, Contrast.entries, p.contrast, Contrast::label) { look { copy(contrast = it) } }
                    switch("Pure black", "Black background in the dark theme", Icons.Rounded.InvertColors, p.pureBlack) { look { copy(pureBlack = it) } }
                },
                group("Shapes") { choice("Corners", Icons.Rounded.RoundedCorner, Corners.entries, p.corners, Corners::label) { look { copy(corners = it) } } },
            ),
        ),
        SettingPage(
            "motion", "Motion", "Springs, their speed, and less of it all", Icons.Rounded.Animation, 45f, { MotionPreview(p) },
            listOf(
                group {
                    choice("Movement", Icons.Rounded.Gesture, MotionStyle.entries, p.motion, MotionStyle::label, "Springs that overshoot, or glide to a stop") { look { copy(motion = it) } }
                    choice("Speed", Icons.Rounded.Speed, MotionSpeed.entries, p.motionSpeed, MotionSpeed::label) { look { copy(motionSpeed = it) } }
                    switch("Reduce motion", "Turns off everything that moves only for its looks", Icons.Rounded.Animation, p.reduceMotion) { look { copy(reduceMotion = it) } }
                },
            ),
        ),
        SettingPage(
            PAGE_AI, "On-device AI", "The model that reads receipts and answers questions", Icons.Rounded.AutoAwesome, 0f,
            groups = listOf(
                group("Model") {
                    row("What it does", "about") {
                        RowFrame("What it does", "Decodes receipt shorthand and answers questions about your stock. Runs offline; only the download uses the internet.", Icons.Rounded.Info)
                    }
                    ModelCatalog.options.forEach { opt -> row(opt.name, opt.blurb + " download delete model") { ModelRow(vm, opt, s) } }
                    row(ModelCatalog.IMPORTED.name, "import pick choose file litertlm delete model ${s.importedModel}") { ImportRow(vm, s, act.pickModel) }
                    row("Test the model", "ready loaded") { TestRow(vm) }
                },
                group("Use") {
                    switch("Use AI when scanning", "Off: catalogue and rules only. Faster, less accurate.", Icons.AutoMirrored.Rounded.ReceiptLong, s.useAi) { vm.setAi(it) }
                    switch("Use the GPU (experimental)", "First load can take minutes. CPU is more reliable.", Icons.Rounded.Memory, s.useGpu) { vm.setGpu(it) }
                },
            ),
        ),
        SettingPage(
            "home", "Home and lists", "Start page, widget, shopping list, budget and barcodes", Icons.Rounded.Home, -50f,
            groups = listOf(
                group("Home") {
                    row("Open on", "start page tab " + Tab.entries.joinToString(" ") { it.label }) { StartTabRow(s.startTab) { vm.setStartTab(it) } }
                    act.addWidget?.let { button("Home-screen widget", "Food to use soon and what to cook", Icons.Rounded.Widgets, "Add", onClick = it) }
                },
                group("Shopping") {
                    switch("Add used-up food", "Food you mark used up goes on the shopping list", Icons.Rounded.AddShoppingCart, s.autoList) { vm.setAutoList(it) }
                    button(
                        "Monthly budget", if (s.monthlyBudget > 0) "${s.monthlyBudget.toDouble().asMoney()} · tracked in Insights" else "Off", Icons.Rounded.Savings,
                        if (s.monthlyBudget > 0) "Change" else "Set", onClick = act.editBudget,
                    )
                    switch(
                        "Look up unknown barcodes online", "Ask Open Food Facts about barcodes Larder doesn't know. Only the number is sent.",
                        Icons.Rounded.QrCodeScanner, s.onlineBarcodes,
                    ) { vm.setOnlineBarcodes(it) }
                },
            ),
        ),
        SettingPage(
            "reminders", "Reminders", "Food about to expire and return windows", Icons.Rounded.Notifications, 160f,
            groups = listOf(
                group {
                    row("Warn before food expires", "days reminder") { RemindDaysRow(s.remindDays) { vm.setRemindDays(it) } }
                    row("Daily reminder", "time hour") { ReminderHourRow(s.reminderHour) { vm.setReminderHour(it) } }
                    switch("Return windows", "Remind me 3 days before one closes", Icons.AutoMirrored.Rounded.AssignmentReturn, s.returnReminders) { vm.setReturnReminders(it) }
                },
            ),
        ),
        SettingPage(
            PAGE_BACKUPS, "Backups and data", "Weekly backups, restoring, exporting and scan logs", Icons.Rounded.Backup, -110f,
            groups = listOf(
                group("Backup folder") {
                    button(
                        "Backup folder", state.folder ?: "Not chosen yet. Pick one, such as one Syncthing syncs; to restore on a new phone, pick the same folder.",
                        Icons.Rounded.CreateNewFolder, if (state.folder != null) "Change" else "Choose", onClick = act.pickFolder,
                    )
                    row("Back up every week", "Photos and settings too, newest ${BackupFolder.KEEP} kept") {
                        SwitchRow(
                            "Back up every week", "With photos and settings. The newest ${BackupFolder.KEEP} are kept.", Icons.Rounded.EventRepeat,
                            s.autoBackup && state.folder != null, onChange = act.setAutoBackup,
                        )
                    }
                    row("Back up now", "Restore last backup") { BackUpRow(state, failed = s.lastBackupError.isNotBlank(), act) }
                    switch(
                        "Detailed scan logs", "Save a step-by-step log of each scan in a Logs folder in the backup folder",
                        Icons.Rounded.Schedule, s.scanLogs && state.folder != null, act.setScanLogs,
                    )
                },
                group("Files") {
                    button("Save a backup file elsewhere", "One file, wherever you like: Drive, Downloads, a USB stick", Icons.Rounded.UploadFile, "Save", onClick = act.saveFile)
                    button("Restore from a file", "Replaces everything in Larder", Icons.Rounded.Restore, "Restore", onClick = act.restoreFile)
                    button("Export everything as CSV", "Share a spreadsheet of everything", Icons.Rounded.TableChart, "Export", onClick = act.exportCsv)
                },
                group("Learned") {
                    button("Learned corrections", "${state.learned} receipt lines remembered from your edits", Icons.Rounded.School, "Forget", enabled = state.learned > 0) { vm.clearAliases() }
                },
            ),
        ),
        SettingPage(
            "about", "About and reset", "The version and its sources, or start afresh", Icons.Rounded.Info, 20f,
            groups = listOf(
                group {
                    val about = "Text recognition: Google ML Kit, on this phone. AI: LiteRT-LM. " +
                        "Product catalogues for Aldi, Walmart, Target, Kroger, Costco and ${Stores.all.count { it.catalog != null } - 5} more stores " +
                        "come from Open Food Facts (openfoodfacts.org) under the Open Database License. " +
                        "Return windows follow store policies as of December 2026; your receipt has the final word. " +
                        "Use-by dates are estimates, not safety advice."
                    row("Larder ${BuildConfig.VERSION_NAME}", "version about $about") { RowFrame("Larder ${BuildConfig.VERSION_NAME}", about, Icons.Rounded.Info) }
                    action("Reset settings", "Everything in Settings back to its default. $STAYS", Icons.Rounded.SettingsBackupRestore, act.reset)
                },
            ),
        ),
    )
}

internal const val STAYS = "Your food, receipts, AI model, backup folder and learned corrections stay."
