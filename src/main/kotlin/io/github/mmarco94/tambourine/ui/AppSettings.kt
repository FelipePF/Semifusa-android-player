package io.github.mmarco94.tambourine.ui

import android.net.Uri
import android.os.Environment
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.documentfile.provider.DocumentFile
import io.github.mmarco94.tambourine.data.LibraryCache
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.utils.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.io.File
import java.nio.file.Path
import java.text.NumberFormat
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AppSettingsWindow(close: () -> Unit) {
    val fontScale by Preferences.fontScale.state
    val scanDeviceMusic by Preferences.scanDeviceMusic.state
    val context = LocalContext.current
    val cs = rememberCoroutineScope()

    val folderPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree()
    ) { treeUri: Uri? ->
        if (treeUri != null) {
            cs.launch(Dispatchers.IO) {
                val resolvedPath = resolveTreeUriToPath(treeUri)
                if (resolvedPath != null) {
                    LibraryCache.invalidate()
                    Preferences.libraryFolder.set(resolvedPath)
                } else {
                    // Copy files from SAF DocumentTree into app imported music folder so standard file APIs can read them
                    val docTree = DocumentFile.fromTreeUri(context, treeUri)
                    if (docTree != null) {
                        val importDir = File(context.filesDir, "imported_music/${docTree.name ?: "folder"}")
                        importDir.mkdirs()
                        copyDocumentTree(context, docTree, importDir)
                        LibraryCache.invalidate()
                        Preferences.libraryFolder.set(importDir.toPath())
                    }
                }
            }
        }
    }

    val audioFilesPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> ->
        if (uris.isNotEmpty()) {
            cs.launch(Dispatchers.IO) {
                val importDir = File(context.filesDir, "imported_music/picked")
                importDir.mkdirs()
                val newPaths = mutableSetOf<Path>()
                for (uri in uris) {
                    val doc = DocumentFile.fromSingleUri(context, uri)
                    val fileName = doc?.name ?: "track_${uri.hashCode()}.mp3"
                    val target = File(importDir, fileName)
                    try {
                        context.contentResolver.openInputStream(uri)?.use { input ->
                            target.outputStream().use { output ->
                                input.copyTo(output)
                            }
                        }
                        newPaths.add(target.toPath())
                    } catch (_: Exception) {
                    }
                }
                if (newPaths.isNotEmpty()) {
                    LibraryCache.invalidate()
                    Preferences.extraPaths.set(Preferences.extraPaths.get() + newPaths)
                    Preferences.requestLibraryRescan()
                }
            }
        }
    }

    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false),
    ) {
        Scaffold(
            topBar = {
                TopAppBar(
                    title = { Text(stringResource(Res.string.settings)) },
                    navigationIcon = {
                        IconButton(onClick = close) {
                            Icon(Icons.AutoMirrored.Default.ArrowBack, contentDescription = stringResource(Res.string.action_close))
                        }
                    }
                )
            }
        ) { innerPadding ->
            Surface(
                Modifier.fillMaxSize().padding(innerPadding),
                color = MaterialTheme.colorScheme.background
            ) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    PreferenceItem(
                        title = stringResource(Res.string.scan_device_music),
                        value = stringResource(if (scanDeviceMusic) Res.string.yes else Res.string.no),
                        modifier = Modifier.clickable {
                            Preferences.scanDeviceMusic.set(!scanDeviceMusic)
                            Preferences.requestLibraryRescan()
                        },
                        leadingContent = { Icon(Icons.Default.LibraryMusic, contentDescription = null) },
                        tailingContent = {
                            Switch(
                                checked = scanDeviceMusic,
                                onCheckedChange = {
                                    Preferences.scanDeviceMusic.set(it)
                                    Preferences.requestLibraryRescan()
                                }
                            )
                        }
                    )

                    val libraryFolder by Preferences.libraryFolder.state
                    PreferenceItem(
                        title = stringResource(Res.string.music_library_folder),
                        value = libraryFolder.toString(),
                        modifier = Modifier.clickable { folderPickerLauncher.launch(null) },
                        leadingContent = { Icon(Icons.Default.FolderOpen, contentDescription = null) },
                    )

                    PreferenceItem(
                        title = stringResource(Res.string.open_audio_files),
                        value = stringResource(Res.string.action_choose_library),
                        modifier = Modifier.clickable { audioFilesPickerLauncher.launch(arrayOf("audio/*")) },
                        leadingContent = { Icon(Icons.Default.AudioFile, contentDescription = null) },
                    )

                    ThemeSetting()

                    PreferenceItem(
                        title = stringResource(Res.string.font_size),
                        value = NumberFormat.getPercentInstance().format(fontScale),
                        leadingContent = { Icon(Icons.Default.ZoomIn, contentDescription = null) },
                    ) {
                        Slider(
                            fontScale,
                            {
                                val rounded = (it * 10).roundToInt() / 10f
                                Preferences.fontScale.set(rounded)
                            },
                            steps = 14,
                            valueRange = 0.5f..2f,
                            colors = SliderDefaults.colors(
                                thumbColor = LocalContentColor.current,
                                activeTrackColor = LocalContentColor.current,
                                inactiveTickColor = LocalContentColor.current,
                            ),
                        )
                    }
                }
            }
        }
    }
}

private fun resolveTreeUriToPath(treeUri: Uri): Path? {
    return try {
        val docId = DocumentsContract.getTreeDocumentId(treeUri)
        val split = docId.split(":")
        if (split.size >= 2) {
            val type = split[0]
            val relPath = split[1]
            if ("primary".equals(type, ignoreCase = true)) {
                val base = Environment.getExternalStorageDirectory()
                File(base, relPath).toPath()
            } else {
                File("/storage/$type/$relPath").takeIf { it.exists() }?.toPath()
            }
        } else null
    } catch (_: Exception) {
        null
    }
}

private fun copyDocumentTree(context: android.content.Context, dir: DocumentFile, targetDir: File) {
    targetDir.mkdirs()
    for (file in dir.listFiles()) {
        if (file.isDirectory) {
            copyDocumentTree(context, file, File(targetDir, file.name ?: "dir"))
        } else {
            val name = file.name ?: continue
            val dest = File(targetDir, name)
            try {
                context.contentResolver.openInputStream(file.uri)?.use { input ->
                    dest.outputStream().use { output ->
                        input.copyTo(output)
                    }
                }
            } catch (_: Exception) {
            }
        }
    }
}

@Composable
private fun ThemeSetting() {
    val theme by Preferences.theme.state
    var open by remember { mutableStateOf(false) }

    PreferenceItem(
        title = stringResource(Res.string.theme),
        value = stringResource(theme.nameRes),
        modifier = Modifier.clickable { open = true },
        leadingContent = { Icon(Icons.Default.DarkMode, contentDescription = null) },
        tailingContent = {
            DropdownMenu(
                expanded = open,
                onDismissRequest = { open = false },
                content = {
                    for (t in TambourineTheme.UserPreference.entries) {
                        DropdownMenuItem(
                            text = { Text(stringResource(t.nameRes)) },
                            onClick = {
                                Preferences.theme.set(t)
                                open = false
                            },
                        )
                    }
                }
            )
        }
    )
}

@Composable
private fun PreferenceItem(
    title: String,
    value: String,
    modifier: Modifier = Modifier,
    leadingContent: @Composable () -> Unit = {},
    tailingContent: @Composable () -> Unit = {},
    content: @Composable () -> Unit = {},
) {
    Column(modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
        Row(
            modifier = Modifier.heightIn(min = 56.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            leadingContent()
            Column(Modifier.weight(1f)) {
                Scaled {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(value, style = MaterialTheme.typography.bodyMedium)
                }
            }
            tailingContent()
        }
        content()
    }
}
