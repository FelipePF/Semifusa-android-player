package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.InstallMobile
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.AppReleaseInfo
import io.github.felipepf.semifusa.utils.AppUpdateManager
import io.github.felipepf.semifusa.utils.UpdateDownloadState
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import kotlin.math.roundToInt

@Composable
fun AppUpdateDialog(
    release: AppReleaseInfo,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val cs = rememberCoroutineScope()
    val downloadState by AppUpdateManager.downloadState.collectAsState()

    val isUpdate = release.isUpdateAvailable
    val versionBadgeText = if (isUpdate) {
        stringResource(
            Res.string.update_version_transition,
            release.currentVersion,
            release.latestVersion,
        )
    } else {
        stringResource(Res.string.update_current_version, release.currentVersion)
    }

    val isDownloading = isUpdate && downloadState is UpdateDownloadState.Downloading
    val screenHeight = LocalConfiguration.current.screenHeightDp.dp
    val notesMaxHeight = (screenHeight * 0.50f).coerceIn(340.dp, 540.dp)

    AlertDialog(
        onDismissRequest = {
            if (!isDownloading) onDismiss()
        },
        modifier = Modifier
            .fillMaxWidth(0.92f)
            .widthIn(max = 520.dp),
        properties = DialogProperties(usePlatformDefaultWidth = false),
        icon = {
            Image(
                painter = painterResource(R.drawable.ic_app_logo),
                contentDescription = stringResource(Res.string.app_name),
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .size(52.dp)
                    .clip(RoundedCornerShape(14.dp))
            )
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = stringResource(
                        if (isUpdate) Res.string.update_notif_available_title
                        else Res.string.update_notif_up_to_date_title
                    ),
                    style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.Bold),
                )
                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Text(
                        text = versionBadgeText,
                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (release.releaseTitle.isNotBlank() &&
                    !release.releaseTitle.equals(release.tagName, ignoreCase = true) &&
                    !release.releaseTitle.equals("v${release.latestVersion}", ignoreCase = true)
                ) {
                    Text(
                        text = release.releaseTitle,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }

                Text(
                    text = stringResource(
                        if (isUpdate) Res.string.update_whats_new
                        else Res.string.update_whats_new_current
                    ),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary,
                )

                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp, max = notesMaxHeight)
                ) {
                    val notes = release.releaseNotes.ifBlank {
                        stringResource(Res.string.update_no_release_notes)
                    }
                    Text(
                        text = notes,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .verticalScroll(rememberScrollState())
                            .padding(14.dp)
                    )
                }

                if (isUpdate) {
                    when (val dl = downloadState) {
                        is UpdateDownloadState.Downloading -> {
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                val pctText = dl.progress?.let { "${(it * 100f).roundToInt()}%" } ?: ""
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = stringResource(Res.string.update_downloading),
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                    if (pctText.isNotEmpty()) {
                                        Text(
                                            text = pctText,
                                            style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                            color = MaterialTheme.colorScheme.primary,
                                        )
                                    }
                                }
                                if (dl.progress != null) {
                                    LinearProgressIndicator(
                                        progress = { dl.progress },
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                } else {
                                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                }
                            }
                        }
                        is UpdateDownloadState.NeedsInstallPermission -> {
                            Text(
                                text = stringResource(Res.string.update_install_permission_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        is UpdateDownloadState.Error -> {
                            Text(
                                text = dl.message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        else -> {}
                    }
                }

                TextButton(
                    onClick = {
                        try {
                            uriHandler.openUri(release.releaseUrl)
                        } catch (_: Exception) {
                        }
                    },
                    modifier = Modifier.align(Alignment.End)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.OpenInNew,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(stringResource(Res.string.update_action_view_github))
                }
            }
        },
        confirmButton = {
            if (isUpdate) {
                val readyApk = (downloadState as? UpdateDownloadState.ReadyToInstall)?.apkFile
                    ?: (downloadState as? UpdateDownloadState.NeedsInstallPermission)?.apkFile

                Button(
                    enabled = !isDownloading,
                    onClick = {
                        if (readyApk != null && readyApk.isFile) {
                            AppUpdateManager.launchApkInstaller(context, readyApk)
                        } else {
                            AppUpdateManager.resetDownloadError()
                            cs.launch {
                                AppUpdateManager.downloadAndInstallUpdate(context, release)
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (readyApk != null) Icons.Default.InstallMobile else Icons.Default.Download,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        stringResource(
                            if (release.apkDownloadUrl != null) Res.string.update_action_install_now
                            else Res.string.update_action_download
                        )
                    )
                }
            } else {
                Button(onClick = onDismiss) {
                    Text(stringResource(Res.string.action_close))
                }
            }
        },
        dismissButton = if (isUpdate) {
            {
                TextButton(
                    enabled = !isDownloading,
                    onClick = onDismiss
                ) {
                    Text(stringResource(Res.string.action_close))
                }
            }
        } else {
            null
        },
    )
}
