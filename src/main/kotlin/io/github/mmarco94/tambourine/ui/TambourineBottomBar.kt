package io.github.mmarco94.tambourine.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import io.github.mmarco94.tambourine.audio.PlayerController
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.utils.Preferences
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
    var showVolumePopup by remember { mutableStateOf(false) }
    val level = player.level
    val volumeIcon = when {
        level == 0f -> Icons.AutoMirrored.Filled.VolumeOff
        level < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }

    val buttonSize = 48.dp
    val iconSize = 24.dp
    val indicatorWidthTarget = 18.dp
    val indicatorHeight = 3.5.dp
    val indicatorSpacing = 4.dp

    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .navigationBarsPadding(),
    ) {
        // 1. Left side: Volume Button with popup
        Box(modifier = Modifier.align(Alignment.CenterStart)) {
            val volumeBgColor by animateColorAsState(
                targetValue = if (showVolumePopup) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                label = "volumeBgColor"
            )
            val volumeIconTint by animateColorAsState(
                targetValue = if (showVolumePopup) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                label = "volumeIconTint"
            )

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                IconButton(
                    onClick = { showVolumePopup = !showVolumePopup },
                    modifier = Modifier
                        .size(buttonSize)
                        .background(color = volumeBgColor, shape = CircleShape)
                ) {
                    Icon(
                        imageVector = volumeIcon,
                        contentDescription = stringResource(Res.string.settings_audio),
                        modifier = Modifier.size(iconSize),
                        tint = volumeIconTint
                    )
                }
                Spacer(Modifier.height(indicatorSpacing))
                Spacer(Modifier.height(indicatorHeight))
            }

            DropdownMenu(
                expanded = showVolumePopup,
                onDismissRequest = { showVolumePopup = false },
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = "${(level * 100).roundToInt()}%",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    VolumeSlider(player)
                }
            }
        }

        // 2. Center: Library, Player, Queue (with Player dead-center)
        Row(
            modifier = Modifier.align(Alignment.Center),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            val orderedPanels = if (panels.contains(Panel.PLAYER)) {
                listOf(Panel.LIBRARY, Panel.PLAYER, Panel.QUEUE).filter { panels.contains(it) }
            } else {
                panels
            }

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
