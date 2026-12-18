package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.LocalAppearanceSettings
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.generated.resources.Res
import io.github.felipepf.semifusa.generated.resources.theme_amoled
import io.github.felipepf.semifusa.generated.resources.theme_auto
import io.github.felipepf.semifusa.generated.resources.theme_christmas
import io.github.felipepf.semifusa.generated.resources.theme_custom_image
import io.github.felipepf.semifusa.generated.resources.theme_dark
import io.github.felipepf.semifusa.generated.resources.theme_light
import io.github.felipepf.semifusa.generated.resources.theme_wine
import io.github.felipepf.semifusa.utils.AppFont
import io.github.felipepf.semifusa.utils.HSLColor
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.hsb
import org.jetbrains.compose.resources.StringResource

// See Material3.ColorScheme
const val INACTIVE_ALPHA = .38f
private const val TOO_DARK_THRESHOLD = 0.15
private const val TOO_BRIGHT_THRESHOLD_LIGHT = 0.85
private const val TOO_BRIGHT_THRESHOLD_SATURATION = 0.3

object SemifusaTheme {

    enum class UserPreference(val nameRes: StringResource) {
        AUTO(Res.string.theme_auto),
        LIGHT(Res.string.theme_light),
        DARK(Res.string.theme_dark),
        AMOLED(Res.string.theme_amoled),
        WINE(Res.string.theme_wine),
        CHRISTMAS(Res.string.theme_christmas),
        CUSTOM_IMAGE(Res.string.theme_custom_image),
    }

    val shapes: Shapes = Shapes(
        extraSmall = RoundedCornerShape(size = 4.dp),
        small = RoundedCornerShape(size = 6.dp),
        medium = RoundedCornerShape(8.dp),
        large = RoundedCornerShape(12.dp),
        extraLarge = RoundedCornerShape(16.dp),
    )

    private val defaultPalette = listOf(
        Color(red = 208, green = 188, blue = 255),
        Color(red = 204, green = 194, blue = 220),
        Color(red = 239, green = 184, blue = 200),
    ).map { it.hsb() }

    private val wineColorScheme: ColorScheme = darkColorScheme(
        primary = Color(0xFFE27D8C),
        onPrimary = Color(0xFF4D0014),
        primaryContainer = Color(0xFF800020), // Burgundy clássico (#800020)
        onPrimaryContainer = Color(0xFFFFD9DF),
        surface = Color(0xFF200910), // Vermelho vinho muito escuro
        onSurface = Color(0xFFF7E4E7),
        background = Color(0xFF17050A), // Fundo vinho profundo
        onBackground = Color(0xFFF7E4E7),
        surfaceContainer = Color(0xFF220A11),
        surfaceContainerLow = Color(0xFF1B070D),
        surfaceContainerLowest = Color(0xFF130408),
        surfaceContainerHigh = Color(0xFF2B0E17),
        surfaceContainerHighest = Color(0xFF35121D),
        secondary = Color(0xFFDCA1AB),
        onSecondary = Color(0xFF44121C),
        secondaryContainer = Color(0xFF5D1020), // Deep Merlot (#5D1020)
        onSecondaryContainer = Color(0xFFFFD9DF),
        tertiary = Color(0xFFE5A48F),
        onTertiary = Color(0xFF4B1809),
        tertiaryContainer = Color(0xFF672A19),
        onTertiaryContainer = Color(0xFFFFDBCF),
        outlineVariant = Color(0xFFE27D8C).copy(alpha = 0.2f),
    )

    private val christmasColorScheme: ColorScheme = darkColorScheme(
        primary = Color(0xFFF4C86A),           // Champagne Gold
        onPrimary = Color(0xFF2B1C00),
        primaryContainer = Color(0xFF8C1828),  // Holly Crimson
        onPrimaryContainer = Color(0xFFFFF4DC),
        surface = Color(0xFF0D1E17),           // Deep Pine Velvet
        onSurface = Color(0xFFF5F1E8),         // Warm Snow Ivory
        surfaceVariant = Color(0xFF173126),
        onSurfaceVariant = Color(0xFFC3D4C8),
        background = Color(0xFF07140F),        // Midnight Evergreen
        onBackground = Color(0xFFF5F1E8),
        surfaceContainerLowest = Color(0xFF050F0B),
        surfaceContainerLow = Color(0xFF0B1913),
        surfaceContainer = Color(0xFF10241C),
        surfaceContainerHigh = Color(0xFF162F24),
        surfaceContainerHighest = Color(0xFF1E3C2F),
        secondary = Color(0xFFE55B6B),         // Festive Berry Red
        onSecondary = Color(0xFF3A060E),
        secondaryContainer = Color(0xFF661420),
        onSecondaryContainer = Color(0xFFFFDAD9),
        tertiary = Color(0xFF8CE0C5),          // Frosted Winter Mint
        onTertiary = Color(0xFF052E23),
        tertiaryContainer = Color(0xFF154437),
        onTertiaryContainer = Color(0xFFD2F7EA),
        outlineVariant = Color(0xFFF4C86A).copy(alpha = 0.22f),
    )

    @Immutable
    class ColorSchemeContainer(
        private val primary: HSLColor,
        private val secondary: HSLColor,
        private val tertiary: HSLColor,
    ) {
        val light: ColorScheme by lazy(LazyThreadSafetyMode.PUBLICATION) {
            lightColorScheme(
                primary = primary.color,
                onPrimary = primary.contrast().color,
                primaryContainer = primary.lighter().color,
                onPrimaryContainer = primary.lighter().contrast().color,
                surface = primary.lighter(2f).color,
                onSurface = primary.lighter(2f).contrast().color,
                background = primary.lighter(3f).color,
                onBackground = primary.lighter(3f).contrast().color,
                secondary = secondary.color,
                onSecondary = secondary.contrast().color,
                secondaryContainer = secondary.lighter().color,
                onSecondaryContainer = secondary.lighter().contrast().color,
                tertiary = tertiary.color,
                onTertiary = tertiary.contrast().color,
                tertiaryContainer = tertiary.lighter().color,
                onTertiaryContainer = tertiary.lighter().contrast().color,
                outlineVariant = Color.Black.copy(alpha = 0.1f),
            )
        }

        val dark: ColorScheme by lazy(LazyThreadSafetyMode.PUBLICATION) {
            darkColorScheme(
                primary = primary.color,
                onPrimary = primary.contrast().color,
                primaryContainer = primary.darker(2f).color,
                onPrimaryContainer = primary.darker(2f).contrast().color,
                surface = Color(0xFF1C1C1E),
                onSurface = Color(0xFFE4E4E6),
                background = Color(0xFF141416),
                onBackground = Color(0xFFE4E4E6),
                surfaceContainer = Color(0xFF1E1E22),
                surfaceContainerLow = Color(0xFF18181A),
                surfaceContainerLowest = Color(0xFF121214),
                surfaceContainerHigh = Color(0xFF26262A),
                surfaceContainerHighest = Color(0xFF2E2E32),
                secondary = secondary.color,
                onSecondary = secondary.contrast().color,
                secondaryContainer = secondary.darker().color,
                onSecondaryContainer = secondary.darker().contrast().color,
                tertiary = tertiary.color,
                onTertiary = tertiary.contrast().color,
                tertiaryContainer = tertiary.darker().color,
                onTertiaryContainer = tertiary.darker().contrast().color,
                outlineVariant = Color.White.copy(alpha = 0.2f),
            )
        }

        val amoled: ColorScheme by lazy(LazyThreadSafetyMode.PUBLICATION) {
            darkColorScheme(
                primary = primary.color,
                onPrimary = primary.contrast().color,
                primaryContainer = primary.darker(2f).color,
                onPrimaryContainer = primary.darker(2f).contrast().color,
                surface = Color.Black,
                onSurface = Color.White,
                background = Color.Black,
                onBackground = Color.White,
                surfaceContainer = Color.Black,
                surfaceContainerLow = Color.Black,
                surfaceContainerLowest = Color.Black,
                surfaceContainerHigh = Color(0xFF0A0A0A),
                surfaceContainerHighest = Color(0xFF121212),
                secondary = secondary.color,
                onSecondary = secondary.contrast().color,
                secondaryContainer = secondary.darker(2f).color,
                onSecondaryContainer = secondary.darker(2f).contrast().color,
                tertiary = tertiary.color,
                onTertiary = tertiary.contrast().color,
                tertiaryContainer = tertiary.darker(2f).color,
                onTertiaryContainer = tertiary.darker(2f).contrast().color,
                outlineVariant = Color.White.copy(alpha = 0.15f),
            )
        }

        val wine: ColorScheme
            get() = wineColorScheme

        val christmas: ColorScheme
            get() = christmasColorScheme

        @Composable
        fun auto(): ColorScheme {
            val theme by Preferences.theme.state
            return when (theme) {
                UserPreference.LIGHT -> light
                UserPreference.DARK -> dark
                UserPreference.AMOLED -> amoled
                UserPreference.WINE -> wine
                UserPreference.CHRISTMAS -> christmas
                UserPreference.CUSTOM_IMAGE -> dark
                UserPreference.AUTO -> when (LocalAppearanceSettings.current.colorScheme) {
                    AppearanceSettings.ColorSchemePreference.LIGHT -> light
                    AppearanceSettings.ColorSchemePreference.NO_PREFERENCE -> light
                    AppearanceSettings.ColorSchemePreference.DARK -> dark
                }
            }
        }
    }

    @Composable
    fun getDefaultScheme(): ColorScheme {
        val accent = LocalAppearanceSettings.current.accentColor
        val container = remember(accent) {
            val palette = accent?.let { listOf(HSLColor.fromRgb(it)) } ?: defaultPalette
            colorScheme(palette)
        }
        return container.auto()
    }

    fun colorScheme(palette: List<HSLColor>): ColorSchemeContainer {
        fun penalty(color: HSLColor): Float {
            return if (color.lightness < TOO_DARK_THRESHOLD) {
                1 - color.lightness
            } else if (color.lightness > TOO_BRIGHT_THRESHOLD_LIGHT && color.saturation < TOO_BRIGHT_THRESHOLD_SATURATION) {
                color.lightness
            } else 0f
        }

        val sorted = palette.sortedBy { color -> penalty(color) }
        val primary = sorted[0].pastel()
        val secondary = sorted.getOrNull(1)?.pastel() ?: primary
        val tertiary = sorted.getOrNull(2)?.pastel() ?: secondary
        return ColorSchemeContainer(
            primary = primary,
            secondary = secondary,
            tertiary = tertiary,
        )
    }

    val typography: Typography
        @Composable
        get() {
            val appFont by Preferences.appFont.state
            return when (appFont) {
                AppFont.SYSTEM -> systemTypography
                AppFont.INTER -> interTypography
            }
        }
}

private val systemTypography = Typography()

val InterFontFamily = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_bold, FontWeight.Bold),
)

private fun createTypography(fontFamily: FontFamily): Typography {
    val default = Typography()
    return Typography(
        displayLarge = default.displayLarge.copy(fontFamily = fontFamily),
        displayMedium = default.displayMedium.copy(fontFamily = fontFamily),
        displaySmall = default.displaySmall.copy(fontFamily = fontFamily),
        headlineLarge = default.headlineLarge.copy(fontFamily = fontFamily),
        headlineMedium = default.headlineMedium.copy(fontFamily = fontFamily),
        headlineSmall = default.headlineSmall.copy(fontFamily = fontFamily),
        titleLarge = default.titleLarge.copy(fontFamily = fontFamily),
        titleMedium = default.titleMedium.copy(fontFamily = fontFamily),
        titleSmall = default.titleSmall.copy(fontFamily = fontFamily),
        bodyLarge = default.bodyLarge.copy(fontFamily = fontFamily),
        bodyMedium = default.bodyMedium.copy(fontFamily = fontFamily),
        bodySmall = default.bodySmall.copy(fontFamily = fontFamily),
        labelLarge = default.labelLarge.copy(fontFamily = fontFamily),
        labelMedium = default.labelMedium.copy(fontFamily = fontFamily),
        labelSmall = default.labelSmall.copy(fontFamily = fontFamily),
    )
}

private val interTypography by lazy { createTypography(InterFontFamily) }
