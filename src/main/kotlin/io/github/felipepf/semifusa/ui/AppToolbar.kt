package io.github.felipepf.semifusa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Snooze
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.audio.SleepTimer
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import org.jetbrains.compose.resources.stringResource

@Composable
fun AppToolbar(
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    modifier: Modifier = Modifier.fillMaxWidth(),
    autoSize: Boolean = true,
) {
    val useSystemDecorations by Preferences.useSystemDecorations.state
    Row(
        modifier = if (autoSize) {
            modifier.heightIn(min = 64.dp).padding(8.dp)
        } else {
            modifier
        },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.End,
    ) {
        AppSettingsButton(Modifier, openSettings)
        if (!useSystemDecorations) {
            IconButton(
                onClick = closeApp,
                modifier = Modifier.background(
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    shape = CircleShape
                )
            ) {
                Icon(
                    Icons.Default.Close,
                    stringResource(Res.string.action_close_app),
                    tint = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

@Composable
fun AppSettingsButton(
    modifier: Modifier = Modifier,
    openSettings: () -> Unit,
    size: androidx.compose.ui.unit.Dp = 54.dp,
    iconSize: androidx.compose.ui.unit.Dp = 28.dp,
    containerColor: androidx.compose.ui.graphics.Color? = null,
    terminalStyle: Boolean = false,
) {
    var showMenu by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    val timerState by SleepTimer.state.collectAsState()

    if (showSleepTimerDialog) {
        SleepTimerDialog(onDismissRequest = { showSleepTimerDialog = false })
    }

    Box(modifier) {
        if (terminalStyle) {
            val interactionSource = remember { MutableInteractionSource() }
            val isPressed by interactionSource.collectIsPressedAsState()
            val pressScale by animateFloatAsState(
                targetValue = if (isPressed) 0.92f else 1f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "menuTerminalScale",
            )
            val pressOffsetPx by animateFloatAsState(
                targetValue = if (isPressed) 3f else 0f,
                animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
                label = "menuTerminalOffset",
            )
            val csColors = MaterialTheme.colorScheme
            val isLight = csColors.surface.luminance() > 0.5f
            val isHighlighted = timerState.isRunning || showMenu
            val shape = RoundedCornerShape(10.dp)

            val topBg by animateColorAsState(
                targetValue = when {
                    isHighlighted && !isLight -> csColors.primaryContainer.copy(alpha = 0.88f)
                    isHighlighted && isLight -> csColors.surface.copy(alpha = 0.95f)
                    !isLight -> csColors.surfaceContainerHigh.copy(alpha = 0.42f)
                    else -> csColors.surface.copy(alpha = 0.55f)
                },
                label = "menuTopBg",
            )
            val bottomBg by animateColorAsState(
                targetValue = when {
                    isHighlighted && !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.90f)
                    isHighlighted && isLight -> csColors.primaryContainer.copy(alpha = 0.78f)
                    !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.52f)
                    else -> csColors.surfaceVariant.copy(alpha = 0.52f)
                },
                label = "menuBottomBg",
            )
            val borderColor by animateColorAsState(
                targetValue = if (isHighlighted) {
                    csColors.primary.copy(alpha = if (isLight) 0.68f else 0.76f)
                } else {
                    csColors.onSurface.copy(alpha = if (isLight) 0.16f else 0.18f)
                },
                label = "menuBorderColor",
            )
            val iconTint by animateColorAsState(
                targetValue = when {
                    isHighlighted && isLight -> csColors.primary
                    isHighlighted -> csColors.onPrimaryContainer
                    else -> csColors.onSurface.copy(alpha = 0.78f)
                },
                label = "menuIconTint",
            )
            val topBevelColor = Color.White.copy(
                alpha = when {
                    isHighlighted && isLight -> 0.72f
                    isHighlighted -> 0.24f
                    isLight -> 0.42f
                    else -> 0.10f
                }
            )
            val elevation = when {
                isPressed -> 1.dp
                isHighlighted -> 7.dp
                else -> 2.dp
            }
            val labelText = stringResource(Res.string.action_open_menu)

            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(size)
                    .graphicsLayer {
                        scaleX = pressScale
                        scaleY = pressScale
                        translationY = pressOffsetPx
                    }
                    .shadow(
                        elevation = elevation,
                        shape = shape,
                        ambientColor = if (isHighlighted) csColors.primary.copy(alpha = 0.55f) else Color.Black.copy(alpha = 0.35f),
                        spotColor = Color.Black.copy(alpha = if (isLight) 0.28f else 0.75f),
                    )
                    .clip(shape)
                    .background(brush = Brush.verticalGradient(listOf(topBg, bottomBg)))
                    .drawWithCache {
                        val strokePx = 1.dp.toPx()
                        val inset = strokePx * 0.5f
                        val radiusPx = 10.dp.toPx()
                        onDrawWithContent {
                            drawContent()
                            drawLine(
                                color = topBevelColor,
                                start = Offset(radiusPx * 0.7f, strokePx),
                                end = Offset(this.size.width - radiusPx * 0.7f, strokePx),
                                strokeWidth = strokePx,
                            )
                            drawRoundRect(
                                color = borderColor,
                                topLeft = Offset(inset, inset),
                                size = Size(this.size.width - strokePx, this.size.height - strokePx),
                                cornerRadius = CornerRadius(radiusPx, radiusPx),
                                style = Stroke(width = strokePx),
                            )
                        }
                    }
                    .clickable(
                        interactionSource = interactionSource,
                        indication = ripple(color = csColors.primary),
                        onClickLabel = labelText,
                        onClick = { showMenu = !showMenu },
                    ),
            ) {
                Icon(
                    imageVector = if (timerState.isRunning) TerminalIcons.Hourglass else TerminalIcons.MoreVert,
                    contentDescription = labelText,
                    tint = iconTint,
                    modifier = Modifier.size(iconSize),
                )
            }
        } else {
            IconButton(
                onClick = { showMenu = !showMenu },
                modifier = Modifier
                    .size(size)
                    .background(
                        color = if (timerState.isRunning) {
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)
                        } else {
                            containerColor ?: MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
                        },
                        shape = CircleShape
                    )
            ) {
                Icon(
                    imageVector = if (timerState.isRunning) Icons.Default.HourglassTop else Icons.Default.MoreVert,
                    contentDescription = stringResource(Res.string.action_open_menu),
                    tint = if (timerState.isRunning) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
                    modifier = Modifier.size(iconSize)
                )
            }
        }

        // Active countdown pill badge on the button
        if (timerState.isRunning) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .background(MaterialTheme.colorScheme.primary, CircleShape)
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(
                    text = "${(timerState.remainingSeconds + 59) / 60}m",
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontSize = 9.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = MaterialTheme.colorScheme.onPrimary
                )
            }
        }

        if (showMenu) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { showMenu = false },
                offset = DpOffset(8.dp, 0.dp),
            ) {
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.settings), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(TerminalIcons.Settings, null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        openSettings()
                        showMenu = false
                    },
                )
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.stats_title), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(TerminalIcons.BarChart, null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        showMenu = false
                        AppState.openStats.value = true
                    },
                )
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.reload_library), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(TerminalIcons.Refresh, null, modifier = Modifier.size(20.dp)) },
                    onClick = {
                        Preferences.requestLibraryRescan()
                        showMenu = false
                    },
                )
                DropdownMenuItem(
                    text = {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            SingleLineText(
                                stringResource(Res.string.sleep_timer),
                                style = LocalTextStyle.current
                            )
                            if (timerState.isRunning) {
                                Spacer(Modifier.width(10.dp))
                                Surface(
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.primaryContainer,
                                ) {
                                    Text(
                                        text = timerState.formattedRemaining,
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = if (timerState.isRunning) TerminalIcons.Hourglass else TerminalIcons.Snooze,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp),
                            tint = if (timerState.isRunning) MaterialTheme.colorScheme.primary else LocalContentColor.current
                        )
                    },
                    onClick = {
                        showMenu = false
                        showSleepTimerDialog = true
                    },
                )
            }
        }
    }
}
