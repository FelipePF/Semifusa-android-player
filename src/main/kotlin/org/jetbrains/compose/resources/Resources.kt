package org.jetbrains.compose.resources

import android.content.res.Resources
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import io.github.felipepf.semifusa.AppContextHolder

typealias StringResource = Int
typealias PluralStringResource = Int

val LocalLocalizedResources = compositionLocalOf<Resources?> { null }

class ResourceEnvironment

fun getSystemResourceEnvironment(): ResourceEnvironment = ResourceEnvironment()

@Composable
fun stringResource(resource: StringResource): String =
    LocalLocalizedResources.current?.getString(resource)
        ?: androidx.compose.ui.res.stringResource(resource)

@Composable
fun stringResource(resource: StringResource, vararg formatArgs: Any): String =
    LocalLocalizedResources.current?.getString(resource, *formatArgs)
        ?: androidx.compose.ui.res.stringResource(resource, *formatArgs)

@Composable
fun pluralStringResource(
    resource: PluralStringResource,
    quantity: Int,
    vararg formatArgs: Any,
): String =
    LocalLocalizedResources.current?.getQuantityString(resource, quantity, *formatArgs)
        ?: androidx.compose.ui.res.pluralStringResource(resource, quantity, *formatArgs)

@Suppress("UNUSED_PARAMETER")
suspend fun getString(
    environment: ResourceEnvironment,
    resource: StringResource,
    vararg formatArgs: Any,
): String {
    val ctx = AppContextHolder.appContext
    return if (ctx != null) {
        if (formatArgs.isEmpty()) ctx.getString(resource) else ctx.getString(resource, *formatArgs)
    } else {
        formatArgs.joinToString(" ")
    }
}
