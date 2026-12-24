package com.l0gic0l.larder

import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import com.l0gic0l.larder.data.AccentColor
import com.l0gic0l.larder.data.BackupPrefs
import com.l0gic0l.larder.data.Contrast
import com.l0gic0l.larder.data.Corners
import com.l0gic0l.larder.data.MotionSpeed
import com.l0gic0l.larder.data.MotionStyle
import com.l0gic0l.larder.data.PaletteStyle
import com.l0gic0l.larder.data.ThemeMode
import com.l0gic0l.larder.data.UiPrefs
import com.l0gic0l.larder.data.look
import com.l0gic0l.larder.data.setLook
import com.l0gic0l.larder.ui.theme.LarderLight
import com.l0gic0l.larder.ui.theme.builtInScheme
import com.l0gic0l.larder.ui.theme.styled
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LookTest {
    private val chosen = UiPrefs(
        theme = ThemeMode.DARK, dynamicColor = false, pureBlack = true, accent = AccentColor.CUSTOM, customHue = 75f, palette = PaletteStyle.MONO,
        contrast = Contrast.HIGH, corners = Corners.SHARP, motion = MotionStyle.SMOOTH, motionSpeed = MotionSpeed.FAST, reduceMotion = true,
    )

    @Test fun startsWithWallpaperColors() {
        assertEquals(UiPrefs(), mutablePreferencesOf().look())
        assertEquals(true, UiPrefs().dynamicColor)
    }

    @Test fun remembersEverySetting() = assertEquals(chosen, mutablePreferencesOf().apply { setLook(chosen) }.look())

    @Test fun replacesWhatItDoesNotKnow() {
        val saved = mutablePreferencesOf().apply { setLook(UiPrefs(corners = Corners.SHARP)) }
        saved[stringPreferencesKey("look_palette")] = "NEON"
        assertEquals(UiPrefs(corners = Corners.SHARP), saved.look())
    }

    /** Whoever had wallpaper colors off in Larder 1.0 sees the very colors they had. */
    @Test fun keepsTheLookOfAnOlderVersion() {
        val old = mutablePreferencesOf(stringPreferencesKey("theme") to "LIGHT", booleanPreferencesKey("dynamic_color") to false)
        val look = old.look()
        assertEquals(UiPrefs(theme = ThemeMode.LIGHT, dynamicColor = false, accent = AccentColor.LARDER, palette = PaletteStyle.SOFT), look)
        assertEquals(LarderLight.primary, builtInScheme(false, look.accent, look.accentHue).styled(look.palette, false).primary)
    }

    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = true; coerceInputValues = true } // as in Backup

    @Test fun aBackupCarriesTheLook() {
        val saved = json.encodeToString(BackupPrefs(look = chosen))
        assertEquals(chosen, json.decodeFromString<BackupPrefs>(saved).look)
        // From a later version, with a palette this one does not have.
        assertEquals(chosen.copy(palette = UiPrefs().palette), json.decodeFromString<BackupPrefs>(saved.replace("MONO", "NEON")).look)
    }

    @Test fun aBackupOfLarder10HasNoLook() = assertNull(json.decodeFromString<BackupPrefs>("""{"theme":"DARK","dynamicColor":false}""").look)
}
