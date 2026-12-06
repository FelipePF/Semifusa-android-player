package io.github.felipepf.semifusa.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.generated.resources.Res
import io.github.felipepf.semifusa.generated.resources.action_reset
import org.jetbrains.compose.resources.stringResource

@Composable
fun BaseTag(
    active: Boolean,
    enabled: Boolean,
    content: @Composable () -> Unit,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    val bg by animateColorAsState(
        if (enabled) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0f)
        }
    )
    val contentColor by animateColorAsState(
        if (enabled) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    )
    val alpha by animateFloatAsState(if (active) 1f else INACTIVE_ALPHA)
    Card(
        modifier.alpha(alpha),
        colors = CardDefaults.cardColors(bg, contentColor),
        elevation = CardDefaults.cardElevation(0.dp)
    ) {
        Box(Modifier.clickable { onClick() }) {
            content()
        }
    }
}

@Composable
fun Tag(
    active: Boolean,
    enabled: Boolean,
    showAsSubtitle: Boolean,
    icon: ImageVector,
    description: String,
    selectedLabel: String?,
    selectedIcon: ImageVector?,
    reset: (() -> Unit)?,
    modifier: Modifier = Modifier,
    compactIconOnTop: Boolean = false,
    onClick: () -> Unit,
) {
    BaseTag(
        active = active,
        enabled = enabled,
        onClick = onClick,
        modifier = modifier.padding(1.dp),
        content = {
            Row(
                Modifier.height(IntrinsicSize.Max).heightIn(min = 48.dp).animateContentSize(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (compactIconOnTop) {
                    Column(
                        Modifier.weight(1f, fill = false).padding(horizontal = 8.dp, vertical = 5.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center,
                    ) {
                        Icon(icon, description, Modifier.size(18.dp))
                        Spacer(Modifier.height(2.dp))
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                        ) {
                            if (selectedLabel != null) {
                                SingleLineText(
                                    selectedLabel,
                                    style = MaterialTheme.typography.labelMedium,
                                    modifier = Modifier.weight(1f, fill = false),
                                )
                            }
                            if (selectedIcon != null) {
                                Icon(selectedIcon, null, Modifier.size(13.dp))
                            }
                        }
                    }
                } else {
                    Row(
                        Modifier.weight(1f, fill = false).padding(horizontal = 6.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(icon, description, Modifier.size(20.dp))
                        Spacer(Modifier.width(4.dp))
                        if (showAsSubtitle) {
                            Column {
                                SingleLineText(description, style = MaterialTheme.typography.labelLarge)
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    if (selectedLabel != null) {
                                        SingleLineText(
                                            selectedLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                    }
                                    if (selectedIcon != null) {
                                        Icon(selectedIcon, null, Modifier.size(14.dp))
                                    }
                                }
                            }
                        } else if (selectedLabel != null) {
                            SingleLineText(selectedLabel, style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                if (reset != null) {
                    IconButton({
                        reset()
                    }, Modifier.width(32.dp).fillMaxHeight()) {
                        Icon(Icons.Filled.Close, stringResource(Res.string.action_reset), Modifier.padding(4.dp))
                    }
                }
            }
        },
    )
}