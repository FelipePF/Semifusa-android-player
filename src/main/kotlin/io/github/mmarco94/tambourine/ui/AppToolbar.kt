package io.github.mmarco94.tambourine.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.mmarco94.tambourine.AppState
import io.github.mmarco94.tambourine.audio.SleepTimer
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.utils.Preferences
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
) {
    var showMenu by remember { mutableStateOf(false) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    val timerState by SleepTimer.state.collectAsState()

    if (showSleepTimerDialog) {
        SleepTimerDialog(onDismissRequest = { showSleepTimerDialog = false })
    }

    Box(modifier) {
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
                    leadingIcon = { Icon(Icons.Default.Settings, null) },
                    onClick = {
                        openSettings()
                        showMenu = false
                    },
                )
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.audio_lab), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(Icons.Default.GraphicEq, null) },
                    onClick = {
                        showMenu = false
                        AppState.openAudioLab.value = true
                    },
                )
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.stats_title), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(Icons.Default.BarChart, null) },
                    onClick = {
                        showMenu = false
                        AppState.openStats.value = true
                    },
                )
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(Res.string.reload_library), style = LocalTextStyle.current) },
                    leadingIcon = { Icon(Icons.Default.Refresh, null) },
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
                            imageVector = if (timerState.isRunning) Icons.Default.HourglassTop else Icons.Default.Snooze,
                            contentDescription = null,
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
