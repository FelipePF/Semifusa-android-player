package io.github.felipepf.semifusa.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource

@Composable
fun SemifusaBottomBar(
    selectedPanel: Panel,
    selectPanel: (Panel) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    player: PlayerController,
    modifier: Modifier = Modifier,
    panels: List<Panel> = listOf(Panel.LIBRARY, Panel.PLAYER, Panel.QUEUE),
    applyNavigationBarsPadding: Boolean = true,
) {
    val useSystemDecorations by Preferences.useSystemDecorations.state
    val hideBottomNavButtons by Preferences.hideBottomNavButtons.state
    val theme by Preferences.theme.state
    val isAmoled = theme == SemifusaTheme.UserPreference.AMOLED
    val isChristmas = theme == SemifusaTheme.UserPreference.CHRISTMAS
    val isCustomImage = theme == SemifusaTheme.UserPreference.CUSTOM_IMAGE
    val customBgPath by Preferences.customBackgroundImagePath.state
    val cs = rememberCoroutineScope()

    val currentSong = player.queue?.currentSong
    val hasPlayerPanel = panels.contains(Panel.PLAYER)
    val showMiniPlayer = hasPlayerPanel && selectedPanel != Panel.PLAYER && currentSong != null

    // When bottom nav buttons are hidden, only show the compact current-track pill outside the Player
    if (hideBottomNavButtons && !showMiniPlayer) return

    val cornerRadius by animateDpAsState(
        targetValue = if (showMiniPlayer) 16.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
        label = "islandCornerRadius",
    )
    val islandShape = RoundedCornerShape(cornerRadius)

    val customWallpaperTheme = if (isCustomImage) rememberCustomWallpaperTheme(customBgPath) else null
    val effectiveColorScheme = if (isCustomImage && customWallpaperTheme != null) {
        customWallpaperTheme.colorScheme.dark
    } else {
        MaterialTheme.colorScheme
    }

    val coverColor = currentSong?.cover?.colorScheme?.auto()?.primary
        ?: currentSong?.cover?.colorPalette?.firstOrNull()
        ?: MaterialTheme.colorScheme.primary
    val borderColor by animateColorAsState(
        targetValue = when {
            isCustomImage && customWallpaperTheme != null -> customWallpaperTheme.colorScheme.dark.primary.copy(alpha = 0.26f)
            isCustomImage -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            isChristmas -> Color(0xFFF4C86A).copy(alpha = 0.30f)
            isAmoled && currentSong != null -> coverColor.copy(alpha = 0.22f)
            isAmoled -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f)
            else -> MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
        },
        label = "islandBorderColor",
    )
    val surfaceColor by animateColorAsState(
        targetValue = when {
            isCustomImage && customWallpaperTheme != null -> customWallpaperTheme.surfaceTintColor.copy(alpha = 0.88f)
            isCustomImage -> Color(0xFF1C1C1E).copy(alpha = 0.88f)
            isChristmas -> Color(0xFF0E231B).copy(alpha = 0.92f)
            isAmoled -> Color.Black.copy(alpha = 0.93f)
            else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.87f)
        },
        label = "islandSurfaceColor",
    )
    val blurredTexture = when {
        isAmoled || isChristmas -> null
        isCustomImage -> customWallpaperTheme?.blurredTexture
        else -> rememberBlurredCover(currentSong?.cover)
    }
    val blurBgAlphaState = animateFloatAsState(
        targetValue = when {
            isAmoled || isChristmas -> 0f
            isCustomImage && blurredTexture != null -> 0.42f
            !isCustomImage && currentSong?.cover != null -> 0.38f
            else -> 0f
        },
        animationSpec = tween(300),
        label = "islandBlurAlpha",
    )

    val navPanels = remember(panels) {
        buildList {
            add(Panel.HOME)
            panels.forEach { if (it != Panel.HOME) add(it) }
        }
    }

    val buttonSize = 44.dp
    val iconSize = 24.dp
    val indicatorWidthTarget = 18.dp
    val indicatorHeight = 3.dp
    val indicatorSpacing = 3.dp

    MaterialTheme(colorScheme = effectiveColorScheme) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .then(if (applyNavigationBarsPadding) Modifier.navigationBarsPadding() else Modifier)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        contentAlignment = if (applyNavigationBarsPadding) Alignment.BottomCenter else Alignment.TopCenter,
    ) {
        Surface(
            shape = islandShape,
            color = surfaceColor,
            border = BorderStroke(1.dp, borderColor),
            tonalElevation = if (isAmoled || isCustomImage) 0.dp else 2.dp,
            shadowElevation = 0.dp,
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
            ) {
                if (!isAmoled && blurredTexture != null) {
                    Image(
                        bitmap = blurredTexture,
                        contentDescription = null,
                        modifier = Modifier
                            .matchParentSize()
                            .graphicsLayer {
                                alpha = blurBgAlphaState.value
                                compositingStrategy = CompositingStrategy.ModulateAlpha
                            },
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.Low,
                    )
                }

                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    // Mini-player expandido fluidamente no topo da cápsula quando toca música fora da tela do Player
                    AnimatedVisibility(
                        visible = showMiniPlayer,
                        enter = expandVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                            expandFrom = Alignment.Bottom,
                        ) + fadeIn(animationSpec = tween(240, delayMillis = 40)),
                        exit = shrinkVertically(
                            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow),
                            shrinkTowards = Alignment.Bottom,
                        ) + fadeOut(animationSpec = tween(160)),
                    ) {
                        if (currentSong != null) {
                            Column(Modifier.fillMaxWidth()) {
                                MiniPlayerContent(
                                    song = currentSong,
                                    isPaused = player.pause,
                                    onOpenPlayer = { selectPanel(Panel.PLAYER) },
                                    onTogglePlayPause = {
                                        cs.launch {
                                            if (player.pause) player.play() else player.pause()
                                        }
                                    },
                                )
                                if (!hideBottomNavButtons) {
                                    HorizontalDivider(
                                        modifier = Modifier.padding(horizontal = 14.dp),
                                        color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f),
                                    )
                                }
                            }
                        }
                    }

                    // Barra de botões inferiores dentro da mesma cápsula flutuante
                    if (!hideBottomNavButtons) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 10.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        navPanels.forEach { panel ->
                            BottomNavButton(
                                panel = panel,
                                isSelected = panel == selectedPanel,
                                buttonSize = buttonSize,
                                iconSize = iconSize,
                                indicatorWidthTarget = indicatorWidthTarget,
                                indicatorHeight = indicatorHeight,
                                indicatorSpacing = indicatorSpacing,
                                onClick = { selectPanel(panel) },
                            )
                        }

                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center,
                        ) {
                            AppSettingsButton(
                                modifier = Modifier,
                                openSettings = openSettings,
                                size = buttonSize,
                                iconSize = iconSize,
                                containerColor = Color.Transparent,
                                terminalStyle = true,
                            )
                            Spacer(Modifier.height(indicatorSpacing + indicatorHeight))
                        }

                        if (!useSystemDecorations) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center,
                            ) {
                                IconButton(
                                    onClick = closeApp,
                                    modifier = Modifier.size(buttonSize),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Close,
                                        contentDescription = stringResource(Res.string.action_close_app),
                                        modifier = Modifier.size(iconSize),
                                        tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                                    )
                                }
                                Spacer(Modifier.height(indicatorSpacing + indicatorHeight))
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    }
}

@Composable
private fun MiniPlayerContent(
    song: Song,
    isPaused: Boolean,
    onOpenPlayer: () -> Unit,
    onTogglePlayPause: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpenPlayer)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            modifier = Modifier.weight(1f),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AlbumCover(
                cover = song.cover,
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(10.dp),
                elevation = 0.dp,
                overlay = {
                    if (song.cover == null) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = Icons.Default.MusicNote,
                                contentDescription = null,
                                modifier = Modifier.size(22.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                            )
                        }
                    }
                },
            )

            Spacer(Modifier.width(10.dp))

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.Center,
            ) {
                SingleLineText(
                    text = song.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.basicMarquee(),
                )
                Spacer(Modifier.height(2.dp))
                SingleLineText(
                    text = song.artist.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.basicMarquee(),
                )
            }
        }

        Spacer(Modifier.width(8.dp))

        IconButton(
            onClick = onTogglePlayPause,
            modifier = Modifier
                .size(40.dp)
                .background(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = CircleShape,
                ),
        ) {
            Icon(
                imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                contentDescription = stringResource(if (isPaused) Res.string.action_play else Res.string.action_pause),
                modifier = Modifier.size(22.dp),
                tint = MaterialTheme.colorScheme.onPrimaryContainer,
            )
        }
    }
}

@Composable
private fun BottomNavButton(
    panel: Panel,
    isSelected: Boolean,
    buttonSize: Dp,
    iconSize: Dp,
    indicatorWidthTarget: Dp,
    indicatorHeight: Dp,
    indicatorSpacing: Dp,
    onClick: () -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.92f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "navTerminalScale",
    )
    val pressOffsetPx by animateFloatAsState(
        targetValue = if (isPressed) 3f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "navTerminalOffset",
    )

    val csColors = MaterialTheme.colorScheme
    val isLight = csColors.surface.luminance() > 0.5f
    val shape = RoundedCornerShape(10.dp)

    val indicatorWidth by animateDpAsState(
        targetValue = if (isSelected) indicatorWidthTarget else 0.dp,
        label = "indicatorWidth",
    )
    val indicatorColor by animateColorAsState(
        targetValue = if (isSelected) csColors.primary else Color.Transparent,
        label = "indicatorColor",
    )
    val topBg by animateColorAsState(
        targetValue = when {
            isSelected && !isLight -> csColors.primaryContainer.copy(alpha = 0.88f)
            isSelected && isLight -> csColors.surface.copy(alpha = 0.95f)
            !isLight -> csColors.surfaceContainerHigh.copy(alpha = 0.42f)
            else -> csColors.surface.copy(alpha = 0.55f)
        },
        label = "navTopBg",
    )
    val bottomBg by animateColorAsState(
        targetValue = when {
            isSelected && !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.90f)
            isSelected && isLight -> csColors.primaryContainer.copy(alpha = 0.78f)
            !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.52f)
            else -> csColors.surfaceVariant.copy(alpha = 0.52f)
        },
        label = "navBottomBg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isSelected) {
            csColors.primary.copy(alpha = if (isLight) 0.68f else 0.76f)
        } else {
            csColors.onSurface.copy(alpha = if (isLight) 0.16f else 0.18f)
        },
        label = "navBorderColor",
    )
    val iconTint by animateColorAsState(
        targetValue = when {
            isSelected && isLight -> csColors.primary
            isSelected -> csColors.onPrimaryContainer
            else -> csColors.onSurface.copy(alpha = 0.78f)
        },
        label = "iconTint",
    )
    val topBevelColor = Color.White.copy(
        alpha = when {
            isSelected && isLight -> 0.72f
            isSelected -> 0.24f
            isLight -> 0.42f
            else -> 0.10f
        }
    )
    val elevation = when {
        isPressed -> 1.dp
        isSelected -> 7.dp
        else -> 2.dp
    }
    val labelText = stringResource(panel.label)
    val retroIcon = when (panel) {
        Panel.HOME -> TerminalIcons.Home
        Panel.LIBRARY -> TerminalIcons.Library
        Panel.PLAYER -> TerminalIcons.Player
        Panel.QUEUE -> TerminalIcons.Queue
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .size(buttonSize)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                    translationY = pressOffsetPx
                }
                .shadow(
                    elevation = elevation,
                    shape = shape,
                    ambientColor = if (isSelected) csColors.primary.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.35f),
                    spotColor = Color.Black.copy(alpha = if (isLight) 0.28f else 0.75f),
                )
                .clip(shape)
                .background(
                    brush = Brush.verticalGradient(listOf(topBg, bottomBg))
                )
                .drawWithCache {
                    val strokePx = 1.dp.toPx()
                    val inset = strokePx * 0.5f
                    val radiusPx = 10.dp.toPx()
                    onDrawWithContent {
                        drawContent()
                        // Subtle top bevel light
                        drawLine(
                            color = topBevelColor,
                            start = Offset(radiusPx * 0.7f, strokePx),
                            end = Offset(size.width - radiusPx * 0.7f, strokePx),
                            strokeWidth = strokePx,
                        )
                        // Clean outer terminal frame
                        drawRoundRect(
                            color = borderColor,
                            topLeft = Offset(inset, inset),
                            size = Size(size.width - strokePx, size.height - strokePx),
                            cornerRadius = CornerRadius(radiusPx, radiusPx),
                            style = Stroke(width = strokePx),
                        )
                    }
                }
                .clickable(
                    interactionSource = interactionSource,
                    indication = ripple(color = csColors.primary),
                    onClickLabel = labelText,
                    onClick = onClick,
                ),
        ) {
            Icon(
                imageVector = retroIcon,
                contentDescription = labelText,
                modifier = Modifier.size(iconSize),
                tint = iconTint,
            )
        }
        Spacer(Modifier.height(indicatorSpacing))
        Box(
            modifier = Modifier
                .width(indicatorWidthTarget)
                .height(indicatorHeight),
            contentAlignment = Alignment.Center,
        ) {
            Box(
                modifier = Modifier
                    .width(indicatorWidth)
                    .height(indicatorHeight)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(indicatorColor),
            )
        }
    }
}
