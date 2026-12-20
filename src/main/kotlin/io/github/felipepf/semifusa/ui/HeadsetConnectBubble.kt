package io.github.felipepf.semifusa.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Battery0Bar
import androidx.compose.material.icons.filled.Battery2Bar
import androidx.compose.material.icons.filled.Battery4Bar
import androidx.compose.material.icons.filled.Battery6Bar
import androidx.compose.material.icons.filled.BatteryFull
import androidx.compose.material.icons.filled.BluetoothAudio
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.audio.AudioOutputInfo
import io.github.felipepf.semifusa.audio.AudioOutputMonitor
import io.github.felipepf.semifusa.audio.HeadsetConnectionEvent
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.stringResource

/**
 * Floating Dynamic-Island-style top bubble displayed when Bluetooth, USB-C DAC,
 * or 3.5mm wired headphones connect. Shows the exact same device specs as the
 * "In-Ear & TWS" settings tab, plus Bluetooth battery level (total and/or L/R/Case).
 */
@Composable
fun HeadsetConnectBubbleHost(
    modifier: Modifier = Modifier,
) {
    val bubbleEnabled by Preferences.headsetConnectBubbleEnabled.state
    var visible by remember { mutableStateOf(false) }
    var showToken by remember { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        AudioOutputMonitor.connectionEvents.collect { event ->
            when (event) {
                is HeadsetConnectionEvent.Connected -> {
                    if (Preferences.headsetConnectBubbleEnabled.get()) {
                        showToken++
                        visible = true
                    }
                }
                is HeadsetConnectionEvent.Disconnected -> {
                    visible = false
                }
            }
        }
    }

    LaunchedEffect(bubbleEnabled) {
        if (!bubbleEnabled) {
            visible = false
        }
    }

    LaunchedEffect(visible, showToken) {
        if (visible) {
            delay(4800L)
            visible = false
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .displayCutoutPadding()
            .padding(top = 10.dp, start = 14.dp, end = 14.dp),
        contentAlignment = Alignment.TopCenter,
    ) {
        AnimatedVisibility(
            visible = visible,
            enter = slideInVertically(
                initialOffsetY = { -it - 40 },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
            ) + fadeIn() + scaleIn(initialScale = 0.92f),
            exit = slideOutVertically(
                targetOffsetY = { -it - 40 },
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioNoBouncy,
                    stiffness = Spring.StiffnessMedium,
                ),
            ) + fadeOut() + scaleOut(targetScale = 0.92f),
        ) {
            val currentOutput by AudioOutputMonitor.currentOutput.collectAsState()
            if (currentOutput.isHeadphonesOrTws) {
                HeadsetConnectBubbleCard(
                    info = currentOutput,
                    onDismiss = { visible = false },
                )
            }
        }
    }
}

@Composable
private fun HeadsetConnectBubbleCard(
    info: AudioOutputInfo,
    onDismiss: () -> Unit,
) {
    val nameRes = info.deviceNameRes
    val connRes = info.connectionTypeRes
    val codecRes = info.codecRes

    val displayName = when {
        info.deviceName.isNotBlank() -> info.deviceName
        nameRes != null -> stringResource(nameRes)
        else -> stringResource(Res.string.device_wired_headphones)
    }
    val displayConn = if (connRes != null) stringResource(connRes) else info.connectionType
    val displayCodec = if (codecRes != null) stringResource(codecRes) else info.codec
    val displaySpecs = stringResource(
        Res.string.audio_specs_format,
        "${info.sampleRateHz / 1000.0}",
        info.bitDepth,
    )

    val deviceIcon = when {
        info.isBluetooth -> Icons.Default.BluetoothAudio
        info.isUsb -> Icons.Default.Usb
        else -> Icons.Default.Headphones
    }

    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
        shadowElevation = 14.dp,
        tonalElevation = 6.dp,
        modifier = Modifier
            .widthIn(max = 420.dp)
            .fillMaxWidth()
            .pointerInput(Unit) {
                var totalDragY = 0f
                detectVerticalDragGestures(
                    onDragStart = { totalDragY = 0f },
                    onVerticalDrag = { _, dragAmount ->
                        totalDragY += dragAmount
                        if (totalDragY < -28f) {
                            onDismiss()
                        }
                    },
                )
            }
            .clickable(onClick = onDismiss),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // Header: Icon + Device Name / Connection + HI-RES badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = deviceIcon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayName,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = displayConn,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                if (info.isHiRes) {
                    val isLightSurface = MaterialTheme.colorScheme.surface.luminance() > 0.5f
                    val hiResBg = if (isLightSurface) Color(0xFFFFF2D6) else Color(0xFFD4AF37).copy(alpha = 0.18f)
                    val hiResBorder = if (isLightSurface) Color(0xFFB45309).copy(alpha = 0.65f) else Color(0xFFD4AF37).copy(alpha = 0.6f)
                    val hiResText = if (isLightSurface) Color(0xFF925400) else Color(0xFFFFD700)
                    Surface(
                        color = hiResBg,
                        shape = RoundedCornerShape(8.dp),
                        border = BorderStroke(1.dp, hiResBorder),
                        shadowElevation = if (isLightSurface) 1.dp else 0.dp,
                    ) {
                        Text(
                            text = "HI-RES",
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Black),
                            color = hiResText,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        )
                    }
                }
            }

            // Specs Row (identical data to In-Ear & TWS settings card)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .padding(horizontal = 12.dp, vertical = 7.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = stringResource(Res.string.settings_in_ear_active_codec),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = displayCodec,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Bold),
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = stringResource(Res.string.settings_in_ear_specs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                    )
                    Text(
                        text = displaySpecs,
                        style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                    )
                }
            }

            // Bluetooth Battery Row (total and/or individual Left / Right / Case)
            if (info.isBluetooth && info.hasAnyBattery) {
                HeadsetBatteryBadgesRow(
                    info = info,
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
fun HeadsetBatteryBadgesRow(
    info: AudioOutputInfo,
    modifier: Modifier = Modifier,
) {
    if (!info.isBluetooth || !info.hasAnyBattery) return

    val primaryLevel = info.batteryLevel ?: info.leftBattery ?: info.rightBattery ?: info.caseBattery ?: 100
    val batteryColor = batteryLevelColor(primaryLevel)

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = batteryLevelIcon(primaryLevel),
            contentDescription = stringResource(Res.string.headset_battery_label),
            tint = batteryColor,
            modifier = Modifier.size(18.dp),
        )

        if (info.hasIndividualBattery) {
            Row(
                modifier = Modifier.weight(1f),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                info.leftBattery?.let { left ->
                    BatteryMiniChip(
                        text = stringResource(Res.string.headset_battery_left, left),
                        color = batteryLevelColor(left),
                    )
                }
                info.rightBattery?.let { right ->
                    BatteryMiniChip(
                        text = stringResource(Res.string.headset_battery_right, right),
                        color = batteryLevelColor(right),
                    )
                }
                info.caseBattery?.let { caseLvl ->
                    BatteryMiniChip(
                        text = stringResource(Res.string.headset_battery_case, caseLvl),
                        color = batteryLevelColor(caseLvl),
                    )
                }
            }
            info.batteryLevel?.let { total ->
                Text(
                    text = "$total%",
                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                    color = batteryLevelColor(total),
                )
            }
        } else {
            val total = info.batteryLevel ?: info.caseBattery ?: return
            val totalColor = batteryLevelColor(total)
            Text(
                text = stringResource(Res.string.headset_battery_label),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            LinearProgressIndicator(
                progress = { (total / 100f).coerceIn(0f, 1f) },
                modifier = Modifier
                    .weight(1f)
                    .height(6.dp)
                    .clip(CircleShape),
                color = totalColor,
                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f),
            )
            Text(
                text = "$total%",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                color = totalColor,
            )
        }
    }
}

@Composable
private fun BatteryMiniChip(
    text: String,
    color: Color,
) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = color.copy(alpha = 0.14f),
        border = BorderStroke(0.8.dp, color.copy(alpha = 0.4f)),
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
            color = color,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

private fun batteryLevelColor(percent: Int): Color {
    return when {
        percent >= 50 -> Color(0xFF00E676)
        percent >= 20 -> Color(0xFFFFB74D)
        else -> Color(0xFFFF5252)
    }
}

private fun batteryLevelIcon(percent: Int): ImageVector {
    return when {
        percent >= 90 -> Icons.Default.BatteryFull
        percent >= 65 -> Icons.Default.Battery6Bar
        percent >= 40 -> Icons.Default.Battery4Bar
        percent >= 15 -> Icons.Default.Battery2Bar
        else -> Icons.Default.Battery0Bar
    }
}
