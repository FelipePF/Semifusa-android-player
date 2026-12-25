package io.github.felipepf.semifusa.ui

import android.Manifest
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.AddToHomeScreen
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.felipepf.semifusa.R
import io.github.felipepf.semifusa.audio.Position
import io.github.felipepf.semifusa.audio.TrackChangeOverlay
import io.github.felipepf.semifusa.data.DailyQuotes
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.widget.CompactPlayerWidgetProvider
import io.github.felipepf.semifusa.widget.DailyQuoteWidgetProvider
import io.github.felipepf.semifusa.widget.WidgetCoverShape
import io.github.felipepf.semifusa.widget.WidgetManager
import io.github.felipepf.semifusa.widget.WidgetTheme
import kotlinx.coroutines.launch
import org.jetbrains.compose.resources.stringResource
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun WidgetSettingsUI(
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val currentSong = player.queue?.currentSong
    val isPlaying = !player.pause

    val widgetTheme by Preferences.widgetTheme.state
    val showCover by Preferences.widgetShowCover.state
    val coverShape by Preferences.widgetCoverShape.state
    val showFormat by Preferences.widgetShowFormat.state
    val showNavButtons by Preferences.widgetShowNavButtons.state
    val backgroundTrackChangePopup by Preferences.backgroundTrackChangePopup.state
    val popupOpacity by Preferences.popupOpacity.state
    val popupDurationSec by Preferences.popupDurationSec.state
    val popupTintFromCover by Preferences.popupTintFromCover.state
    val popupShowCover by Preferences.popupShowCover.state
    val popupShowAlbum by Preferences.popupShowAlbum.state
    val popupCornerRadiusDp by Preferences.popupCornerRadiusDp.state
    val popupPosition by Preferences.popupPosition.state
    val lifecycleOwner = LocalLifecycleOwner.current
    var canDrawOverlays by remember(context) {
        mutableStateOf(TrackChangeOverlay.canDrawOverlays(context))
    }
    DisposableEffect(lifecycleOwner, context) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                canDrawOverlays = TrackChangeOverlay.canDrawOverlays(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { _ -> }

    fun notifyWidgetUpdate(
        newTheme: WidgetTheme = widgetTheme,
        newShowCover: Boolean = showCover,
        newCoverShape: WidgetCoverShape = coverShape,
        newShowFormat: Boolean = showFormat,
        newShowNav: Boolean = showNavButtons,
    ) {
        CompactPlayerWidgetProvider.updateAllWidgets(context, currentSong, isPlaying)
        DailyQuoteWidgetProvider.updateAllWidgets(context)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        // --- 1. LIVE PREVIEW CARD ---
        WidgetLivePreviewSection(
            theme = widgetTheme,
            showCover = showCover,
            coverShape = coverShape,
            showFormat = showFormat,
            showNav = showNavButtons,
            currentSong = currentSong,
            isPlaying = isPlaying,
            onPlayPauseToggle = {
                cs.launch {
                    if (player.pause) player.play() else player.pause()
                }
            },
            onPrevious = {
                cs.launch {
                    player.transformQueue { queue ->
                        queue?.previous() to Position.Beginning
                    }
                    player.play()
                }
            },
            onNext = {
                cs.launch {
                    player.transformQueue { queue ->
                        queue?.next() to Position.Beginning
                    }
                    player.play()
                }
            }
        )

        // --- 1B. DAILY QUOTE WIDGET (NIAGARA LAUNCHER READY) ---
        DailyQuoteWidgetPreviewSection(
            theme = widgetTheme,
            onPinWidget = {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val provider = ComponentName(context, DailyQuoteWidgetProvider::class.java)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && appWidgetManager.isRequestPinAppWidgetSupported) {
                    appWidgetManager.requestPinAppWidget(provider, null, null)
                } else {
                    Toast.makeText(
                        context,
                        context.getString(R.string.widget_quote_pin_hint),
                        Toast.LENGTH_LONG,
                    ).show()
                }
            },
        )

        // --- 2. BACKGROUND THEME (INLINE EXPANDABLE) ---
        var widgetThemeExpanded by remember { mutableStateOf(false) }
        val themeChevronRotation by animateFloatAsState(
            targetValue = if (widgetThemeExpanded) 180f else 0f,
            animationSpec = tween(220),
            label = "widgetThemeChevron",
        )
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_background),
            icon = Icons.Default.Palette
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(
                    onClick = { widgetThemeExpanded = !widgetThemeExpanded },
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.25f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .clip(CircleShape)
                                .background(widgetTheme.previewSwatchBg)
                                .border(1.5.dp, widgetTheme.previewSwatchBorder, CircleShape)
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = stringResource(widgetTheme.titleRes),
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Text(
                                text = stringResource(widgetTheme.descRes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.KeyboardArrowDown,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .size(22.dp)
                                .graphicsLayer { rotationZ = themeChevronRotation },
                        )
                    }
                }
                AnimatedVisibility(
                    visible = widgetThemeExpanded,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut(),
                ) {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.padding(top = 4.dp),
                    ) {
                        WidgetTheme.entries.forEach { themeOption ->
                            WidgetThemeSelectionRow(
                                theme = themeOption,
                                isSelected = widgetTheme == themeOption,
                                onClick = {
                                    Preferences.widgetTheme.set(themeOption)
                                    notifyWidgetUpdate(newTheme = themeOption)
                                    widgetThemeExpanded = false
                                }
                            )
                        }
                    }
                }
            }
        }

        // --- 3. ALBUM COVER ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_cover),
            icon = Icons.Default.Album
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                WidgetToggleRow(
                    title = stringResource(Res.string.widget_show_cover),
                    description = stringResource(Res.string.widget_show_cover_desc),
                    checked = showCover,
                    onCheckedChange = { checked ->
                        Preferences.widgetShowCover.set(checked)
                        notifyWidgetUpdate(newShowCover = checked)
                    }
                )

                AnimatedVisibility(visible = showCover) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = stringResource(Res.string.widget_cover_shape),
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            WidgetCoverShape.entries.forEach { shapeOption ->
                                val isSelected = coverShape == shapeOption
                                val shapeLabel = when (shapeOption) {
                                    WidgetCoverShape.ROUNDED -> stringResource(Res.string.widget_cover_shape_rounded)
                                    WidgetCoverShape.CIRCLE -> stringResource(Res.string.widget_cover_shape_circle)
                                    WidgetCoverShape.SQUARE -> stringResource(Res.string.widget_cover_shape_square)
                                }
                                val shapeIcon = when (shapeOption) {
                                    WidgetCoverShape.ROUNDED -> Icons.Default.RoundedCorner
                                    WidgetCoverShape.CIRCLE -> Icons.Default.RadioButtonUnchecked
                                    WidgetCoverShape.SQUARE -> Icons.Default.CropSquare
                                }

                                Surface(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            Preferences.widgetCoverShape.set(shapeOption)
                                            notifyWidgetUpdate(newCoverShape = shapeOption)
                                        },
                                    shape = RoundedCornerShape(12.dp),
                                    color = if (isSelected) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                    },
                                    border = if (isSelected) {
                                        BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                    } else {
                                        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                    }
                                ) {
                                    Column(
                                        modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        verticalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = shapeIcon,
                                            contentDescription = null,
                                            tint = if (isSelected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Spacer(Modifier.height(4.dp))
                                        Text(
                                            text = shapeLabel,
                                            style = MaterialTheme.typography.labelMedium,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isSelected) {
                                                MaterialTheme.colorScheme.onPrimaryContainer
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // --- 4. AUDIO FORMAT & DETAILS ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_specs),
            icon = Icons.Default.GraphicEq
        ) {
            WidgetToggleRow(
                title = stringResource(Res.string.widget_show_format),
                description = stringResource(Res.string.widget_show_format_desc),
                checked = showFormat,
                onCheckedChange = { checked ->
                    Preferences.widgetShowFormat.set(checked)
                    notifyWidgetUpdate(newShowFormat = checked)
                }
            )
        }

        // --- 5. CONTROLS ---
        WidgetSectionCard(
            title = stringResource(Res.string.widget_section_controls),
            icon = Icons.Default.PlayCircleOutline
        ) {
            WidgetToggleRow(
                title = stringResource(Res.string.widget_show_nav),
                description = stringResource(Res.string.widget_show_nav_desc),
                checked = showNavButtons,
                onCheckedChange = { checked ->
                    Preferences.widgetShowNavButtons.set(checked)
                    notifyWidgetUpdate(newShowNav = checked)
                }
            )
        }

        // --- 5B. POP-UPS (BACKGROUND TRACK CHANGE NOTIFICATION) ---
        WidgetSectionCard(
            title = stringResource(Res.string.popup_section_title),
            icon = Icons.Default.NotificationsActive
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                WidgetToggleRow(
                    title = stringResource(Res.string.popup_track_change_title),
                    description = stringResource(Res.string.popup_track_change_desc),
                    checked = backgroundTrackChangePopup,
                    onCheckedChange = { checked ->
                        Preferences.backgroundTrackChangePopup.set(checked)
                        canDrawOverlays = TrackChangeOverlay.canDrawOverlays(context)
                        if (checked && !canDrawOverlays && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            val granted = ContextCompat.checkSelfPermission(
                                context,
                                Manifest.permission.POST_NOTIFICATIONS
                            ) == PackageManager.PERMISSION_GRANTED
                            if (!granted) {
                                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                            }
                        }
                    }
                )

                AnimatedVisibility(visible = backgroundTrackChangePopup) {
                    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        if (canDrawOverlays) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF2E7D32).copy(alpha = 0.14f))
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF4CAF50),
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = stringResource(Res.string.popup_overlay_active),
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                                    color = Color(0xFF4CAF50),
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        } else {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = stringResource(Res.string.popup_overlay_hint),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(
                                    onClick = { TrackChangeOverlay.openOverlayPermissionSettings(context) },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = stringResource(Res.string.popup_overlay_grant_button),
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
                        }

                        // Local slider states keep preview 120 FPS with 0 SharedPreferences writes per drag frame
                        var localOpacity by remember(popupOpacity) { mutableFloatStateOf(popupOpacity) }
                        var localDuration by remember(popupDurationSec) { mutableIntStateOf(popupDurationSec) }
                        var localCornerRadius by remember(popupCornerRadiusDp) { mutableIntStateOf(popupCornerRadiusDp) }

                        // Live Pop-up Preview over a subtle wallpaper-like gradient so opacity is immediately visible
                        val previewAccent = if (popupTintFromCover) MaterialTheme.colorScheme.primary else Color(0xFF90CAF9)
                        val previewBg = if (popupTintFromCover) {
                            Color(
                                red = (22f * 0.86f + previewAccent.red * 255f * 0.14f) / 255f,
                                green = (24f * 0.86f + previewAccent.green * 255f * 0.14f) / 255f,
                                blue = (30f * 0.86f + previewAccent.blue * 255f * 0.14f) / 255f,
                                alpha = localOpacity,
                            )
                        } else {
                            Color(0xFF16181E).copy(alpha = localOpacity)
                        }
                        val previewBorder = (if (popupTintFromCover) previewAccent else Color.White)
                            .copy(alpha = (0.37f * localOpacity).coerceIn(0.12f, 0.48f))
                        val previewTitle = currentSong?.title ?: "Time (2023 Remaster)"
                        val previewArtist = currentSong?.artist?.name?.trim().orEmpty().ifEmpty { "Pink Floyd" }
                        val previewAlbum = currentSong?.album?.title?.trim().orEmpty().ifEmpty { "The Dark Side of the Moon" }
                        val previewSubtitle = if (popupShowAlbum && previewAlbum.isNotEmpty()) {
                            "$previewArtist • $previewAlbum"
                        } else {
                            previewArtist
                        }
                        val previewCoverCorner = (localCornerRadius * 0.6f).coerceIn(4f, 16f).dp
                        val schemePrimary = MaterialTheme.colorScheme.primary
                        val schemeTertiary = MaterialTheme.colorScheme.tertiary
                        val schemeSurfaceVar = MaterialTheme.colorScheme.surfaceVariant
                        val previewBackdropBrush = remember(schemePrimary, schemeTertiary, schemeSurfaceVar) {
                            Brush.linearGradient(
                                listOf(
                                    schemePrimary.copy(alpha = 0.28f),
                                    schemeTertiary.copy(alpha = 0.22f),
                                    schemeSurfaceVar.copy(alpha = 0.7f),
                                )
                            )
                        }

                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(16.dp))
                                .background(previewBackdropBrush)
                                .padding(horizontal = 12.dp, vertical = 14.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Surface(
                                shape = RoundedCornerShape(localCornerRadius.dp),
                                color = previewBg,
                                border = BorderStroke(1.dp, previewBorder),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(start = 14.dp, top = 10.dp, end = 10.dp, bottom = 10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = stringResource(Res.string.popup_track_change_now_playing).uppercase(),
                                            style = MaterialTheme.typography.labelSmall.copy(
                                                fontWeight = FontWeight.Bold,
                                                letterSpacing = 0.8.sp,
                                                fontSize = 10.sp
                                            ),
                                            color = previewAccent,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = previewTitle,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                            color = Color(0xFFF5F6FA),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = previewSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = Color(0xFFB8BECA),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    if (popupShowCover) {
                                        val coverImg = currentSong?.cover?.previewImage
                                        if (coverImg != null) {
                                            Image(
                                                bitmap = coverImg,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(previewCoverCorner))
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(48.dp)
                                                    .clip(RoundedCornerShape(previewCoverCorner))
                                                    .background(previewAccent.copy(alpha = 0.25f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.MusicNote,
                                                    contentDescription = null,
                                                    tint = previewAccent,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }

                        if (canDrawOverlays) {
                            FilledTonalButton(
                                onClick = { TrackChangeOverlay.showTestPreview(context, currentSong) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Visibility,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = stringResource(Res.string.popup_test_button),
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        // Background Opacity Slider (40% - 100%)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(Res.string.popup_opacity),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${(localOpacity * 100f).roundToInt()}%",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = localOpacity,
                                onValueChange = { localOpacity = it },
                                onValueChangeFinished = { Preferences.popupOpacity.set(localOpacity) },
                                valueRange = 0.40f..1.0f,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Display Duration Slider (2s - 10s)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(Res.string.popup_duration),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${localDuration}s",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = localDuration.toFloat(),
                                onValueChange = { localDuration = it.roundToInt() },
                                onValueChangeFinished = { Preferences.popupDurationSec.set(localDuration) },
                                valueRange = 2f..10f,
                                steps = 7,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Corner Radius Slider (8dp - 28dp)
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = stringResource(Res.string.popup_corner_radius),
                                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = "${localCornerRadius}dp",
                                    style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Slider(
                                value = localCornerRadius.toFloat(),
                                onValueChange = { localCornerRadius = it.roundToInt() },
                                onValueChangeFinished = { Preferences.popupCornerRadiusDp.set(localCornerRadius) },
                                valueRange = 8f..28f,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }

                        // Screen Position Selector (Top / Bottom)
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = stringResource(Res.string.popup_position),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Medium),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf(
                                    0 to Pair(Res.string.popup_position_top, Icons.Default.VerticalAlignTop),
                                    1 to Pair(Res.string.popup_position_bottom, Icons.Default.VerticalAlignBottom),
                                ).forEach { (posId, meta) ->
                                    val (labelRes, posIcon) = meta
                                    val isSelected = popupPosition == posId
                                    Surface(
                                        modifier = Modifier
                                            .weight(1f)
                                            .clickable { Preferences.popupPosition.set(posId) },
                                        shape = RoundedCornerShape(12.dp),
                                        color = if (isSelected) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                        },
                                        border = if (isSelected) {
                                            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
                                        } else {
                                            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 8.dp),
                                            horizontalArrangement = Arrangement.Center,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Icon(
                                                imageVector = posIcon,
                                                contentDescription = null,
                                                tint = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Spacer(Modifier.width(6.dp))
                                            Text(
                                                text = stringResource(labelRes),
                                                style = MaterialTheme.typography.labelMedium,
                                                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

                        // Toggles: Cover Tint, Show Cover, Show Album
                        WidgetToggleRow(
                            title = stringResource(Res.string.popup_tint_from_cover),
                            description = stringResource(Res.string.popup_tint_from_cover_desc),
                            checked = popupTintFromCover,
                            onCheckedChange = { Preferences.popupTintFromCover.set(it) }
                        )

                        WidgetToggleRow(
                            title = stringResource(Res.string.popup_show_cover),
                            description = stringResource(Res.string.popup_show_cover_desc),
                            checked = popupShowCover,
                            onCheckedChange = { Preferences.popupShowCover.set(it) }
                        )

                        WidgetToggleRow(
                            title = stringResource(Res.string.popup_show_album),
                            description = stringResource(Res.string.popup_show_album_desc),
                            checked = popupShowAlbum,
                            onCheckedChange = { Preferences.popupShowAlbum.set(it) }
                        )
                    }
                }
            }
        }

        // --- 6. HOME SCREEN WIDGET GUIDE TIP ---
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.4f),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondaryContainer)
        ) {
            Row(
                modifier = Modifier.padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .background(
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.2f),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.TouchApp,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = stringResource(Res.string.widget_guide_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    lineHeight = 18.sp
                )
            }
        }

        Spacer(Modifier.height(40.dp))
    }
}

// ---------------------------------------------------------
// LIVE PREVIEW SIMULATOR (Bit-scrubbed & unified with WidgetTheme)
// ---------------------------------------------------------

@Composable
private fun WidgetLivePreviewSection(
    theme: WidgetTheme,
    showCover: Boolean,
    coverShape: WidgetCoverShape,
    showFormat: Boolean,
    showNav: Boolean,
    currentSong: Song?,
    isPlaying: Boolean,
    onPlayPauseToggle: () -> Unit,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        // Title on top, Subtitle neatly underneath (prevents collisions/wrapping on all screens)
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 2.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = stringResource(Res.string.widget_preview_title),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = stringResource(Res.string.widget_preview_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Phone Wallpaper simulation container
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        colors = listOf(
                            Color(0xFF223147),
                            Color(0xFF1B2433),
                            Color(0xFF121620)
                        )
                    )
                )
                .padding(16.dp),
            contentAlignment = Alignment.Center
        ) {
            // Simulated Android Widget Card using single-source-of-truth properties from theme
            Surface(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(20.dp),
                color = theme.composeBgColor,
                border = BorderStroke(1.dp, theme.composeBorderColor),
                shadowElevation = 6.dp
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Album Cover
                    if (showCover) {
                        val coverClipShape = when (coverShape) {
                            WidgetCoverShape.ROUNDED -> RoundedCornerShape(12.dp)
                            WidgetCoverShape.CIRCLE -> CircleShape
                            WidgetCoverShape.SQUARE -> RoundedCornerShape(0.dp)
                        }

                        Box(
                            modifier = Modifier
                                .size(54.dp)
                                .clip(coverClipShape)
                                .background(if (theme.isLight) Color(0x15000000) else Color(0x33FFFFFF)),
                            contentAlignment = Alignment.Center
                        ) {
                            val img = currentSong?.cover?.previewImage
                            if (img != null) {
                                Image(
                                    bitmap = img,
                                    contentDescription = null,
                                    modifier = Modifier.fillMaxSize()
                                )
                            } else {
                                Image(
                                    painter = painterResource(R.drawable.ic_app_logo),
                                    contentDescription = stringResource(Res.string.app_name),
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }

                        Spacer(Modifier.width(12.dp))
                    }

                    // Song Info
                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .padding(end = 6.dp),
                        verticalArrangement = Arrangement.Center
                    ) {
                        val titleText = currentSong?.title?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.app_name)
                        val artistText = currentSong?.artist?.name?.takeIf { it.isNotBlank() } ?: stringResource(Res.string.empty_queue)

                        Text(
                            text = titleText,
                            style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold, fontSize = 14.sp),
                            color = theme.composeTitleColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        Text(
                            text = artistText,
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = theme.composeArtistColor,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )

                        if (showFormat) {
                            val formatTag = WidgetManager.resolveFormatBadge(currentSong)

                            Spacer(Modifier.height(3.dp))
                            Surface(
                                shape = RoundedCornerShape(4.dp),
                                color = theme.composeBadgeBgColor,
                                border = BorderStroke(0.5.dp, theme.composeBadgeTextColor.copy(alpha = 0.5f))
                            ) {
                                Text(
                                    text = formatTag,
                                    style = MaterialTheme.typography.labelSmall.copy(
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    ),
                                    color = theme.composeBadgeTextColor,
                                    modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                        }
                    }

                    // Media Controls
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        if (showNav) {
                            IconButton(
                                onClick = onPrevious,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipPrevious,
                                    contentDescription = null,
                                    tint = theme.composeIconColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .size(42.dp)
                                .clip(CircleShape)
                                .background(theme.composePlayBgColor)
                                .clickable { onPlayPauseToggle() },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = theme.composeIconColor,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        if (showNav) {
                            IconButton(
                                onClick = onNext,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SkipNext,
                                    contentDescription = null,
                                    tint = theme.composeIconColor,
                                    modifier = Modifier.size(22.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------
// SECTION CARD WRAPPER
// ---------------------------------------------------------

@Composable
private fun WidgetSectionCard(
    title: String,
    icon: ImageVector,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
        )
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp)
                )
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
            content()
        }
    }
}

// ---------------------------------------------------------
// THEME SELECTION ROW (Bit-scrubbed: directly reads previewSwatchBg and Border)
// ---------------------------------------------------------

@Composable
private fun WidgetThemeSelectionRow(
    theme: WidgetTheme,
    isSelected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() },
        shape = RoundedCornerShape(12.dp),
        color = if (isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f)
        } else {
            MaterialTheme.colorScheme.surface.copy(alpha = 0.5f)
        },
        border = if (isSelected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
        }
    ) {
        Row(
            modifier = Modifier.padding(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Theme sample swatch
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(theme.previewSwatchBg)
                    .border(1.dp, theme.previewSwatchBorder, RoundedCornerShape(8.dp)),
                contentAlignment = Alignment.Center
            ) {
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .background(theme.composeIconColor.copy(alpha = 0.8f), CircleShape)
                )
            }

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = stringResource(theme.titleRes),
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = stringResource(theme.descRes),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            RadioButton(
                selected = isSelected,
                onClick = null
            )
        }
    }
}

// ---------------------------------------------------------
// TOGGLE SWITCH ROW
// ---------------------------------------------------------

@Composable
private fun WidgetToggleRow(
    title: String,
    description: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
private fun DailyQuoteWidgetPreviewSection(
    theme: WidgetTheme,
    onPinWidget: () -> Unit,
) {
    val quote = remember { DailyQuotes.quoteOfTheDay() }
    val quoteText = quote.localizedText(Locale.getDefault())
    val authorColor = if (theme.isLight) Color(0xFF925400) else theme.composeBadgeTextColor

    WidgetSectionCard(
        title = stringResource(Res.string.widget_quote_section_title),
        icon = Icons.Default.FormatQuote,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(
                text = stringResource(Res.string.widget_quote_section_desc),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Live Niagara-style compact widget preview
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(Color(0xFF1E2638), Color(0xFF2B1D3B), Color(0xFF172B36))
                        )
                    )
                    .padding(14.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(theme.composeBgColor)
                        .border(1.dp, theme.composeBorderColor, RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(IntrinsicSize.Min),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .fillMaxHeight()
                                .clip(CircleShape)
                                .background(authorColor)
                        )
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Text(
                                text = "“$quoteText”",
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontStyle = FontStyle.Italic,
                                    fontSize = 12.5.sp,
                                ),
                                color = theme.composeTitleColor,
                                maxLines = 3,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "— ${quote.author}",
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = authorColor,
                                textAlign = TextAlign.End,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                }
            }

            FilledTonalButton(
                onClick = onPinWidget,
                shape = CircleShape,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.AddToHomeScreen,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text(stringResource(Res.string.widget_quote_pin_button))
            }
        }
    }
}
