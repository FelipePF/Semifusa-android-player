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
    val labelRes: StringResource,
    val onClick: () -> Unit,
)

@Composable
fun ContextMenuArea(
    items: () -> List<ContextMenuItemWithIcon>,
    content: @Composable (openMenu: () -> Unit) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        content { expanded = true }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            items().forEach { item ->
                DropdownMenuItem(
                    text = { SingleLineText(stringResource(item.labelRes), style = LocalTextStyle.current) },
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
