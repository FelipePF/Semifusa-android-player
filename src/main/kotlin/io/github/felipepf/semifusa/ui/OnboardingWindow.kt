package io.github.felipepf.semifusa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.audio.AutoEqRepository
import io.github.felipepf.semifusa.audio.DolbyAtmosDetector
import io.github.felipepf.semifusa.audio.ParametricEqManager
import io.github.felipepf.semifusa.audio.ParametricEqPreset
import io.github.felipepf.semifusa.audio.SpatialAudioMode
import io.github.felipepf.semifusa.audio.SystemSpatialStatus
import io.github.felipepf.semifusa.audio.TrackChangeOverlay
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.AlbumCoverStyle
import io.github.felipepf.semifusa.utils.AppFont
import io.github.felipepf.semifusa.utils.LibraryViewMode
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.ProgressBarStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource

private const val ONBOARDING_PAGE_COUNT = 8

@Composable
fun OnboardingWindow(
    isReplayFromSettings: Boolean,
    onFinish: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = 0) { ONBOARDING_PAGE_COUNT }
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current

    val finishFlow = {
        Preferences.onboardingCompleted.set(true)
        onFinish()
    }

    BackHandler(enabled = true) {
        if (pagerState.currentPage > 0) {
            scope.launch { pagerState.animateScrollToPage(pagerState.currentPage - 1) }
        } else {
            finishFlow()
        }
    }

    // Re-read current theme dynamically so picking a theme on Step 2 updates the whole wizard LIVE!
    val currentTheme by Preferences.theme.state
    val colorScheme = SemifusaTheme.getDefaultScheme()

    MaterialTheme(
        colorScheme = colorScheme,
        typography = SemifusaTheme.typography,
        shapes = SemifusaTheme.shapes,
    ) {
        val bgColor by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.background,
            animationSpec = tween(320),
            label = "onboardingBg",
        )
        val primaryColor by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.primary,
            animationSpec = tween(320),
            label = "onboardingPrimary",
        )
        val secondaryColor by animateColorAsState(
            targetValue = MaterialTheme.colorScheme.secondary,
            animationSpec = tween(320),
            label = "onboardingSecondary",
        )

        val infiniteTransition = rememberInfiniteTransition(label = "onboardingAura")
        val auraPulse by infiniteTransition.animateFloat(
            initialValue = 0.88f,
            targetValue = 1.12f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 3600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse,
            ),
            label = "auraPulse",
        )

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = bgColor,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        val r = size.minDimension * 0.65f * auraPulse
                        drawCircle(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    primaryColor.copy(alpha = 0.20f),
                                    secondaryColor.copy(alpha = 0.08f),
                                    Color.Transparent,
                                ),
                                center = Offset(size.width * 0.5f, size.height * 0.14f),
                                radius = r.coerceAtLeast(1f),
                            ),
                            radius = r.coerceAtLeast(1f),
                            center = Offset(size.width * 0.5f, size.height * 0.14f),
                        )
                    }
                    .windowInsetsPadding(
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top)
                    )
                    .navigationBarsPadding(),
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    // Top bar: step indicator pill + Skip button
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
                        ) {
                            Text(
                                text = stringResource(
                                    Res.string.onboarding_step_counter,
                                    pagerState.currentPage + 1,
                                    ONBOARDING_PAGE_COUNT,
                                ),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            )
                        }
                        TextButton(
                            onClick = {
                                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                finishFlow()
                            },
                        ) {
                            Text(
                                text = stringResource(Res.string.onboarding_skip),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }

                    // Swipeable pages
                    HorizontalPager(
                        state = pagerState,
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        beyondViewportPageCount = 1,
                    ) { page ->
                        when (page) {
                            0 -> LanguageStepPage()
                            1 -> WelcomeStepPage()
                            2 -> ThemeAndAppearanceStepPage(currentTheme = currentTheme)
                            3 -> LibraryStepPage()
                            4 -> PlayerAndLyricsStepPage()
                            5 -> SpatialAudioStepPage()
                            6 -> PersonalAndHeadphoneProfileStepPage()
                            else -> AppTourStepPage()
                        }
                    }

                    // Bottom navigation bar: Back button + Page indicator dots + Next/Finish button
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        // Animated pill dots
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            repeat(ONBOARDING_PAGE_COUNT) { idx ->
                                val active = pagerState.currentPage == idx
                                val dotWidth by animateDpAsState(
                                    targetValue = if (active) 24.dp else 7.dp,
                                    animationSpec = tween(220),
                                    label = "dotWidth",
                                )
                                Box(
                                    modifier = Modifier
                                        .height(7.dp)
                                        .width(dotWidth)
                                        .clip(CircleShape)
                                        .background(
                                            if (active) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.22f)
                                        )
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (pagerState.currentPage > 0) {
                                FilledTonalButton(
                                    onClick = {
                                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        scope.launch {
                                            pagerState.animateScrollToPage(pagerState.currentPage - 1)
                                        }
                                    },
                                    shape = CircleShape,
                                    modifier = Modifier.height(48.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(stringResource(Res.string.onboarding_back))
                                }
                            }

                            val isLastPage = pagerState.currentPage == ONBOARDING_PAGE_COUNT - 1
                            Button(
                                onClick = {
                                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    if (isLastPage) {
                                        finishFlow()
                                    } else {
                                        scope.launch {
                                            pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                        }
                                    }
                                },
                                shape = CircleShape,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp),
                            ) {
                                Text(
                                    text = if (isLastPage) {
                                        stringResource(
                                            if (isReplayFromSettings) Res.string.onboarding_finish_tour
                                            else Res.string.onboarding_finish_start
                                        )
                                    } else {
                                        stringResource(Res.string.onboarding_next)
                                    },
                                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                )
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    imageVector = if (isLastPage) Icons.Default.Check else Icons.AutoMirrored.Filled.ArrowForward,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LanguageStepPage() {
    val selectedLang by Preferences.appLanguage.state
    val languages = remember {
        listOf(
            Triple("", "AUTO", null),
            Triple("pt-BR", "PT", "Português (Brasil)"),
            Triple("en", "EN", "English"),
            Triple("es", "ES", "Español"),
            Triple("de", "DE", "Deutsch"),
            Triple("fr", "FR", "Français"),
            Triple("it", "IT", "Italiano"),
            Triple("ru", "RU", "Русский"),
            Triple("hr", "HR", "Hrvatski"),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.Translate,
            title = stringResource(Res.string.onboarding_lang_title),
            subtitle = stringResource(Res.string.onboarding_lang_subtitle),
        )

        Spacer(Modifier.height(14.dp))

        languages.forEach { (tag, badge, nativeName) ->
            val selected = selectedLang == tag
            val label = nativeName ?: stringResource(Res.string.language_system_default)
            Surface(
                onClick = { Preferences.appLanguage.set(tag) },
                shape = RoundedCornerShape(15.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                },
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 3.5.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                        } else {
                            MaterialTheme.colorScheme.surface.copy(alpha = 0.6f)
                        },
                    ) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.ExtraBold,
                                letterSpacing = 0.4.sp,
                            ),
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        )
                    }
                    Text(
                        text = label,
                        style = MaterialTheme.typography.titleSmall.copy(
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }
        Spacer(Modifier.height(10.dp))
    }
}

@Composable
private fun WelcomeStepPage() {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Spacer(Modifier.height(12.dp))
        Box(
            modifier = Modifier
                .size(118.dp)
                .clip(RoundedCornerShape(30.dp))
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f))
                .border(
                    width = 1.5.dp,
                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                    shape = RoundedCornerShape(30.dp),
                ),
            contentAlignment = Alignment.Center,
        ) {
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = stringResource(Res.string.app_name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(98.dp)
                    .clip(RoundedCornerShape(24.dp)),
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = stringResource(Res.string.onboarding_welcome_title),
            style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(6.dp))
        Text(
            text = stringResource(Res.string.onboarding_welcome_tagline),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(Res.string.onboarding_welcome_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
        )

        Spacer(Modifier.height(24.dp))

        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            WelcomeHighlightRow(
                icon = Icons.Default.Equalizer,
                text = stringResource(Res.string.onboarding_welcome_pill_dsp),
                accent = MaterialTheme.colorScheme.primary,
            )
            WelcomeHighlightRow(
                icon = Icons.Default.Lyrics,
                text = stringResource(Res.string.onboarding_welcome_pill_lyrics),
                accent = MaterialTheme.colorScheme.secondary,
            )
            WelcomeHighlightRow(
                icon = Icons.Default.Bolt,
                text = stringResource(Res.string.onboarding_welcome_pill_fast),
                accent = MaterialTheme.colorScheme.tertiary,
            )
        }

        Spacer(Modifier.height(22.dp))

        Text(
            text = stringResource(Res.string.onboarding_welcome_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
            textAlign = TextAlign.Center,
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun WelcomeHighlightRow(
    icon: ImageVector,
    text: String,
    accent: Color,
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(accent.copy(alpha = 0.16f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accent,
                    modifier = Modifier.size(20.dp),
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

private data class ThemeSwatchOption(
    val pref: SemifusaTheme.UserPreference,
    val bgSwatch: Color,
    val accentSwatch: Color,
    val icon: ImageVector,
)

@Composable
private fun ThemeAndAppearanceStepPage(currentTheme: SemifusaTheme.UserPreference) {
    val coverStyle by Preferences.albumCoverStyle.state
    val coverReaction by Preferences.coverMusicReaction.state
    val selectedFont by Preferences.appFont.state

    val themeOptions = remember {
        listOf(
            ThemeSwatchOption(SemifusaTheme.UserPreference.AUTO, Color(0xFF3A3A48), Color(0xFF90CAF9), Icons.Default.BrightnessAuto),
            ThemeSwatchOption(SemifusaTheme.UserPreference.LIGHT, Color(0xFFF5F5FA), Color(0xFF3B6FD4), Icons.Default.LightMode),
            ThemeSwatchOption(SemifusaTheme.UserPreference.DARK, Color(0xFF1A1B22), Color(0xFFA8C7FA), Icons.Default.DarkMode),
            ThemeSwatchOption(SemifusaTheme.UserPreference.AMOLED, Color(0xFF000000), Color(0xFFE0E0E0), Icons.Default.Contrast),
            ThemeSwatchOption(SemifusaTheme.UserPreference.WINE, Color(0xFF200910), Color(0xFFE27D8C), Icons.Default.LocalBar),
            ThemeSwatchOption(SemifusaTheme.UserPreference.CHRISTMAS, Color(0xFF142419), Color(0xFFF4C86A), Icons.Default.AcUnit),
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.Palette,
            title = stringResource(Res.string.onboarding_theme_title),
            subtitle = stringResource(Res.string.onboarding_theme_subtitle),
        )

        Spacer(Modifier.height(16.dp))

        // 2x3 Live Theme Swatch Grid
        themeOptions.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowItems.forEach { option ->
                    val selected = currentTheme == option.pref
                    Surface(
                        onClick = { Preferences.theme.set(option.pref) },
                        shape = RoundedCornerShape(16.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.6.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            // Mini dual-tone color swatch
                            Box(
                                modifier = Modifier
                                    .size(30.dp)
                                    .clip(CircleShape)
                                    .background(option.bgSwatch)
                                    .border(1.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                                contentAlignment = Alignment.Center,
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(12.dp)
                                        .clip(CircleShape)
                                        .background(option.accentSwatch),
                                )
                            }
                            Text(
                                text = stringResource(option.pref.nameRes),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
        }

        Spacer(Modifier.height(10.dp))

        // App Font Family (live preview in each font's own typeface!)
        Text(
            text = stringResource(Res.string.settings_font_family),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        AppFont.entries.chunked(2).forEach { rowFonts ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                rowFonts.forEach { fontOption ->
                    val selected = selectedFont == fontOption
                    Surface(
                        onClick = { Preferences.appFont.set(fontOption) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Text(
                                text = stringResource(fontOption.nameRes),
                                style = MaterialTheme.typography.bodyMedium.copy(
                                    fontFamily = fontOption.toFontFamily(),
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }

        Spacer(Modifier.height(6.dp))

        // Player Cover Style
        Text(
            text = stringResource(Res.string.onboarding_cover_style_title),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            val styles = listOf(
                Triple(AlbumCoverStyle.STANDARD, stringResource(Res.string.onboarding_cover_standard), Icons.Default.CropSquare),
                Triple(AlbumCoverStyle.FULL, stringResource(Res.string.onboarding_cover_full), Icons.Default.Fullscreen),
            )
            styles.forEach { (style, label, icon) ->
                val selected = coverStyle == style
                Surface(
                    onClick = { Preferences.albumCoverStyle.set(style) },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f)
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                    ),
                    modifier = Modifier.weight(1f),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            ),
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        // Dynamic description explaining the selected Player Cover Style
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Crossfade(
                targetState = coverStyle,
                animationSpec = tween(200),
                label = "coverStyleDesc",
            ) { style ->
                val descText = when (style) {
                    AlbumCoverStyle.STANDARD -> stringResource(Res.string.onboarding_cover_standard_desc)
                    AlbumCoverStyle.FULL -> stringResource(Res.string.onboarding_cover_full_desc)
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = if (style == AlbumCoverStyle.FULL) Icons.Default.Fullscreen else Icons.Default.CropSquare,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp),
                    )
                    Text(
                        text = descText,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        OnboardingToggleCard(
            icon = Icons.Default.GraphicEq,
            title = stringResource(Res.string.onboarding_cover_reaction_title),
            description = stringResource(Res.string.onboarding_cover_reaction_desc),
            checked = coverReaction,
            onCheckedChange = { Preferences.coverMusicReaction.set(it) },
        )

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun LibraryStepPage() {
    val selectedMode by Preferences.libraryViewMode.state
    val vinylEnabled by Preferences.libraryPlayingVinylDisc.state
    val titleHighlightEnabled by Preferences.libraryPlayingTitleHighlight.state
    val albumInfoEnabled by Preferences.onlineAlbumInfoEnabled.state

    val modeOrder = remember {
        listOf(
            LibraryViewMode.ALBUM_GRID,
            LibraryViewMode.GROUPED_LIST,
            LibraryViewMode.FLAT_SONGS,
            LibraryViewMode.ARTIST_GRID,
            LibraryViewMode.FOLDER_LIST,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.LibraryMusic,
            title = stringResource(Res.string.onboarding_library_title),
            subtitle = stringResource(Res.string.onboarding_library_subtitle),
        )

        Spacer(Modifier.height(14.dp))

        modeOrder.forEach { mode ->
            val selected = selectedMode == mode
            val icon = when (mode) {
                LibraryViewMode.ALBUM_GRID -> Icons.Default.GridView
                LibraryViewMode.GROUPED_LIST -> Icons.AutoMirrored.Filled.ViewList
                LibraryViewMode.FLAT_SONGS -> Icons.Default.MusicNote
                LibraryViewMode.ARTIST_GRID -> Icons.Default.Groups
                LibraryViewMode.FOLDER_LIST -> Icons.Default.Folder
            }
            Surface(
                onClick = { Preferences.libraryViewMode.set(mode) },
                shape = RoundedCornerShape(16.dp),
                color = if (selected) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.48f)
                } else {
                    MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                },
                border = BorderStroke(
                    width = if (selected) 1.5.dp else 1.dp,
                    color = if (selected) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(36.dp)
                            .background(
                                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
                                else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                                CircleShape,
                            ),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = stringResource(mode.labelRes),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.SemiBold,
                                ),
                            )
                            if (mode == LibraryViewMode.ALBUM_GRID) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                ) {
                                    Text(
                                        text = stringResource(Res.string.onboarding_recommended),
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.Bold,
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                    )
                                }
                            }
                        }
                        Text(
                            text = stringResource(mode.descRes),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    RadioButton(selected = selected, onClick = null)
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        OnboardingToggleCard(
            icon = Icons.Default.Album,
            title = stringResource(Res.string.settings_library_playing_vinyl_disc),
            description = stringResource(Res.string.settings_library_playing_vinyl_disc_desc),
            checked = vinylEnabled,
            onCheckedChange = { Preferences.libraryPlayingVinylDisc.set(it) },
        )
        Spacer(Modifier.height(8.dp))
        OnboardingToggleCard(
            icon = Icons.Default.AutoAwesome,
            title = stringResource(Res.string.settings_library_playing_title_highlight),
            description = stringResource(Res.string.settings_library_playing_title_highlight_desc),
            checked = titleHighlightEnabled,
            onCheckedChange = { Preferences.libraryPlayingTitleHighlight.set(it) },
        )
        Spacer(Modifier.height(8.dp))
        OnboardingToggleCard(
            icon = Icons.Default.AutoStories,
            title = stringResource(Res.string.settings_online_album_info),
            description = stringResource(Res.string.settings_online_album_info_desc),
            checked = albumInfoEnabled,
            onCheckedChange = { Preferences.onlineAlbumInfoEnabled.set(it) },
        )
        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun PlayerAndLyricsStepPage() {
    val lyricsFocus by Preferences.lyricsFocusMode.state
    val onlineLyrics by Preferences.onlineLyricsEnabled.state
    val progressStyle by Preferences.progressBarStyle.state
    val showSpecs by Preferences.showAudioSpecs.state

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.Lyrics,
            title = stringResource(Res.string.onboarding_player_title),
            subtitle = stringResource(Res.string.onboarding_player_subtitle),
        )

        Spacer(Modifier.height(14.dp))

        // Live mini preview of Focused Lyrics Mode
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(
                1.dp,
                if (lyricsFocus) MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)
                else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
            ),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primary.copy(alpha = if (lyricsFocus) 0.18f else 0.05f),
                                MaterialTheme.colorScheme.secondary.copy(alpha = if (lyricsFocus) 0.12f else 0.03f),
                            )
                        )
                    )
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text(
                    text = "♪  ${stringResource(Res.string.onboarding_welcome_tagline)}  ♪",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (lyricsFocus) 0.42f else 0.55f),
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = stringResource(Res.string.onboarding_lyrics_focus_title),
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontWeight = if (lyricsFocus) FontWeight.ExtraBold else FontWeight.Medium,
                    ),
                    color = if (lyricsFocus) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    text = "24-bit • 96 kHz • FLAC",
                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        OnboardingToggleCard(
            icon = Icons.Default.Subtitles,
            title = stringResource(Res.string.onboarding_lyrics_focus_title),
            description = stringResource(Res.string.onboarding_lyrics_focus_desc),
            checked = lyricsFocus,
            onCheckedChange = { Preferences.lyricsFocusMode.set(it) },
        )
        Spacer(Modifier.height(8.dp))
        OnboardingToggleCard(
            icon = Icons.Default.CloudDownload,
            title = stringResource(Res.string.onboarding_lyrics_online_title),
            description = stringResource(Res.string.onboarding_lyrics_online_desc),
            checked = onlineLyrics,
            onCheckedChange = { Preferences.onlineLyricsEnabled.set(it) },
        )
        Spacer(Modifier.height(8.dp))
        OnboardingToggleCard(
            icon = Icons.Default.HighQuality,
            title = stringResource(Res.string.onboarding_specs_title),
            description = stringResource(Res.string.onboarding_specs_desc),
            checked = showSpecs,
            onCheckedChange = { Preferences.showAudioSpecs.set(it) },
        )

        Spacer(Modifier.height(14.dp))

        Text(
            text = stringResource(Res.string.onboarding_progress_title),
            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier.padding(bottom = 8.dp),
        )

        // Live visual illustration of the currently selected Progress Bar Style
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 10.dp),
        ) {
            Crossfade(
                targetState = progressStyle,
                animationSpec = tween(220),
                label = "progressStyleIllustration",
            ) { style ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                ) {
                    ProgressBarStylePreview(
                        style = style,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "1:42",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Text(
                            text = stringResource(style.labelRes),
                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "2:56",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = stringResource(style.descRes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }

        ProgressBarStyle.entries.chunked(2).forEach { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                rowItems.forEach { style ->
                    val selected = progressStyle == style
                    Surface(
                        onClick = { Preferences.progressBarStyle.set(style) },
                        shape = RoundedCornerShape(14.dp),
                        color = if (selected) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        } else {
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
                        },
                        border = BorderStroke(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f),
                        ),
                        modifier = Modifier.weight(1f),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            if (selected) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(15.dp),
                                )
                            }
                            Text(
                                text = stringResource(style.labelRes),
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun SpatialAudioStepPage() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val spatialEnabled by Preferences.spatialAudioEnabled.state
    val spatialModeId by Preferences.spatialAudioMode.state
    val headsetBubble by Preferences.headsetConnectBubbleEnabled.state
    val trackChangePopup by Preferences.backgroundTrackChangePopup.state
    var canDrawOverlays by remember(context) {
        mutableStateOf(TrackChangeOverlay.canDrawOverlays(context))
    }

    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays = TrackChangeOverlay.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var dolbyStatus by remember {
        mutableStateOf(
            SystemSpatialStatus(
                isSupported = false,
                hasDolbyHardware = false,
                hasNativeSpatializer = false,
                isSystemActive = false,
            )
        )
    }

    LaunchedEffect(context) {
        dolbyStatus = withContext(Dispatchers.IO) { DolbyAtmosDetector.detect(context) }
    }
    DisposableEffect(context) {
        val unregister = DolbyAtmosDetector.observeChanges(context) { updated ->
            dolbyStatus = updated
        }
        onDispose { unregister() }
    }

    val isDolbySystemActive = dolbyStatus.isSupported && dolbyStatus.isSystemActive == true
    val effectiveSpatialEnabled = spatialEnabled || isDolbySystemActive

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.SpatialAudio,
            title = stringResource(Res.string.onboarding_spatial_title),
            subtitle = stringResource(Res.string.onboarding_spatial_subtitle),
        )

        Spacer(Modifier.height(14.dp))

        if (isDolbySystemActive) {
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 10.dp),
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.SurroundSound,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(Res.string.onboarding_spatial_dolby_live),
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Medium),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
        }

        OnboardingToggleCard(
            icon = Icons.Default.Headphones,
            title = stringResource(Res.string.settings_in_ear_spatial_enable),
            description = stringResource(Res.string.settings_in_ear_spatial_desc),
            checked = effectiveSpatialEnabled,
            enabled = !isDolbySystemActive,
            onCheckedChange = { enabled ->
                if (!isDolbySystemActive) {
                    Preferences.spatialAudioEnabled.set(enabled)
                }
            },
        )

        if (effectiveSpatialEnabled) {
            Spacer(Modifier.height(10.dp))
            val modes = listOf(
                Triple(SpatialAudioMode.STEAM_AUDIO_HRTF, stringResource(Res.string.settings_spatial_mode_steam), stringResource(Res.string.settings_spatial_mode_steam_desc)),
                Triple(SpatialAudioMode.WIDE_SOUNDSTAGE, stringResource(Res.string.settings_spatial_mode_wide), stringResource(Res.string.settings_spatial_mode_wide_desc)),
                Triple(SpatialAudioMode.STUDIO_MONITORS, stringResource(Res.string.settings_spatial_mode_studio), stringResource(Res.string.settings_spatial_mode_studio_desc)),
            )
            modes.forEach { (mode, title, desc) ->
                val selected = !isDolbySystemActive && spatialModeId == mode.id
                val locked = isDolbySystemActive
                Surface(
                    onClick = {
                        if (!locked) {
                            Preferences.spatialAudioMode.set(mode.id)
                            Preferences.spatialAudioEnabled.set(true)
                        }
                    },
                    enabled = !locked,
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (locked) 0.2f else 0.35f)
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                                color = if (locked) MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
                                else MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = desc,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (locked) 0.45f else 0.9f),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        RadioButton(selected = selected, enabled = !locked, onClick = null)
                    }
                }
            }

            if (dolbyStatus.isSupported) {
                val selected = isDolbySystemActive || spatialModeId == SpatialAudioMode.DOLBY_ATMOS.id
                Surface(
                    onClick = {
                        Preferences.spatialAudioMode.set(SpatialAudioMode.DOLBY_ATMOS.id)
                        Preferences.spatialAudioEnabled.set(true)
                    },
                    shape = RoundedCornerShape(14.dp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    },
                    border = BorderStroke(
                        width = if (selected) 1.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(Res.string.settings_spatial_mode_dolby),
                                style = MaterialTheme.typography.titleSmall.copy(
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                ),
                            )
                            Text(
                                text = stringResource(Res.string.settings_spatial_mode_dolby_desc),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        RadioButton(selected = selected, onClick = null)
                    }
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        OnboardingToggleCard(
            icon = Icons.Default.BluetoothAudio,
            title = stringResource(Res.string.onboarding_spatial_bubble_title),
            description = stringResource(Res.string.onboarding_spatial_bubble_desc),
            checked = headsetBubble,
            recommended = true,
            onCheckedChange = { Preferences.headsetConnectBubbleEnabled.set(it) },
        )

        Spacer(Modifier.height(10.dp))

        OnboardingToggleCard(
            icon = Icons.Default.Layers,
            title = stringResource(Res.string.onboarding_popup_title),
            description = stringResource(Res.string.onboarding_popup_desc),
            checked = trackChangePopup,
            recommended = true,
            onCheckedChange = { enabled ->
                Preferences.backgroundTrackChangePopup.set(enabled)
                canDrawOverlays = TrackChangeOverlay.canDrawOverlays(context)
            },
        )

        if (trackChangePopup) {
            Spacer(Modifier.height(8.dp))
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = if (canDrawOverlays) {
                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
                } else {
                    MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.42f)
                },
                border = BorderStroke(
                    width = 1.dp,
                    color = if (canDrawOverlays) {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    } else {
                        MaterialTheme.colorScheme.secondary.copy(alpha = 0.45f)
                    },
                ),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = if (canDrawOverlays) Icons.Default.CheckCircle else Icons.Default.Info,
                            contentDescription = null,
                            tint = if (canDrawOverlays) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
                            modifier = Modifier
                                .padding(top = 1.dp)
                                .size(20.dp),
                        )
                        Text(
                            text = if (canDrawOverlays) {
                                stringResource(Res.string.onboarding_popup_overlay_granted)
                            } else {
                                stringResource(Res.string.onboarding_popup_overlay_why)
                            },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontWeight = if (canDrawOverlays) FontWeight.SemiBold else FontWeight.Normal,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (!canDrawOverlays) {
                        FilledTonalButton(
                            onClick = { TrackChangeOverlay.openOverlayPermissionSettings(context) },
                            shape = CircleShape,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Layers,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = stringResource(Res.string.onboarding_popup_overlay_grant),
                                style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            )
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun AppTourStepPage() {
    val tips = listOf(
        Triple(
            Icons.Default.Swipe,
            stringResource(Res.string.onboarding_tip_nav_title),
            stringResource(Res.string.onboarding_tip_nav_desc),
        ),
        Triple(
            Icons.Default.TouchApp,
            stringResource(Res.string.onboarding_tip_longpress_title),
            stringResource(Res.string.onboarding_tip_longpress_desc),
        ),
        Triple(
            Icons.Default.Equalizer,
            stringResource(Res.string.onboarding_tip_audiolab_title),
            stringResource(Res.string.onboarding_tip_audiolab_desc),
        ),
        Triple(
            Icons.Default.Lyrics,
            stringResource(Res.string.onboarding_tip_lyrics_title),
            stringResource(Res.string.onboarding_tip_lyrics_desc),
        ),
        Triple(
            Icons.Default.Cast,
            stringResource(Res.string.onboarding_tip_cast_title),
            stringResource(Res.string.onboarding_tip_cast_desc),
        ),
        Triple(
            Icons.Default.Timer,
            stringResource(Res.string.onboarding_tip_timed_session_title),
            stringResource(Res.string.onboarding_tip_timed_session_desc),
        ),
        Triple(
            Icons.Default.DevicesFold,
            stringResource(Res.string.onboarding_tip_extras_title),
            stringResource(Res.string.onboarding_tip_extras_desc),
        ),
    )

    val accents = listOf(
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary,
        MaterialTheme.colorScheme.primary,
        MaterialTheme.colorScheme.secondary,
        MaterialTheme.colorScheme.tertiary,
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        StepHeader(
            icon = Icons.Default.Explore,
            title = stringResource(Res.string.onboarding_tour_title),
            subtitle = stringResource(Res.string.onboarding_tour_subtitle),
        )

        Spacer(Modifier.height(14.dp))

        tips.forEachIndexed { idx, (icon, title, desc) ->
            val accent = accents[idx % accents.size]
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.40f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .background(accent.copy(alpha = 0.16f), RoundedCornerShape(12.dp)),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = desc,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))
    }
}

@Composable
private fun StepHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp),
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.ExtraBold),
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun OnboardingToggleCard(
    icon: ImageVector,
    title: String,
    description: String,
    checked: Boolean,
    enabled: Boolean = true,
    recommended: Boolean = false,
    onCheckedChange: (Boolean) -> Unit,
) {
    Surface(
        onClick = { if (enabled) onCheckedChange(!checked) },
        enabled = enabled,
        shape = RoundedCornerShape(16.dp),
        color = if (checked) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.38f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f)
        },
        border = BorderStroke(
            width = 1.dp,
            color = if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f),
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .background(
                        if (checked) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                        else MaterialTheme.colorScheme.surface.copy(alpha = 0.55f),
                        CircleShape,
                    ),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = if (checked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (recommended) {
                    Spacer(Modifier.height(3.dp))
                    Surface(
                        shape = RoundedCornerShape(6.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                    ) {
                        Text(
                            text = stringResource(Res.string.onboarding_recommended),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                    Spacer(Modifier.height(3.dp))
                }
                Text(
                    text = description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Switch(
                checked = checked,
                onCheckedChange = if (enabled) onCheckedChange else null,
                enabled = enabled,
            )
        }
    }
}

@Composable
private fun PersonalAndHeadphoneProfileStepPage() {
    val savedName by Preferences.userName.state
    var nameDraft by remember(savedName) { mutableStateOf(savedName) }
    val savedProfiles by AutoEqRepository.savedProfiles.collectAsState()
    val activeAutoEqId by ParametricEqManager.activeAutoEqProfileId.collectAsState()
    val currentPreset by ParametricEqManager.currentPreset.collectAsState()
    val peqEnabled by ParametricEqManager.isEnabled.collectAsState()
    var showAutoEqSearch by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        AutoEqRepository.ensureLoadedAsync()
    }

    val quickPresets = remember {
        listOf(
            ParametricEqPreset.FLAT to Res.string.settings_peq_preset_flat,
            ParametricEqPreset.HARMAN_IEM to Res.string.settings_peq_preset_harman,
            ParametricEqPreset.BASS_BOOST to Res.string.settings_peq_preset_bass,
            ParametricEqPreset.VOCAL_CLARITY to Res.string.settings_peq_preset_vocal,
            ParametricEqPreset.ACOUSTIC to Res.string.settings_peq_preset_acoustic,
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        StepHeader(
            icon = Icons.Default.Headphones,
            title = stringResource(Res.string.onboarding_profile_title),
            subtitle = stringResource(Res.string.onboarding_profile_subtitle),
        )

        // 1. User Name Card
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(20.dp),
                    )
                    Text(
                        text = stringResource(Res.string.onboarding_profile_name_title),
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { raw ->
                        val limited = raw.take(32)
                        nameDraft = limited
                        Preferences.userName.set(limited)
                    },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    placeholder = {
                        Text(
                            text = stringResource(Res.string.onboarding_profile_name_hint),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    },
                    trailingIcon = {
                        if (nameDraft.isNotEmpty()) {
                            IconButton(
                                onClick = {
                                    nameDraft = ""
                                    Preferences.userName.set("")
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Clear,
                                    contentDescription = null,
                                )
                            }
                        }
                    },
                )

                Text(
                    text = stringResource(Res.string.onboarding_profile_name_desc),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // 2. Headphone Audio Profile (AutoEq + Quick Presets)
        Surface(
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = stringResource(Res.string.onboarding_profile_eq_title),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = stringResource(Res.string.onboarding_profile_eq_desc),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                Button(
                    onClick = { showAutoEqSearch = true },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp),
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = stringResource(Res.string.onboarding_profile_autoeq_btn),
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                    )
                }

                if (savedProfiles.isNotEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        savedProfiles.forEach { profile ->
                            val isActive = peqEnabled && profile.id == activeAutoEqId
                            Surface(
                                onClick = { ParametricEqManager.applyAutoEqProfile(profile) },
                                shape = RoundedCornerShape(12.dp),
                                color = if (isActive) {
                                    MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                                } else {
                                    MaterialTheme.colorScheme.surface.copy(alpha = 0.65f)
                                },
                                border = if (isActive) {
                                    BorderStroke(1.dp, MaterialTheme.colorScheme.primary)
                                } else null,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    if (isActive) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = profile.name,
                                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = profile.source,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                    IconButton(
                                        onClick = { AutoEqRepository.deleteSavedProfile(profile.id) },
                                        modifier = Modifier.size(32.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.DeleteOutline,
                                            contentDescription = stringResource(Res.string.settings_peq_autoeq_remove),
                                            tint = MaterialTheme.colorScheme.error,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))

                Text(
                    text = stringResource(Res.string.onboarding_profile_quick_presets),
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    quickPresets.forEach { (preset, labelRes) ->
                        val isSelected = activeAutoEqId.isEmpty() &&
                            ((preset == ParametricEqPreset.FLAT && (!peqEnabled || currentPreset == ParametricEqPreset.FLAT)) ||
                                (peqEnabled && currentPreset == preset))
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                if (preset == ParametricEqPreset.FLAT) {
                                    ParametricEqManager.applyPreset(ParametricEqPreset.FLAT)
                                } else {
                                    ParametricEqManager.applyPreset(preset)
                                    if (!peqEnabled) ParametricEqManager.setEnabled(true)
                                }
                            },
                            label = {
                                Text(
                                    text = stringResource(labelRes),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            },
                        )
                    }
                }
            }
        }
    }

    if (showAutoEqSearch) {
        AutoEqSearchDialog(
            savedProfiles = savedProfiles,
            activeProfileId = activeAutoEqId,
            onDismiss = { showAutoEqSearch = false },
            onProfileApplied = { showAutoEqSearch = false },
        )
    }
}
