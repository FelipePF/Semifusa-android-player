package io.github.mmarco94.tambourine.ui

import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext

data class AppearanceSettings(
    val colorScheme: ColorSchemePreference,
    val accentColor: Triple<Double, Double, Double>?,
) {
    enum class ColorSchemePreference {
        NO_PREFERENCE, LIGHT, DARK
    }
}

@Composable
fun systemAppearanceSettings(): State<AppearanceSettings> {
    val isDark = isSystemInDarkTheme()
    val context = LocalContext.current
    val accent = remember(context, isDark) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            try {
                val colorInt = context.getColor(android.R.color.system_accent1_400)
                val r = ((colorInt shr 16) and 0xFF) / 255.0
                val g = ((colorInt shr 8) and 0xFF) / 255.0
                val b = (colorInt and 0xFF) / 255.0
                Triple(r, g, b)
            } catch (_: Throwable) {
                null
            }
        } else {
            null
        }
    }
    return rememberUpdatedState(
        AppearanceSettings(
            colorScheme = if (isDark) AppearanceSettings.ColorSchemePreference.DARK else AppearanceSettings.ColorSchemePreference.LIGHT,
            accentColor = accent,
        )
    )
}
