package io.github.mmarco94.tambourine.ui

import android.content.Context
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mmarco94.tambourine.audio.Position
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.playerController
import io.github.mmarco94.tambourine.utils.Preferences
import io.github.mmarco94.tambourine.utils.WidgetCoverShape
import io.github.mmarco94.tambourine.utils.WidgetTheme
import io.github.mmarco94.tambourine.widget.CompactPlayerWidgetProvider
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.io.path.extension

@Composable
fun WidgetSettingsUI(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val currentSong = player.queue?.currentSong
    val isPlaying = !player.pause

    val widgetTheme by Preferences.widgetTheme.state
    val showCover by Preferences.widgetShowCover.state
    val coverShape by Preferences.widgetCoverShape.state
    val showFormat by Preferences.widgetShowFormat.state
    val showNavButtons by Preferences.widgetShowNavButtons.state

    fun notifyWidgetUpdate(
        newTheme: WidgetTheme = widgetTheme,
        newShowCover: Boolean = showCover,
        newCoverShape: WidgetCoverShape = coverShape,
        newShowFormat: Boolean = showFormat,
        newShowNav: Boolean = showNavButtons,
    ) {
        CompactPlayerWidgetProvider.updateAllWidgets(context, currentSong, isPlaying)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        // --- 1. LIVE PREVIEW CARD ---
        WidgetLivePreviewSection(
            theme = widgetTheme,
            showCover = showCover,
            coverShape = coverShape,
            showFormat = showFormat,
            showNav = showNavButtons,
            currentSong = currentSong,
            isPlaying = isPlaying,
            onPlayPauseToggle = {
                cs.launch {
                    if (player.pause) player.play() else player.pause()
                    notifyWidgetUpdate()
                }
            },
            onPrevious = {
                cs.launch {
                    player.transformQueue { queue ->
                        queue?.previous() to Position.Beginning
                    }
                    player.play()
                    notifyWidgetUpdate()
                }
            },
            onNext = {
                cs.launch {
                    player.transformQueue { queue ->
                        queue?.next() to Position.Beginning
                    }
                    player.play()
                    notifyWidgetUpdate()
                }
            }
        )

        // --- 2. BACKGROUND THEME ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_background),
            icon = Icons.Default.Palette
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                WidgetTheme.entries.forEach { themeOption ->
                    WidgetThemeSelectionRow(
                        theme = themeOption,
                        isSelected = widgetTheme == themeOption,
                        onClick = {
                            Preferences.widgetTheme.set(themeOption)
                            notifyWidgetUpdate(newTheme = themeOption)
                        }
                    )
                }
            }
        }

        // --- 3. ALBUM COVER ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_cover),
            icon = Icons.Default.Album
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WidgetToggleRow(
                    title = stringResource(Res.string.widget_show_cover),
                    description = stringResource(Res.string.widget_show_cover_desc),
                    checked = showCover,
                    onCheckedChange = { checked ->
                        Preferences.widgetShowCover.set(checked)
                        notifyWidgetUpdate(newShowCover = checked)
                    }
                )

                AnimatedVisibility(visible = showCover) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.widget_cover_shape),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetCoverShape.entries.forEach { shapeOption ->
                                val isSelected = coverShape == shapeOption
                                val shapeLabel = when (shapeOption) {
                                    WidgetCoverShape.ROUNDED -> stringResource(Res.string.widget_cover_shape_rounded)
                                    WidgetCoverShape.CIRCLE -> stringResource(Res.string.widget_cover_shape_circle)
                                    WidgetCoverShape.SQUARE -> stringResource(Res.string.widget_cover_shape_square)
                                }
                                val shapeIcon = when (shapeOption) {
                                    WidgetCoverShape.ROUNDED -> Icons.Default.RoundedCorner
                                    WidgetCoverShape.CIRCLE -> Icons.Default.RadioButtonUnchecked
                                    WidgetCoverShape.SQUARE -> Icons.Default.CropSquare
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            Preferences.widgetCoverShape.set(shapeOption)
                                            notifyWidgetUpdate(newCoverShape = shapeOption)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = shapeIcon,
                                            contentDescription = null,
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = shapeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 4. AUDIO FORMAT & DETAILS ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_specs),
            icon = Icons.Default.GraphicEq
        ) {
            WidgetToggleRow(
                title = stringResource(Res.string.widget_show_format),
                description = stringResource(Res.string.widget_show_format_desc),
                checked = showFormat,
                onCheckedChange = { checked ->
                    Preferences.widgetShowFormat.set(checked)
                    notifyWidgetUpdate(newShowFormat = checked)
                }
            )
        }

        // --- 5. CONTROLS ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_controls),
            icon = Icons.Default.PlayCircleOutline
        ) {
            WidgetToggleRow(
                title = stringResource(Res.string.widget_show_nav),
                description = stringResource(Res.string.widget_show_nav_desc),
                checked = showNavButtons,
                onCheckedChange = { checked ->
                    Preferences.widgetShowNavButtons.set(checked)
                    notifyWidgetUpdate(newShowNav = checked)
                }
            )
        }

        // --- 6. HOME SCREEN WIDGET GUIDE TIP ---
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = stringResource(Res.string.widget_guide_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

// ---------------------------------------------------------
// LIVE PREVIEW SIMULATOR
// ---------------------------------------------------------

@Composable
private fun WidgetLivePreviewSection(
    theme: WidgetTheme,
    showCover: Boolean,
    coverShape: WidgetCoverShape,
    showFormat: Boolean,
    showNav: Boolean,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlayPauseToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = stringResource(Res.string.widget_preview_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(Res.string.widget_preview_hint),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Phone Wallpaper simulation container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF223147),
                            Color(0xFF1B2433),
                            Color(0xFF121620)
                        )
                    )
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            // Simulated Android Widget Card
            val isLight = theme == WidgetTheme.LIGHT
            val widgetBgColor = when (theme) {
                WidgetTheme.TRANSLUCENT -> Color(0xB3161618)
                WidgetTheme.AMOLED -> Color(0xFF000000)
                WidgetTheme.DARK -> Color(0xF21E1E22)
                WidgetTheme.LIGHT -> Color(0xF7FFFFFF)
                WidgetTheme.BLACK -> Color(0xFF121214)
            }
            val widgetBorderColor = when (theme) {
                WidgetTheme.TRANSLUCENT -> Color(0x26FFFFFF)
                WidgetTheme.AMOLED -> Color(0x2EFFFFFF)
                WidgetTheme.DARK -> Color(0x1AFFFFFF)
                WidgetTheme.LIGHT -> Color(0x1F000000)
                WidgetTheme.BLACK -> Color(0x26FFFFFF)
            }
            val titleColor = if (isLight) Color(0xFF1C1B1F) else Color(0xFFFFFFFF)
            val artistColor = if (isLight) Color(0x991C1B1F) else Color(0xB3FFFFFF)
            val badgeTextColor = if (isLight) Color(0xFF8F5800) else Color(0xFFFFD700)
            val badgeBgColor = if (isLight) Color(0x26E5A93C) else Color(0x33FFD700)
            val iconTint = if (isLight) Color(0xFF1C1B1F) else Color(0xFFFFFFFF)
            val playBgColor = if (isLight) Color(0x1A000000) else Color(0x26FFFFFF)

            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = widgetBgColor,
                border = BorderStroke(1.dp, widgetBorderColor),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Album Cover
                    if (showCover) {
                        val coverClipShape = when (coverShape) {
                            WidgetCoverShape.ROUNDED -> RoundedCornerShape(12.dp)
                            WidgetCoverShape.CIRCLE -> CircleShape
                            WidgetCoverShape.SQUARE -> RoundedCornerShape(0.dp)
                        }

                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(coverClipShape)
                                .background(if (isLight) Color(0x15000000) else Color(0x33FFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            val img = currentSong?.cover?.previewImage
                            if (img != null) {
                                Image(
                                    bitmap = img,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Icon(
                                    imageVector = Icons.Default.MusicNote,
                                    contentDescription = null,
                                    tint = if (isLight) Color(0x66000000) else Color(0x80FFFFFF),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))
                    }

                    // Song Info
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val titleText = currentSong?.title?.takeIf { it.isNotBlank() } ?: "Tambourine Hi-Res"
                        val artistText = currentSong?.artist?.name?.takeIf { it.isNotBlank() } ?: "Audiophile Master"

                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            color = titleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = artistText,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = artistColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (showFormat) {
                            val ext = currentSong?.file?.extension?.trim()?.uppercase()
                            val formatTag = when (ext) {
                                "FLAC" -> "FLAC"
                                "MP3" -> "MP3"
                                "WAV" -> "WAV"
                                "M4A", "AAC" -> "AAC"
                                "OGG" -> "OGG"
                                "OPUS" -> "OPUS"
                                "ALAC" -> "ALAC"
                                "AIFF" -> "AIFF"
                                else -> if (!ext.isNullOrBlank()) ext else "FLAC"
                            }

                            Spacer(Modifier.height(3.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = badgeBgColor,
                                border = BorderStroke(0.5.dp, badgeTextColor.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = formatTag,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = badgeTextColor,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    // Media Controls
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showNav) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(playBgColor)
                                .clickable { onPlayPauseToggle() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = iconTint,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        if (showNav) {
                            IconButton(
                                onClick = onNext,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = null,
                                    tint = iconTint,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------
// SECTION CARD WRAPPER
// ---------------------------------------------------------

@Composable
private fun WidgetSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

// ---------------------------------------------------------
// THEME SELECTION ROW
// ---------------------------------------------------------

@Composable
private fun WidgetThemeSelectionRow(
    theme: WidgetTheme,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    val title = when (theme) {
        WidgetTheme.TRANSLUCENT -> stringResource(Res.string.widget_theme_translucent)
        WidgetTheme.AMOLED -> stringResource(Res.string.widget_theme_amoled)
        WidgetTheme.DARK -> stringResource(Res.string.widget_theme_dark)
        WidgetTheme.LIGHT -> stringResource(Res.string.widget_theme_light)
        WidgetTheme.BLACK -> stringResource(Res.string.widget_theme_black)
    }

    val desc = when (theme) {
        WidgetTheme.TRANSLUCENT -> stringResource(Res.string.widget_theme_translucent_desc)
        WidgetTheme.AMOLED -> stringResource(Res.string.widget_theme_amoled_desc)
        WidgetTheme.DARK -> stringResource(Res.string.widget_theme_dark_desc)
        WidgetTheme.LIGHT -> stringResource(Res.string.widget_theme_light_desc)
        WidgetTheme.BLACK -> stringResource(Res.string.widget_theme_black_desc)
    }

    val previewBg = when (theme) {
        WidgetTheme.TRANSLUCENT -> Color(0xB3161618)
        WidgetTheme.AMOLED -> Color(0xFF000000)
        WidgetTheme.DARK -> Color(0xF21E1E22)
        WidgetTheme.LIGHT -> Color(0xFFF7F7F9)
        WidgetTheme.BLACK -> Color(0xFF121214)
    }

    val previewBorder = when (theme) {
        WidgetTheme.TRANSLUCENT -> Color(0x33FFFFFF)
        WidgetTheme.AMOLED -> Color(0x40FFFFFF)
        WidgetTheme.DARK -> Color(0x26FFFFFF)
        WidgetTheme.LIGHT -> Color(0x26000000)
        WidgetTheme.BLACK -> Color(0x33FFFFFF)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        },
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Theme sample swatch
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(previewBg)
                    .border(1.dp, previewBorder, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                if (theme == WidgetTheme.LIGHT) {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(Color(0xFF1C1B1F), CircleShape)
                    )
                } else {
                    Box(
                        modifier = Modifier
                            .size(12.dp)
                            .background(Color.White.copy(alpha = 0.8f), CircleShape)
                    )
                }
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            RadioButton(
                selected = isSelected,
                onClick = null
            )
        }
    }
}

// ---------------------------------------------------------
// TOGGLE SWITCH ROW
// ---------------------------------------------------------

@Composable
private fun WidgetToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
