package com.l0gic0l.larder.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.serialization.Serializable

/*
 * The choices behind the Look and Motion pages of Settings. Each has a label for its button and,
 * where it scales something, the factor.
 */

enum class ThemeMode { SYSTEM, LIGHT, DARK }

/** How colorful the theme is. It works on the accent colors and on wallpaper colors alike. */
enum class PaletteStyle(val label: String) { SOFT("Soft"), VIBRANT("Vibrant"), PLAYFUL("Playful"), MONO("Mono") }

/** How far text and outlines stand out from what is behind them. */
enum class Contrast(val label: String, val amount: Float) { NORMAL("Normal", 0f), MEDIUM("Medium", 0.5f), HIGH("High", 1f) }

/** Rounding of cards, tiles and buttons relative to the default. */
enum class Corners(val label: String, val factor: Float) { SHARP("Sharp", 0.25f), SOFT("Soft", 0.6f), ROUND("Round", 1f), EXTRA("Extra", 1.35f) }

/** Material's two motion schemes: one overshoots and settles, the other glides to a stop. */
enum class MotionStyle(val label: String) { BOUNCY("Bouncy"), SMOOTH("Smooth") }

/** Length of every animation relative to the default. */
enum class MotionSpeed(val label: String, val factor: Float) { SLOW("Slow", 1.7f), NORMAL("Normal", 1f), FAST("Fast", 0.6f) }

/**
 * Theme color when wallpaper colors are off: a blue palette turned round the color wheel. [CUSTOM] turns it by
 * [UiPrefs.customHue] instead, and [LARDER] is a palette of its own: bottle green, terracotta and cream.
 */
enum class AccentColor(val label: String, val hueShift: Float) {
    LARDER("Larder", -92f), BLUE("Blue", 0f), TEAL("Teal", -48f), ORANGE("Orange", 168f), ROSE("Rose", 118f), PURPLE("Purple", 50f),
    CYAN("Cyan", -28f), LIME("Lime", -130f), AMBER("Amber", -176f), RED("Red", 138f), PINK("Pink", 92f), CUSTOM("Custom", 0f),
}

/** The look and motion chosen in Settings. */
@Serializable
data class UiPrefs(
    // Look
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val dynamicColor: Boolean = true,
    /** Black backgrounds in the dark theme. */
    val pureBlack: Boolean = false,
    val accent: AccentColor = AccentColor.LARDER,
    /** Degrees the blue palette is turned by when [accent] is CUSTOM. */
    val customHue: Float = 0f,
    val palette: PaletteStyle = PaletteStyle.VIBRANT,
    val contrast: Contrast = Contrast.NORMAL,
    val corners: Corners = Corners.ROUND,
    // Motion
    val motion: MotionStyle = MotionStyle.BOUNCY,
    val motionSpeed: MotionSpeed = MotionSpeed.NORMAL,
    /** Turns off everything that moves only for its looks. */
    val reduceMotion: Boolean = false,
) {
    val accentHue: Float get() = if (accent == AccentColor.CUSTOM) customHue else accent.hueShift
}

/** The look saved in [this]. Something it cannot read, as from a later version, goes back to the default. */
fun Preferences.look(): UiPrefs {
    val d = oldLook()
    return UiPrefs(
        theme = choice("theme", d.theme), dynamicColor = this[flag("dynamicColor")] ?: d.dynamicColor, pureBlack = this[flag("pureBlack")] ?: d.pureBlack,
        accent = choice("accent", d.accent), customHue = this[customHueKey] ?: d.customHue,
        palette = choice("palette", d.palette), contrast = choice("contrast", d.contrast), corners = choice("corners", d.corners),
        motion = choice("motion", d.motion), motionSpeed = choice("motionSpeed", d.motionSpeed), reduceMotion = this[flag("reduceMotion")] ?: d.reduceMotion,
    )
}

fun MutablePreferences.setLook(p: UiPrefs) {
    for ((name, value) in listOf("theme" to p.theme, "accent" to p.accent, "palette" to p.palette, "contrast" to p.contrast, "corners" to p.corners, "motion" to p.motion, "motionSpeed" to p.motionSpeed)) {
        this[stringPreferencesKey(KEY + name)] = value.name
    }
    this[flag("dynamicColor")] = p.dynamicColor
    this[flag("pureBlack")] = p.pureBlack
    this[flag("reduceMotion")] = p.reduceMotion
    this[customHueKey] = p.customHue
}

/**
 * The look as Larder 1.0 saved it: a theme, and wallpaper colors or Larder's own. Whoever had chosen Larder's own colors keeps
 * exactly those.
 */
private fun Preferences.oldLook(): UiPrefs {
    val d = UiPrefs()
    val dynamic = this[booleanPreferencesKey("dynamic_color")] ?: d.dynamicColor
    return look(this[stringPreferencesKey("theme")], dynamic)
}

/** The look that has [theme] and [dynamic], the only two choices there were in Larder 1.0. */
fun look(theme: String?, dynamic: Boolean): UiPrefs {
    val d = UiPrefs()
    return d.copy(theme = ThemeMode.entries.firstOrNull { it.name == theme } ?: d.theme, dynamicColor = dynamic, palette = if (dynamic) d.palette else PaletteStyle.SOFT)
}

private const val KEY = "look_"
private val customHueKey = floatPreferencesKey(KEY + "customHue")

private fun flag(name: String) = booleanPreferencesKey(KEY + name)

private inline fun <reified T : Enum<T>> Preferences.choice(name: String, default: T): T =
    this[stringPreferencesKey(KEY + name)]?.let { saved -> enumValues<T>().firstOrNull { it.name == saved } } ?: default
