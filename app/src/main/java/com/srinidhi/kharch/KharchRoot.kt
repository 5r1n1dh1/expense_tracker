package com.srinidhi.kharch

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import com.srinidhi.kharch.data.prefs.GlassIntensityPreference
import com.srinidhi.kharch.data.prefs.Settings
import com.srinidhi.kharch.data.prefs.ThemePreference
import com.srinidhi.kharch.ui.BuildInfo
import com.srinidhi.kharch.ui.glass.GlassIntensity
import com.srinidhi.kharch.ui.motion.LocalReduceMotion
import com.srinidhi.kharch.ui.motion.ProvideHaptics
import com.srinidhi.kharch.ui.theme.KharchTheme

/**
 * The app shell. Applies live user preferences (theme, glass intensity, high contrast,
 * reduced motion, and haptics) to the whole composition tree.
 */
@Composable
fun KharchRoot(
    nav: @Composable () -> Unit = { Text(text = "Kharch ${BuildInfo.VERSION_NAME}") },
    hapticsEnabled: Boolean = true,
    settings: Settings? = null,
) {
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (settings?.theme ?: ThemePreference.SYSTEM) {
        ThemePreference.SYSTEM -> systemDark
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
    }
    val glassIntensity = when (settings?.glassIntensity ?: GlassIntensityPreference.EXAGGERATED) {
        GlassIntensityPreference.SUBTLE -> GlassIntensity.Subtle
        GlassIntensityPreference.NORMAL -> GlassIntensity.Normal
        GlassIntensityPreference.EXAGGERATED -> GlassIntensity.Exaggerated
    }
    val effectiveHaptics = settings?.hapticsEnabled ?: hapticsEnabled
    val highContrast = settings?.highContrast ?: false
    val reduceMotion = settings?.reduceMotion ?: false

    KharchTheme(
        darkTheme = darkTheme,
        glassIntensity = glassIntensity,
        highContrast = highContrast,
    ) {
        CompositionLocalProvider(LocalReduceMotion provides reduceMotion) {
            ProvideHaptics(enabled = effectiveHaptics) {
                nav()
            }
        }
    }
}
