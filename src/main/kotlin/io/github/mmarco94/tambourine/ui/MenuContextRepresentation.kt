package io.github.mmarco94.tambourine.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalTextStyle
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.vector.ImageVector
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

class ContextMenuItemWithIcon(
    val icon: ImageVector,
    val labelRes: StringResource? = null,
    val labelText: String? = null,
    val onClick: () -> Unit,
) {
    constructor(icon: ImageVector, labelRes: StringResource, onClick: () -> Unit) : this(
        icon = icon,
        labelRes = labelRes,
        labelText = null,
        onClick = onClick
    )

    constructor(icon: ImageVector, labelText: String, onClick: () -> Unit) : this(
        icon = icon,
        labelRes = null,
        labelText = labelText,
        onClick = onClick
    )
}

@Composable
fun ContextMenuArea(
    items: () -> List<ContextMenuItemWithIcon>,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        content { expanded = true }
        if (expanded) {
            DropdownMenu(
                expanded = true,
                onDismissRequest = { expanded = false },
            ) {
                items().forEach { item ->
                    val title = item.labelText ?: item.labelRes?.let { stringResource(it) }.orEmpty()
                    DropdownMenuItem(
                        text = { SingleLineText(title, style = LocalTextStyle.current) },
                        leadingIcon = { Icon(item.icon, null) },
                        onClick = {
                            item.onClick()
                            expanded = false
                        },
                    )
                }
            }
        }
    }
}
