package io.github.mmarco94.tambourine.ui

import androidx.compose.animation.*
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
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
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import io.github.mmarco94.tambourine.audio.PlayerController
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.utils.Preferences
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun TambourineBottomBar(
    selectedPanel: Panel,
    selectPanel: (Panel) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    player: PlayerController,
    modifier: Modifier = Modifier,
    panels: List<Panel> = listOf(Panel.LIBRARY, Panel.PLAYER, Panel.QUEUE),
) {
    val useSystemDecorations by Preferences.useSystemDecorations.state
    val theme by Preferences.theme.state
    val isAmoled = theme == TambourineTheme.UserPreference.AMOLED
    val cs = rememberCoroutineScope()

    val currentSong = player.queue?.currentSong
    val hasPlayerPanel = panels.contains(Panel.PLAYER)
    val showMiniPlayer = hasPlayerPanel && selectedPanel != Panel.PLAYER && currentSong != null

    val buttonSize = 54.dp
    val iconSize = 28.dp
    val indicatorWidthTarget = 22.dp
    val indicatorHeight = 4.dp
    val indicatorSpacing = 4.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .navigationBarsPadding(),
    ) {
        // Barra extra com mini-player que aparece suavemente na Biblioteca e Fila
        AnimatedVisibility(
            visible = showMiniPlayer,
            enter = expandVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                expandFrom = Alignment.Bottom
            ) + fadeIn(animationSpec = tween(220)),
            exit = shrinkVertically(
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                shrinkTowards = Alignment.Bottom
            ) + fadeOut(animationSpec = tween(180)),
        ) {
            if (currentSong != null) {
                val coverColor = currentSong.cover?.colorScheme?.auto()?.primary
                    ?: currentSong.cover?.colorPalette?.firstOrNull()
                    ?: MaterialTheme.colorScheme.primary
                val borderColor by animateColorAsState(
                    targetValue = if (isAmoled) coverColor.copy(alpha = 0.15f) else Color.Transparent,
                    label = "miniPlayerBorderColor"
                )

                Surface(
                    onClick = { selectPanel(Panel.PLAYER) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = if (isAmoled) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                    border = if (isAmoled) BorderStroke(1.dp, borderColor) else null,
                    tonalElevation = if (isAmoled) 0.dp else 2.dp,
                ) {
                    Box(Modifier.fillMaxWidth()) {
                        if (!isAmoled && currentSong.cover != null) {
                            Box(
                                modifier = Modifier
                                    .matchParentSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .blur(28.dp)
                            ) {
                                Image(
                                    bitmap = currentSong.cover.previewImage,
                                    contentDescription = null,
                                    modifier = Modifier.matchParentSize(),
                                    contentScale = ContentScale.Crop,
                                    alpha = 0.3f,
                                )
                            }
                        }

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                        // Colado na parte esquerda: Capa da faixa que está tocando atualmente
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            AlbumCover(
                                cover = currentSong.cover,
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(RoundedCornerShape(10.dp)),
                                shape = RoundedCornerShape(10.dp),
                                elevation = 2.dp,
                                overlay = {
                                    if (currentSong.cover == null) {
                                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                            Icon(
                                                imageVector = Icons.Default.MusicNote,
                                                contentDescription = null,
                                                modifier = Modifier.size(24.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                                            )
                                        }
                                    }
                                }
                            )

                            Spacer(Modifier.width(10.dp))

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.Center,
                            ) {
                                SingleLineText(
                                    text = currentSong.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.basicMarquee()
                                )
                                Spacer(Modifier.height(2.dp))
                                SingleLineText(
                                    text = currentSong.artist.name,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.basicMarquee()
                                )
                            }
                        }

                        Spacer(Modifier.width(8.dp))

                        // No canto direito: Botão que alterna entre play e pause da faixa
                        val isPaused = player.pause
                        IconButton(
                            onClick = {
                                cs.launch {
                                    if (isPaused) {
                                        player.play()
                                    } else {
                                        player.pause()
                                    }
                                }
                            },
                            modifier = Modifier
                                .size(42.dp)
                                .background(
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                                contentDescription = stringResource(if (isPaused) Res.string.action_play else Res.string.action_pause),
                                modifier = Modifier.size(24.dp),
                                tint = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                    }
                }
            }
        }

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            // 1. Left side: Playlist button (onde ficava o volume)
            val isPlaylistsSelected = selectedPanel == Panel.PLAYLISTS
            val playlistBgColor by animateColorAsState(
                targetValue = if (isPlaylistsSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                label = "playlistBgColor"
            )
            val playlistIconTint by animateColorAsState(
                targetValue = if (isPlaylistsSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                label = "playlistIconTint"
            )
            val playlistIndicatorWidth by animateDpAsState(
                targetValue = if (isPlaylistsSelected) indicatorWidthTarget else 0.dp,
                label = "playlistIndicatorWidth"
            )
            val playlistIndicatorColor by animateColorAsState(
                targetValue = if (isPlaylistsSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                label = "playlistIndicatorColor"
            )

            Column(
                modifier = Modifier.align(Alignment.CenterStart),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                IconButton(
                    onClick = { selectPanel(Panel.PLAYLISTS) },
                    modifier = Modifier
                        .size(buttonSize)
                        .background(color = playlistBgColor, shape = CircleShape)
                ) {
                    Icon(
                        imageVector = Panel.PLAYLISTS.icon,
                        contentDescription = stringResource(Panel.PLAYLISTS.label),
                        modifier = Modifier.size(iconSize),
                        tint = playlistIconTint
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
                            .width(playlistIndicatorWidth)
                            .height(indicatorHeight)
                            .clip(CircleShape)
                            .background(playlistIndicatorColor)
                    )
                }
            }

            // 2. Center: Library, Player, Queue (with Player dead-center)
            Row(
                modifier = Modifier.align(Alignment.Center),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val orderedPanels = listOf(Panel.LIBRARY, Panel.PLAYER, Panel.QUEUE)

                orderedPanels.forEach { panel ->
                    val isSelected = panel == selectedPanel
                    val indicatorWidth by animateDpAsState(
                        targetValue = if (isSelected) indicatorWidthTarget else 0.dp,
                        label = "indicatorWidth"
                    )
                    val indicatorColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                        label = "indicatorColor"
                    )
                    val buttonBgColor by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        label = "buttonBgColor"
                    )
                    val iconTint by animateColorAsState(
                        targetValue = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                        label = "iconTint"
                    )

                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        IconButton(
                            onClick = { selectPanel(panel) },
                            modifier = Modifier
                                .size(buttonSize)
                                .background(color = buttonBgColor, shape = CircleShape)
                        ) {
                            Icon(
                                imageVector = panel.icon,
                                contentDescription = stringResource(panel.label),
                                modifier = Modifier.size(iconSize),
                                tint = iconTint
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
                                .clip(CircleShape)
                                .background(indicatorColor)
                            )
                        }
                    }
                }
            }

            // 3. Right side: Settings (+ Close app if !useSystemDecorations)
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    AppSettingsButton(
                        modifier = Modifier,
                        size = buttonSize,
                        iconSize = iconSize,
                        openSettings = openSettings,
                    )
                    Spacer(Modifier.height(indicatorSpacing))
                    Spacer(Modifier.height(indicatorHeight))
                }

                if (!useSystemDecorations) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        IconButton(
                            onClick = closeApp,
                            modifier = Modifier
                                .size(buttonSize)
                                .background(
                                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                                    shape = CircleShape
                                )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = stringResource(Res.string.action_close_app),
                                modifier = Modifier.size(iconSize),
                                tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f)
                            )
                        }
                        Spacer(Modifier.height(indicatorSpacing))
                        Spacer(Modifier.height(indicatorHeight))
                    }
                }
            }
        }
}
}
