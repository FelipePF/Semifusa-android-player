package io.github.felipepf.semifusa.ui

import android.content.ContentUris
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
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
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChanged
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import io.github.felipepf.semifusa.AppContextHolder
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.AudioLabManager
import io.github.felipepf.semifusa.audio.AudioOutputMonitor
import io.github.felipepf.semifusa.audio.DolbyAtmosDetector
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.audio.Position
import io.github.felipepf.semifusa.audio.SongDecoder
import io.github.felipepf.semifusa.audio.SpatialAudioMode
import io.github.felipepf.semifusa.audio.SystemSpatialStatus
import io.github.felipepf.semifusa.data.Lyrics
import io.github.felipepf.semifusa.data.LyricsProvider
import io.github.felipepf.semifusa.data.OnlineLyricsCandidate
import io.github.felipepf.semifusa.data.OnlineLyricsRepository
import io.github.felipepf.semifusa.data.RepeatMode
import io.github.felipepf.semifusa.data.ResolvedSongLyrics
import io.github.felipepf.semifusa.data.Song
import io.github.felipepf.semifusa.data.SongKey
import io.github.felipepf.semifusa.data.SongQueue
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.utils.*
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jetbrains.compose.resources.stringResource
import java.util.concurrent.ConcurrentHashMap
import kotlin.io.path.exists
import kotlin.io.path.extension
import kotlin.math.ceil
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.time.Clock
import kotlin.time.Duration.Companion.ZERO
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.DurationUnit

private val TOP_SPACER_HEIGHT_EXPANSION = 540.dp..700.dp
private val BOTTOM_SPACER_HEIGHT_EXPANSION = 700.dp..960.dp
private val ALBUM_COVER_HEIGHT_COLLAPSE = 960.dp..1920.dp
private val ALBUM_COVER_MIN_TOTAL_HEIGHT = 420.dp

@Composable
fun PlayerUI(
    showToolbar: Boolean,
    showLyrics: Boolean,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    setShowLyrics: (Boolean) -> Unit,
    large: Boolean = false,
    isLandscape: Boolean = false,
    selectedPanel: Panel? = null,
    selectPanel: ((Panel) -> Unit)? = null,
    onOpenAlbum: ((io.github.felipepf.semifusa.data.Album) -> Unit)? = null,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val queue = player.queue
    val song = queue?.currentSong
    val albumCoverStyle by Preferences.albumCoverStyle.state
    val isFullCover = albumCoverStyle == AlbumCoverStyle.FULL
    val hideBottomNavButtons by Preferences.hideBottomNavButtons.state
    val onlineLyricsEnabled by Preferences.onlineLyricsEnabled.state
    val lyricsFocusMode by Preferences.lyricsFocusMode.state
    val coverMusicReaction by Preferences.coverMusicReaction.state
    val lyricsRepoVersion by OnlineLyricsRepository.version.collectAsState()
    val shouldMoveControlsToBottom = selectedPanel != null && selectPanel != null
    val showBottomBarInPlayer = shouldMoveControlsToBottom && large && !isLandscape
    val isUiActive = LocalUiActive.current
    val isFocusLyricsActive = showLyrics && lyricsFocusMode
    val isCoverReactionActive = isUiActive && coverMusicReaction && song != null && !player.pause && !isFocusLyricsActive

    DisposableEffect(isCoverReactionActive) {
        AudioLabManager.setCoverReactionActive(isCoverReactionActive)
        onDispose {
            AudioLabManager.setCoverReactionActive(false)
        }
    }
    val rawFocusProgress by animateFloatAsState(
        targetValue = if (isFocusLyricsActive) 1f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
        label = "lyricsFocusProgress",
    )
    val focusProgress = rawFocusProgress.coerceIn(0f, 1f)

    var showLyricsSearchDialog by remember { mutableStateOf(false) }

    var resolvedLyrics by remember(song?.uniqueKey) {
        mutableStateOf(song?.let { OnlineLyricsRepository.peekCached(it) })
    }
    var isFetchingLyrics by remember(song?.uniqueKey) { mutableStateOf(false) }

    LaunchedEffect(song?.uniqueKey, showLyrics, onlineLyricsEnabled, lyricsRepoVersion) {
        if (song == null) {
            resolvedLyrics = null
            isFetchingLyrics = false
            return@LaunchedEffect
        }
        val allowFetch = onlineLyricsEnabled && showLyrics
        val peeked = OnlineLyricsRepository.peekCached(song)
        resolvedLyrics = peeked
        val needsResolve = when {
            peeked.lyrics == null -> showLyrics
            peeked.lyrics !is Lyrics.Synchronized && !peeked.isFromOnlineCache && allowFetch -> true
            else -> false
        }
        if (needsResolve) {
            isFetchingLyrics = peeked.lyrics == null && allowFetch
            try {
                resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = allowFetch)
            } finally {
                isFetchingLyrics = false
            }
        } else {
            isFetchingLyrics = false
        }
    }

    if (song != null && showLyricsSearchDialog) {
        OnlineLyricsSearchDialog(
            song = song,
            hasCustomLink = resolvedLyrics?.isFromOnlineCache == true,
            currentProvider = resolvedLyrics?.provider,
            isCurrentSynced = resolvedLyrics?.lyrics is Lyrics.Synchronized,
            onDismiss = { showLyricsSearchDialog = false },
            onLinked = { linked ->
                resolvedLyrics = linked
                showLyricsSearchDialog = false
            },
            onCleared = {
                cs.launch {
                    OnlineLyricsRepository.clearLink(song)
                    resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = false)
                    showLyricsSearchDialog = false
                }
            },
        )
    }

    BoxWithConstraints {
        val totalHeight = this@BoxWithConstraints.maxHeight
        val totalWidth = this@BoxWithConstraints.maxWidth
        if (song == null) {
            Column(
                Modifier.windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top)
                )
            ) {
                if (showToolbar) {
                    AppToolbar(openSettings = openSettings, closeApp = closeApp)
                }
                BigMessage(
                    Modifier.fillMaxSize(),
                    Icons.Filled.PlayCircleFilled,
                    stringResource(Res.string.help_play_a_song_title),
                    stringResource(Res.string.help_play_a_song_message),
                )
            }
        } else {
            Column(
                if (isFullCover) Modifier.fillMaxSize() else Modifier.fillMaxSize().windowInsetsPadding(
                    WindowInsets.statusBars
                        .union(WindowInsets.displayCutout)
                        .only(WindowInsetsSides.Top)
                ),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Top,
            ) {
                if (!isFullCover && hideBottomNavButtons) {
                    Spacer(Modifier.height(lerp(24.dp, 0.dp, focusProgress)))
                }
                if (totalHeight > ALBUM_COVER_MIN_TOTAL_HEIGHT) {
                    val statusBarTop = if (isFullCover) {
                        WindowInsets.statusBars
                            .union(WindowInsets.displayCutout)
                            .only(WindowInsetsSides.Top)
                            .asPaddingValues()
                            .calculateTopPadding()
                    } else 0.dp
                    val maxCoverHeight = (totalHeight - 315.dp).coerceAtLeast(170.dp)
                    val normalCoverSize = totalWidth.coerceAtMost(maxCoverHeight)
                    val miniCoverSize = 64.dp
                    val miniHeaderHeight = statusBarTop + miniCoverSize + 16.dp
                    val headerBoxHeight = lerp(normalCoverSize, miniHeaderHeight, focusProgress)

                    val normalW = if (isFullCover) totalWidth else normalCoverSize.coerceAtMost(totalWidth - 32.dp)
                    val normalH = normalCoverSize
                    val currentCoverW = lerp(normalW, miniCoverSize, focusProgress)
                    val currentCoverH = lerp(normalH, miniCoverSize, focusProgress)
                    val currentX = lerp((totalWidth - normalW) / 2, totalWidth - 16.dp - miniCoverSize, focusProgress)
                    val currentY = lerp(0.dp, statusBarTop + 8.dp, focusProgress)
                    val cornerRadius = lerp(if (isFullCover) 0.dp else 16.dp, 12.dp, focusProgress).coerceAtLeast(0.dp)
                    // Avoid rebuilding HWUI spot-shadow mesh on every spring frame during Focus Lyrics transition
                    val elevation = when {
                        focusProgress in 0.01f..0.99f -> 0.dp
                        isFullCover && focusProgress < 0.01f -> 0.dp
                        focusProgress >= 0.99f -> 8.dp
                        else -> 16.dp
                    }

                    Box(Modifier.fillMaxWidth().height(headerBoxHeight)) {
                        val compactInfoAlpha = ((focusProgress - 0.25f) / 0.75f).coerceIn(0f, 1f)
                        if (compactInfoAlpha > 0f) {
                            Column(
                                modifier = Modifier
                                    .padding(top = statusBarTop + 8.dp, start = 16.dp, end = miniCoverSize + 28.dp)
                                    .height(miniCoverSize)
                                    .fillMaxWidth()
                                    .graphicsLayer { alpha = compactInfoAlpha },
                                verticalArrangement = Arrangement.Center,
                            ) {
                                key(song.uniqueKey) {
                                    Text(
                                        text = song.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        maxLines = 1,
                                        modifier = Modifier
                                            .then(
                                                if (onOpenAlbum != null) {
                                                    Modifier.clickable { onOpenAlbum(song.album) }
                                                } else Modifier
                                            )
                                            .basicMarquee(),
                                    )
                                }
                                Spacer(Modifier.height(2.dp))
                                SingleLineText(
                                    text = "${song.album.artist.name} • ${song.album.title}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }

                        Box(
                            modifier = Modifier
                                .offset(x = currentX, y = currentY)
                                .size(width = currentCoverW, height = currentCoverH),
                        ) {
                            CoverOrLyrics(
                                modifier = Modifier.fillMaxSize(),
                                song = song,
                                shape = RoundedCornerShape(cornerRadius),
                                elevation = elevation,
                                isFull = isFullCover && focusProgress < 0.01f,
                                musicReactionActive = isCoverReactionActive,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(lerp(if (large) 12.dp else 16.dp, 4.dp, focusProgress)))
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp)
                        .then(if (shouldMoveControlsToBottom) Modifier.weight(1f) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    AnimatedVisibility(
                        visible = !isFocusLyricsActive,
                        enter = fadeIn() + expandVertically(),
                        exit = fadeOut() + shrinkVertically(),
                    ) {
                        Column(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            key(song.uniqueKey) {
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.titleLarge,
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier
                                        .then(
                                            if (onOpenAlbum != null) {
                                                Modifier.clickable { onOpenAlbum(song.album) }
                                            } else Modifier
                                        )
                                        .basicMarquee()
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            SingleLineText(song.album.title, style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(2.dp))
                            SingleLineText(song.album.artist.name, style = MaterialTheme.typography.titleMedium)
                            if (song.date != null) {
                                Spacer(Modifier.height(2.dp))
                                SingleLineText(song.date.toString(), style = MaterialTheme.typography.titleSmall)
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }

                    PlayerLyricsToggleBar(
                        showLyrics = showLyrics,
                        onToggleLyrics = { setShowLyrics(!showLyrics) },
                        isSynced = resolvedLyrics?.lyrics is Lyrics.Synchronized,
                        offsetMs = resolvedLyrics?.offsetMs ?: 0,
                        onAdjustOffset = { deltaMs ->
                            val newOffset = (resolvedLyrics?.offsetMs ?: 0) + deltaMs
                            cs.launch {
                                OnlineLyricsRepository.updateOffset(song, newOffset)
                                resolvedLyrics = OnlineLyricsRepository.peekCached(song)
                            }
                        },
                        onOpenSearch = { showLyricsSearchDialog = true },
                    )

                    Spacer(Modifier.height(8.dp))

                    Box(
                        modifier = if (shouldMoveControlsToBottom) {
                            Modifier.weight(1f).fillMaxWidth()
                        } else {
                            Modifier.fillMaxWidth()
                        },
                        contentAlignment = Alignment.Center,
                    ) {
                        Crossfade(targetState = showLyrics, label = "playerControlsOrLyrics") { lyricsVisible ->
                            if (lyricsVisible) {
                                PlayerLyricsPanel(
                                    modifier = if (shouldMoveControlsToBottom) {
                                        Modifier.fillMaxSize()
                                    } else {
                                        Modifier.fillMaxWidth().height(if (isFocusLyricsActive) 340.dp else 230.dp)
                                    },
                                    song = song,
                                    player = player,
                                    resolved = resolvedLyrics,
                                    isLoading = isFetchingLyrics,
                                    focusMode = isFocusLyricsActive,
                                    onSearchManual = { showLyricsSearchDialog = true },
                                )
                            } else {
                                Column(
                                    modifier = if (shouldMoveControlsToBottom) Modifier.fillMaxSize() else Modifier.fillMaxWidth(),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                ) {
                                    Column(Modifier.widthIn(max = 480.dp)) {
                                        Seeker(Modifier, player, song)
                                        Spacer(Modifier.height(8.dp))
                                        SeekerTime(Modifier, player, song)
                                    }

                                    if (!shouldMoveControlsToBottom) {
                                        Spacer(Modifier.height(24.dp))
                                        PlaybackControlsRow(
                                            cs = cs,
                                            player = player,
                                            queue = queue,
                                            largeControls = false,
                                            totalWidth = totalWidth,
                                        )
                                        Spacer(Modifier.height(24.dp))
                                        VolumeSlider(player)
                                    } else {
                                        Spacer(Modifier.weight(1f))
                                        PlaybackControlsRow(
                                            cs = cs,
                                            player = player,
                                            queue = queue,
                                            largeControls = true,
                                            totalWidth = totalWidth,
                                        )
                                        Spacer(Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (shouldMoveControlsToBottom && large && !isLandscape && !(hideBottomNavButtons && isFocusLyricsActive)) {
                        Spacer(Modifier.height(if (hideBottomNavButtons) 16.dp else 60.dp))
                    }
                }

                if (!shouldMoveControlsToBottom) {
                    Spacer(Modifier.height(24.dp))
                    val bottomSpacerWeight = BOTTOM_SPACER_HEIGHT_EXPANSION.percent(totalHeight)
                    if (bottomSpacerWeight > 0) {
                        Spacer(Modifier.weight(bottomSpacerWeight))
                    }
                }
            }

            if (false && showBottomBarInPlayer) {
                SemifusaBottomBar(
                    selectedPanel = selectedPanel!!,
                    selectPanel = selectPanel!!,
                    openSettings = openSettings,
                    closeApp = closeApp,
                    player = player,
                    modifier = Modifier.align(Alignment.BottomCenter),
                    panels = listOf(Panel.LIBRARY, Panel.QUEUE),
                )
            }

            if (showToolbar && !shouldMoveControlsToBottom) {
                AppToolbar(
                    openSettings = openSettings,
                    closeApp = closeApp,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .windowInsetsPadding(
                            WindowInsets.statusBars
                                .union(WindowInsets.displayCutout)
                                .only(WindowInsetsSides.Top)
                        )
                )
            }
        }
    }
}

@Composable
private fun PlaybackControlsRow(
    cs: CoroutineScope,
    player: PlayerController,
    queue: SongQueue,
    largeControls: Boolean = false,
    totalWidth: Dp = 400.dp,
) {
    val isCompact = totalWidth < 380.dp
    // Slightly larger (+4dp) floating terminal-style transport buttons
    val playPauseSize = if (largeControls) (if (isCompact) 66.dp else 72.dp) else 58.dp
    val playPauseIconSize = if (largeControls) (if (isCompact) 36.dp else 40.dp) else 32.dp
    val skipSize = if (largeControls) (if (isCompact) 52.dp else 56.dp) else 48.dp
    val skipIconSize = if (largeControls) (if (isCompact) 26.dp else 28.dp) else 24.dp
    val modeSize = if (largeControls) (if (isCompact) 42.dp else 46.dp) else 42.dp
    val modeIconSize = if (largeControls) (if (isCompact) 28.dp else 32.dp) else 26.dp
    val outerSpacing = if (largeControls) (if (isCompact) 10.dp else 14.dp) else 14.dp
    val innerSpacing = if (largeControls) (if (isCompact) 10.dp else 14.dp) else 10.dp

    Row(verticalAlignment = Alignment.CenterVertically) {
        ShuffleIcon(
            cs = cs,
            queue = queue,
            size = modeSize,
            iconModifier = Modifier.size(modeIconSize),
        )
        Spacer(Modifier.width(outerSpacing))
        TerminalTransportButton(
            cs = cs,
            icon = TerminalIcons.SkipPrevious,
            label = stringResource(Res.string.action_go_to_previous_song),
            size = skipSize,
            iconSize = skipIconSize,
            isPrimary = false,
        ) {
            player.transformQueue { queue ->
                queue?.previous() to Position.Beginning
            }
            player.play()
        }
        Spacer(Modifier.width(innerSpacing))
        TerminalTransportButton(
            cs = cs,
            icon = if (player.pause) TerminalIcons.Play else TerminalIcons.Pause,
            label = stringResource(if (player.pause) Res.string.action_play else Res.string.action_pause),
            size = playPauseSize,
            iconSize = playPauseIconSize,
            isPrimary = true,
        ) {
            if (player.pause) {
                player.play()
            } else {
                player.pause()
            }
        }
        Spacer(Modifier.width(innerSpacing))
        TerminalTransportButton(
            cs = cs,
            icon = TerminalIcons.SkipNext,
            label = stringResource(Res.string.action_go_to_next_song),
            size = skipSize,
            iconSize = skipIconSize,
            isPrimary = false,
        ) {
            player.transformQueue { queue ->
                queue?.next() to Position.Beginning
            }
            player.play()
        }
        Spacer(Modifier.width(outerSpacing))
        RepeatIcon(
            cs = cs,
            queue = queue,
            size = modeSize,
            iconModifier = Modifier.size(modeIconSize),
        )
    }
}

@Composable
private fun TerminalTransportButton(
    cs: CoroutineScope,
    icon: ImageVector,
    label: String,
    size: Dp,
    iconSize: Dp,
    isPrimary: Boolean,
    onClick: suspend CoroutineScope.() -> Unit,
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed) 0.93f else 1f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "terminalBtnScale",
    )
    val pressOffsetPx by animateFloatAsState(
        targetValue = if (isPressed) 5f else 0f,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "terminalBtnOffset",
    )

    val csColors = MaterialTheme.colorScheme
    val isLight = csColors.surface.luminance() > 0.5f
    val shape = RoundedCornerShape(if (isPrimary) 12.dp else 10.dp)

    val topBg = when {
        isPrimary && !isLight -> csColors.primaryContainer.copy(alpha = 0.88f)
        isPrimary && isLight -> csColors.surface.copy(alpha = 0.94f)
        !isLight -> csColors.surfaceContainerHigh.copy(alpha = 0.78f)
        else -> csColors.surface.copy(alpha = 0.86f)
    }
    val bottomBg = when {
        isPrimary && !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.92f)
        isPrimary && isLight -> csColors.primaryContainer.copy(alpha = 0.82f)
        !isLight -> csColors.surfaceContainerLowest.copy(alpha = 0.84f)
        else -> csColors.surfaceVariant.copy(alpha = 0.82f)
    }
    val borderColor = if (isPrimary) {
        csColors.primary.copy(alpha = if (isLight) 0.65f else 0.72f)
    } else {
        csColors.onSurface.copy(alpha = if (isLight) 0.28f else 0.30f)
    }
    val topBevelColor = Color.White.copy(alpha = if (isLight) 0.70f else 0.24f)
    val shadowAmbient = if (isPrimary) csColors.primary else Color.Black
    val contentTint = if (isPrimary) {
        if (isLight) csColors.primary else csColors.onPrimaryContainer
    } else {
        csColors.onSurface
    }
    val elevation = if (isPressed) {
        if (isPrimary) 4.dp else 2.dp
    } else {
        if (isPrimary) 14.dp else 9.dp
    }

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
                ambientColor = shadowAmbient.copy(alpha = 0.65f),
                spotColor = Color.Black.copy(alpha = if (isLight) 0.38f else 0.85f),
            )
            .clip(shape)
            .background(
                brush = Brush.verticalGradient(
                    colors = listOf(topBg, bottomBg),
                )
            )
            .drawWithCache {
                val strokePx = 1.dp.toPx()
                val inset = strokePx * 0.5f
                val cornerRadiusPx = (if (isPrimary) 12.dp else 10.dp).toPx()
                onDrawWithContent {
                    drawContent()
                    // Subtle top light bevel so keycap feels physically elevated over the blur
                    drawLine(
                        color = topBevelColor,
                        start = Offset(cornerRadiusPx * 0.7f, strokePx),
                        end = Offset(this.size.width - cornerRadiusPx * 0.7f, strokePx),
                        strokeWidth = strokePx,
                    )
                    // Crisp terminal outer frame
                    drawRoundRect(
                        color = borderColor,
                        topLeft = Offset(inset, inset),
                        size = Size(this.size.width - strokePx, this.size.height - strokePx),
                        cornerRadius = CornerRadius(cornerRadiusPx, cornerRadiusPx),
                        style = Stroke(width = strokePx),
                    )
                }
            }
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = csColors.primary),
                onClickLabel = label,
            ) {
                cs.launch { onClick() }
            },
    ) {
        Icon(
            imageVector = icon,
            contentDescription = label,
            tint = contentTint,
            modifier = Modifier.size(iconSize),
        )
    }
}

@Composable
private fun PlayerLyricsToggleBar(
    showLyrics: Boolean,
    onToggleLyrics: () -> Unit,
    isSynced: Boolean,
    offsetMs: Int,
    onAdjustOffset: (Int) -> Unit,
    onOpenSearch: () -> Unit,
) {
    val theme by Preferences.theme.state
    val isAmoled = theme == SemifusaTheme.UserPreference.AMOLED
    val pillShape = RoundedCornerShape(10.dp)
    val idleBg = if (isAmoled) Color.Black else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)
    val idleBorder = if (isAmoled) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
    val activeBg = if (isAmoled) Color.Black else MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.85f)
    val activeContentColor = if (isAmoled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onPrimaryContainer
    val activeBorder = MaterialTheme.colorScheme.primary.copy(alpha = if (isAmoled) 0.72f else 0.4f)

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            onClick = onToggleLyrics,
            shape = pillShape,
            color = if (showLyrics) activeBg else idleBg,
            contentColor = if (showLyrics) activeContentColor else MaterialTheme.colorScheme.onSurface,
            border = BorderStroke(1.dp, if (showLyrics) activeBorder else idleBorder),
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = TerminalIcons.Lyrics,
                    contentDescription = stringResource(
                        if (showLyrics) Res.string.action_hide_lyrics else Res.string.action_show_lyrics
                    ),
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(Res.string.lyrics_button),
                    style = MaterialTheme.typography.labelLarge,
                )
            }
        }

        val lyricsFocusMode by Preferences.lyricsFocusMode.state
        if (!(showLyrics && lyricsFocusMode)) {
            Surface(
                onClick = { io.github.felipepf.semifusa.AppState.openAudioLab.value = true },
                shape = pillShape,
                color = idleBg,
                contentColor = MaterialTheme.colorScheme.onSurface,
                border = BorderStroke(1.dp, idleBorder),
            ) {
                Row(
                    modifier = Modifier.padding(
                        horizontal = if (showLyrics) 10.dp else 14.dp,
                        vertical = 6.dp,
                    ),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(
                        imageVector = TerminalIcons.AudioLab,
                        contentDescription = stringResource(Res.string.audio_lab),
                        modifier = Modifier.size(16.dp),
                    )
                    if (!showLyrics) {
                        Text(
                            text = stringResource(Res.string.audio_lab),
                            style = MaterialTheme.typography.labelLarge,
                        )
                    }
                }
            }
        }

        if (showLyrics) {
            if (isSynced) {
                Surface(
                    shape = pillShape,
                    color = idleBg,
                    border = BorderStroke(1.dp, idleBorder),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "-0.5s",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .clickable { onAdjustOffset(-500) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                        Text(
                            text = if (offsetMs == 0) {
                                stringResource(Res.string.lyrics_sync_offset)
                            } else {
                                val tenths = offsetMs / 100
                                val sign = if (tenths >= 0) "+" else "-"
                                val absT = kotlin.math.abs(tenths)
                                "$sign${absT / 10}.${absT % 10}s"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Text(
                            text = "+0.5s",
                            style = MaterialTheme.typography.labelSmall,
                            modifier = Modifier
                                .clickable { onAdjustOffset(500) }
                                .padding(horizontal = 6.dp, vertical = 4.dp),
                        )
                    }
                }
            }

            Surface(
                onClick = onOpenSearch,
                shape = pillShape,
                color = idleBg,
                border = BorderStroke(1.dp, idleBorder),
            ) {
                Box(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = TerminalIcons.Search,
                        contentDescription = stringResource(Res.string.lyrics_search_manual),
                        modifier = Modifier.size(16.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun lyricsProviderDisplayName(provider: LyricsProvider): String {
    return when (provider) {
        LyricsProvider.EMBEDDED -> stringResource(Res.string.lyrics_provider_embedded)
        LyricsProvider.LOCAL_LRC -> stringResource(Res.string.lyrics_provider_local_lrc)
        else -> provider.displayName
    }
}

@Composable
private fun PlayerLyricsPanel(
    modifier: Modifier,
    song: Song,
    player: PlayerController,
    resolved: ResolvedSongLyrics?,
    isLoading: Boolean,
    focusMode: Boolean = false,
    onSearchManual: () -> Unit,
) {
    val cs = rememberCoroutineScope()
    val lyrics = resolved?.lyrics
    val provider = resolved?.provider
    Box(
        modifier = modifier,
        contentAlignment = Alignment.Center,
    ) {
        when {
            isLoading && lyrics == null -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                    Text(
                        text = stringResource(Res.string.lyrics_loading),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            lyrics != null -> {
                Column(
                    modifier = Modifier.fillMaxSize(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Box(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        contentAlignment = Alignment.Center,
                    ) {
                        LyricsComposable(
                            lyrics = lyrics,
                            getPosition = { transform ->
                                var pos by remember(lyrics) {
                                    mutableStateOf(transform(player.position(Clock.System.now())))
                                }
                                player.ObservePosition(enabled = LocalUiActive.current) {
                                    if (player.queue?.currentSongKey == song.uniqueKey) {
                                        pos = transform(it)
                                    }
                                }
                                pos
                            },
                            setPosition = { position ->
                                cs.launch {
                                    player.transformQueue { q ->
                                        if (q?.currentSongKey == song.uniqueKey) {
                                            q to Position.Specific(position)
                                        } else {
                                            q to Position.Current
                                        }
                                    }
                                }
                            },
                            focusMode = focusMode,
                        )
                    }
                    if (!focusMode && provider != null) {
                        val providerLabel = lyricsProviderDisplayName(provider)
                        val modeLabel = stringResource(
                            if (lyrics is Lyrics.Synchronized) Res.string.lyrics_synced_badge
                            else Res.string.lyrics_plain_badge
                        )
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                            modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                        ) {
                            Text(
                                text = "${stringResource(Res.string.lyrics_source_label, providerLabel)} • $modeLabel",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp),
                            )
                        }
                    }
                }
            }

            else -> {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Lyrics,
                        contentDescription = null,
                        modifier = Modifier.size(32.dp),
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
                    )
                    Text(
                        text = stringResource(Res.string.lyrics_not_found),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                    FilledTonalButton(onClick = onSearchManual) {
                        Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text(stringResource(Res.string.lyrics_search_manual))
                    }
                }
            }
        }
    }
}

@Composable
private fun OnlineLyricsSearchDialog(
    song: Song,
    hasCustomLink: Boolean,
    currentProvider: LyricsProvider?,
    isCurrentSynced: Boolean,
    onDismiss: () -> Unit,
    onLinked: (ResolvedSongLyrics) -> Unit,
    onCleared: () -> Unit,
) {
    val cs = rememberCoroutineScope()
    var query by remember(song.uniqueKey) { mutableStateOf("${song.artist.name} ${song.title}") }
    var results by remember { mutableStateOf<List<OnlineLyricsCandidate>>(emptyList()) }
    var searching by remember { mutableStateOf(true) }

    fun triggerSearch() {
        cs.launch {
            searching = true
            try {
                results = OnlineLyricsRepository.searchOnline(query)
            } finally {
                searching = false
            }
        }
    }

    LaunchedEffect(song.uniqueKey) {
        triggerSearch()
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(Res.string.lyrics_search_dialog_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth().heightIn(max = 380.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (currentProvider != null) {
                    val providerLabel = lyricsProviderDisplayName(currentProvider)
                    val modeLabel = stringResource(
                        if (isCurrentSynced) Res.string.lyrics_synced_badge else Res.string.lyrics_plain_badge
                    )
                    Surface(
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                    ) {
                        Text(
                            text = "${stringResource(Res.string.lyrics_source_label, providerLabel)} • $modeLabel",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        )
                    }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = { Text(stringResource(Res.string.lyrics_search_hint)) },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { triggerSearch() }),
                    trailingIcon = {
                        IconButton(onClick = { triggerSearch() }) {
                            Icon(Icons.Default.Search, contentDescription = stringResource(Res.string.action_search))
                        }
                    },
                    modifier = Modifier.fillMaxWidth(),
                )

                if (searching) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(120.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator()
                    }
                } else if (results.isEmpty()) {
                    Box(
                        modifier = Modifier.fillMaxWidth().height(80.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = stringResource(Res.string.lyrics_not_found),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        items(results, key = { it.uniqueKey }) { candidate ->
                            Surface(
                                onClick = {
                                    cs.launch {
                                        val linked = OnlineLyricsRepository.linkCandidate(song, candidate)
                                        onLinked(linked)
                                    }
                                },
                                shape = MaterialTheme.shapes.medium,
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                            ) {
                                Column(
                                    modifier = Modifier.fillMaxWidth().padding(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = candidate.trackName,
                                            style = MaterialTheme.typography.titleSmall,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Surface(
                                                shape = CircleShape,
                                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.75f),
                                                border = BorderStroke(
                                                    1.dp,
                                                    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                                ),
                                            ) {
                                                Text(
                                                    text = lyricsProviderDisplayName(candidate.provider),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
                                                )
                                            }
                                            Surface(
                                                shape = CircleShape,
                                                color = if (candidate.isSynced) {
                                                    MaterialTheme.colorScheme.primaryContainer
                                                } else {
                                                    MaterialTheme.colorScheme.secondaryContainer
                                                },
                                            ) {
                                                Text(
                                                    text = stringResource(
                                                        if (candidate.isSynced) Res.string.lyrics_synced_badge else Res.string.lyrics_plain_badge
                                                    ),
                                                    style = MaterialTheme.typography.labelSmall,
                                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                    }
                                    val sub = buildString {
                                        append(candidate.artistName)
                                        if (candidate.albumName.isNotBlank()) {
                                            append(" • ").append(candidate.albumName)
                                        }
                                        if (candidate.durationSec > 0) {
                                            append(" • ").append(formatSeconds(candidate.durationSec.toLong()))
                                        }
                                        if (candidate.provider == LyricsProvider.LRCLIB && candidate.id > 0L) {
                                            append(" • ID ").append(candidate.id)
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        dismissButton = {
            if (hasCustomLink) {
                TextButton(onClick = onCleared) {
                    Text(stringResource(Res.string.lyrics_unlink))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(Res.string.action_close))
            }
        },
    )
}

@Composable
private fun CoverOrLyrics(
    modifier: Modifier,
    song: Song,
    shape: androidx.compose.ui.graphics.Shape = MaterialTheme.shapes.large,
    elevation: Dp = 16.dp,
    isFull: Boolean = false,
    musicReactionActive: Boolean = false,
) {
    var activeWeight by remember { mutableFloatStateOf(0f) }
    var smoothEnergy by remember { mutableFloatStateOf(0f) }
    var phase by remember { mutableFloatStateOf(0f) }

    LaunchedEffect(musicReactionActive) {
        if (!musicReactionActive && activeWeight <= 0.001f) {
            activeWeight = 0f
            smoothEnergy = 0f
            return@LaunchedEffect
        }
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameNanos ->
                val dt = if (lastFrameNanos == 0L) 0.016f else ((frameNanos - lastFrameNanos) / 1_000_000_000f).coerceIn(0f, 0.05f)
                lastFrameNanos = frameNanos
                val targetWeight = if (musicReactionActive) 1f else 0f
                activeWeight += (targetWeight - activeWeight) * (dt * 4.5f).coerceIn(0f, 1f)
                if (musicReactionActive) {
                    phase += dt
                    val targetEnergy = AudioLabManager.coverBassEnergy
                    val smoothing = if (targetEnergy > smoothEnergy) 0.35f else 0.14f
                    smoothEnergy += (targetEnergy - smoothEnergy) * smoothing
                } else {
                    smoothEnergy *= 0.88f
                }
            }
            if (!musicReactionActive && activeWeight < 0.002f && smoothEnergy < 0.002f) {
                activeWeight = 0f
                smoothEnergy = 0f
                break
            }
        }
    }

    Box(
        modifier = modifier,
        contentAlignment = if (isFull) Alignment.BottomCenter else Alignment.Center
    ) {
        AlbumContainer(
            modifier = Modifier.fillMaxSize(),
            shape = shape,
            elevation = elevation,
            aspectRatio = null,
        ) {
            FadeIn(
                targetState = song.cover to song,
                contentKey = { (cover, _) -> cover },
                duration = 300.milliseconds,
                modulateAlpha = true,
            ) { (cover, song) ->
                val hasActiveWeight by remember { derivedStateOf { activeWeight > 0.001f } }
                val renderGlowLayer = musicReactionActive || hasActiveWeight
                Box(Modifier.fillMaxSize()) {
                    AlbumCoverContent(
                        cover,
                        fullResolutionSource = song,
                        alignment = if (isFull) Alignment.BottomCenter else Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                val w = activeWeight
                                if (w > 0.001f) {
                                    val breath = kotlin.math.sin(phase * 0.45f) * 0.022f
                                    val beatZoom = smoothEnergy * 0.048f
                                    val scale = 1f + w * (0.045f + breath + beatZoom)
                                    scaleX = scale
                                    scaleY = scale
                                    val maxDriftX = size.width * (scale - 1f) * 0.42f
                                    val maxDriftY = size.height * (scale - 1f) * 0.42f
                                    translationX = kotlin.math.sin(phase * 0.27f) * maxDriftX * w
                                    translationY = kotlin.math.cos(phase * 0.21f) * maxDriftY * w
                                }
                            },
                    )
                    if (renderGlowLayer) {
                        val glowColor = cover?.colorPalette?.firstOrNull() ?: MaterialTheme.colorScheme.primary
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .drawWithCache {
                                    // Pre-allocate radial gradient shader once per (glowColor, size) -> 0 allocations at 60/120 FPS
                                    val radius = maxOf(size.width, size.height) * 0.85f
                                    val cachedBrush = Brush.radialGradient(
                                        colors = listOf(glowColor, Color.Transparent),
                                        center = Offset(size.width * 0.5f, size.height * 0.5f),
                                        radius = radius.coerceAtLeast(1f),
                                    )
                                    onDrawBehind {
                                        val glowAlpha = (activeWeight * (0.03f + smoothEnergy * 0.16f)).coerceIn(0f, 0.22f)
                                        if (glowAlpha > 0.002f) {
                                            val dx = size.width * kotlin.math.sin(phase * 0.35f) * 0.18f
                                            val dy = size.height * kotlin.math.cos(phase * 0.29f) * 0.18f
                                            withTransform({ translate(left = dx, top = dy) }) {
                                                drawRect(
                                                    brush = cachedBrush,
                                                    topLeft = Offset(-dx, -dy),
                                                    size = size,
                                                    alpha = glowAlpha,
                                                )
                                            }
                                        }
                                    }
                                }
                        )
                    }
                }
            }
        }
    }
}

@Composable
fun LyricsIcon(
    cs: CoroutineScope,
    showLyrics: Boolean,
    size: Dp = 40.dp,
    iconModifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    PlayerIcon(
        cs,
        Icons.Default.Lyrics,
        label = stringResource(if (showLyrics) Res.string.action_hide_lyrics else Res.string.action_show_lyrics),
        iconModifier = iconModifier,
        size = size,
        active = showLyrics,
    ) {
        onClick()
    }
}

@Composable
fun ShuffleIcon(
    cs: CoroutineScope,
    queue: SongQueue,
    size: Dp = 40.dp,
    iconModifier: Modifier = Modifier,
) {
    val player = playerController.current
    PlayerIcon(
        cs,
        Icons.Default.Shuffle,
        label = stringResource(if (queue.isShuffled) Res.string.action_disable_shuffle else Res.string.action_enable_shuffle),
        iconModifier = iconModifier,
        size = size,
        active = queue.isShuffled
    ) {
        player.transformQueue { queue ->
            queue?.toggleShuffle() to Position.Current
        }
    }
}

@Composable
fun RepeatIcon(
    cs: CoroutineScope,
    queue: SongQueue,
    size: Dp = 40.dp,
    iconModifier: Modifier = Modifier,
) {
    val player = playerController.current
    val next = queue.repeatMode.next
    PlayerIcon(
        cs,
        if (queue.repeatMode == RepeatMode.REPEAT_SONG) Icons.Default.RepeatOne else Icons.Default.Repeat,
        label = stringResource(
            when (next) {
                RepeatMode.DO_NOT_REPEAT -> Res.string.action_repeat_none
                RepeatMode.REPEAT_QUEUE -> Res.string.action_repeat_queue
                RepeatMode.REPEAT_SONG -> Res.string.action_repeat_song
            }
        ),
        iconModifier = iconModifier,
        size = size,
        active = queue.repeatMode != RepeatMode.DO_NOT_REPEAT
    ) {
        player.transformQueue { queue ->
            queue?.setRepeatMode(next) to Position.Current
        }
    }
}

@Composable
private fun Seeker(
    modifier: Modifier,
    player: PlayerController,
    song: Song
) {
    val cs = rememberCoroutineScope()
    val maxMs = song.length.toFloat(DurationUnit.MILLISECONDS).coerceAtLeast(1f)
    // Keep MutableFloatState un-delegated and read .floatValue ONLY in Draw phase (activePercent)
    // -> cuts Seeker recompositions during playback from 20/sec down to 0/sec.
    val currentMsState = remember(song.uniqueKey) {
        mutableFloatStateOf(player.position(Clock.System.now()).toFloat(DurationUnit.MILLISECONDS).coerceIn(0f, maxMs))
    }
    val seekingRef = remember(song.uniqueKey) { booleanArrayOf(false) }
    val uiActive = LocalUiActive.current
    player.ObservePosition(enabled = uiActive) {
        if (!seekingRef[0]) {
            currentMsState.floatValue = it.toFloat(DurationUnit.MILLISECONDS).coerceIn(0f, maxMs)
        }
    }

    fun dispatchSeek(targetMs: Float, isFirst: Boolean) {
        val clamped = targetMs.coerceIn(0f, maxMs)
        currentMsState.floatValue = clamped
        val newPosition = clamped.roundToInt().milliseconds
        cs.launch {
            if (isFirst) {
                player.startSeek()
            }
            player.transformQueue { queue ->
                if (queue?.currentSongKey == song.uniqueKey) {
                    queue to Position.Specific(newPosition)
                } else {
                    queue to Position.Current
                }
            }
        }
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(horizontal = 16.dp)
            .pointerInput(song.uniqueKey, maxMs) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    val widthPx = size.width.toFloat().coerceAtLeast(1f)
                    seekingRef[0] = true
                    dispatchSeek((down.position.x / widthPx).coerceIn(0f, 1f) * maxMs, isFirst = true)

                    val activePointerId = down.id
                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == activePointerId }
                            ?: event.changes.firstOrNull()
                            ?: break
                        if (!change.pressed) {
                            change.consume()
                            break
                        }
                        if (change.positionChanged()) {
                            change.consume()
                            dispatchSeek((change.position.x / widthPx).coerceIn(0f, 1f) * maxMs, isFirst = false)
                        }
                    }

                    seekingRef[0] = false
                    cs.launch {
                        player.endSeek()
                    }
                }
            },
        contentAlignment = Alignment.Center,
    ) {
        StyledProgressBar(
            modifier = Modifier.fillMaxWidth(),
            player = player,
            song = song,
            activePercent = {
                (currentMsState.floatValue / maxMs).coerceIn(0f, 1f)
            },
        )
    }
}

private enum class AudioQualityTier {
    BASIC,    // Branco / cor padrão (Lossy ou abaixo de CD)
    LOSSLESS, // Azul (Qualidade CD: 16-bit, 44.1 / 48 kHz em arquivo Lossless)
    HIRES,    // Dourado (Hi-Res: 24/32-bit, >= 88.2 kHz, ou formato sem perdas FLAC/ALAC/WAV/AIFF)
}

private data class AudioSpecSegment(
    val text: String,
    val tier: AudioQualityTier,
)

private val LOSSLESS_FORMATS = setOf("FLAC", "ALAC", "WAV", "AIFF")
private val LOSSLESS_BLUE_DARK = Color(0xFF38BDF8)
private val LOSSLESS_BLUE_LIGHT = Color(0xFF026AA2)
private val HIRES_GOLD_DARK = Color(0xFFFFD54F)
private val HIRES_GOLD_LIGHT = Color(0xFF9E5900)

private val audioSpecsCache = ConcurrentHashMap<SongKey, List<AudioSpecSegment>>()

private fun mimeToFormatName(mime: String?): String? {
    val m = mime?.lowercase() ?: return null
    return when {
        "flac" in m -> "FLAC"
        "alac" in m -> "ALAC"
        "mpeg" in m || "mp3" in m -> "MP3"
        "opus" in m -> "OPUS"
        "vorbis" in m || "ogg" in m -> "OGG"
        "wav" in m || "raw" in m -> "WAV"
        "aiff" in m -> "AIFF"
        "wma" in m -> "WMA"
        "mp4" in m || "aac" in m || "m4a" in m -> "AAC"
        else -> m.substringAfter('/').uppercase().takeIf { it.isNotEmpty() }
    }
}

private val LOSSY_AUDIO_FORMATS = setOf("MP3", "AAC", "M4A", "OGG", "OPUS", "WMA")

private fun resolveSongAudioSpecs(song: Song): List<AudioSpecSegment> {
    audioSpecsCache[song.uniqueKey]?.let { return it }

    var bitsPerSample: Int? = null
    var sampleRate: Int? = null
    var formatName: String? = song.file.extension.trim().uppercase().takeIf { it.isNotEmpty() }

    if (song.file.exists()) {
        try {
            val audioFile = AudioFileIO.read(song.file.toFile())
            val header = audioFile.audioHeader
            if (header != null) {
                if (header.bitsPerSample > 0) {
                    bitsPerSample = header.bitsPerSample
                }
                if (header.sampleRateAsNumber > 0) {
                    sampleRate = header.sampleRateAsNumber
                }
                val hdrFmt = "${header.format.orEmpty()} ${header.encodingType.orEmpty()}".uppercase()
                if ("ALAC" in hdrFmt || "APPLE LOSSLESS" in hdrFmt) {
                    formatName = "ALAC"
                } else if (formatName == null) {
                    formatName = header.format?.trim()?.uppercase()?.takeIf { it.isNotEmpty() }
                }
            }
        } catch (_: Exception) {
        }
    }

    val needsMoreMetadata = {
        val isLossy = formatName in LOSSY_AUDIO_FORMATS
        sampleRate == null || formatName == null || (bitsPerSample == null && !isLossy)
    }

    if (needsMoreMetadata()) {
        val retriever = MediaMetadataRetriever()
        try {
            val ctx = AppContextHolder.appContext
            val pathStr = song.file.toString()
            when {
                ctx != null && pathStr.startsWith("/mediastore/") -> {
                    val mediaId = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull()
                    if (mediaId != null) {
                        val mediaUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                        retriever.setDataSource(ctx, mediaUri)
                    }
                }
                ctx != null && pathStr.startsWith("content://") -> {
                    retriever.setDataSource(ctx, Uri.parse(pathStr))
                }
                song.file.exists() -> {
                    retriever.setDataSource(song.file.toFile().absolutePath)
                }
            }
            if (sampleRate == null) {
                sampleRate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_SAMPLERATE)
                    ?.toIntOrNull()?.takeIf { it > 0 }
            }
            if (bitsPerSample == null) {
                bitsPerSample = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITS_PER_SAMPLE)
                    ?.toIntOrNull()?.takeIf { it > 0 }
            }
            if (formatName == null) {
                formatName = mimeToFormatName(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE))
            }
        } catch (_: Exception) {
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {
            }
        }
    }

    if (needsMoreMetadata()) {
        val extractor = MediaExtractor()
        try {
            val ctx = AppContextHolder.appContext
            val pathStr = song.file.toString()
            when {
                ctx != null && pathStr.startsWith("/mediastore/") -> {
                    val mediaId = pathStr.removePrefix("/mediastore/").substringBefore('/').toLongOrNull()
                    if (mediaId != null) {
                        val mediaUri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, mediaId)
                        extractor.setDataSource(ctx, mediaUri, null)
                    }
                }
                ctx != null && pathStr.startsWith("content://") -> {
                    extractor.setDataSource(ctx, Uri.parse(pathStr), null)
                }
                song.file.exists() -> {
                    extractor.setDataSource(song.file.toFile().absolutePath)
                }
            }
            if (extractor.trackCount > 0) {
                val trackFormat = extractor.getTrackFormat(0)
                if (sampleRate == null && trackFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                    sampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE).takeIf { it > 0 }
                }
                if (bitsPerSample == null) {
                    if (trackFormat.containsKey("bits-per-sample")) {
                        bitsPerSample = trackFormat.getInteger("bits-per-sample").takeIf { it > 0 }
                    } else if (trackFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                        bitsPerSample = when (trackFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)) {
                            AudioFormat.ENCODING_PCM_8BIT -> 8
                            AudioFormat.ENCODING_PCM_16BIT -> 16
                            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
                            AudioFormat.ENCODING_PCM_32BIT, AudioFormat.ENCODING_PCM_FLOAT -> 32
                            else -> null
                        }
                    }
                }
                if (formatName == null && trackFormat.containsKey(MediaFormat.KEY_MIME)) {
                    formatName = mimeToFormatName(trackFormat.getString(MediaFormat.KEY_MIME))
                }
            }
        } catch (_: Exception) {
        } finally {
            try {
                extractor.release()
            } catch (_: Exception) {
            }
        }
    }

    if ((bitsPerSample == null || bitsPerSample <= 0) && sampleRate != null) {
        bitsPerSample = 16
    }

    val isLossless = formatName != null && formatName in LOSSLESS_FORMATS

    val result = buildList {
        bitsPerSample?.takeIf { it > 0 }?.let { bits ->
            val tier = when {
                !isLossless || bits < 16 -> AudioQualityTier.BASIC
                bits == 16 -> AudioQualityTier.LOSSLESS
                else -> AudioQualityTier.HIRES
            }
            add(AudioSpecSegment("${bits}-bit", tier))
        }
        sampleRate?.takeIf { it > 0 }?.let { sr ->
            val khz = if (sr % 1000 == 0) {
                "${sr / 1000} kHz"
            } else {
                "${sr / 1000}.${(sr % 1000) / 100} kHz"
            }
            val tier = when {
                !isLossless || sr < 44100 -> AudioQualityTier.BASIC
                sr <= 48000 -> AudioQualityTier.LOSSLESS
                else -> AudioQualityTier.HIRES
            }
            add(AudioSpecSegment(khz, tier))
        }
        formatName?.takeIf { it.isNotEmpty() }?.let { fmt ->
            val tier = if (isLossless) AudioQualityTier.HIRES else AudioQualityTier.BASIC
            add(AudioSpecSegment(fmt, tier))
        }
    }
    if (result.isNotEmpty()) {
        audioSpecsCache[song.uniqueKey] = result
    }
    return result
}

@Composable
private fun SeekerTime(
    modifier: Modifier,
    player: PlayerController,
    song: Song,
) {
    Box(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        val songLength by rememberUpdatedState(song.length)
        val showTotalDuration by Preferences.showTotalDurationInPlayer.state
        val uiActive = LocalUiActive.current
        val secondTimes by player.Position(enabled = uiActive, intervalMs = 250L) { pos ->
            val elapsedSec = pos.inWholeSeconds
            val remainingSec = (pos - songLength).coerceAtMost(ZERO).inWholeSeconds
            elapsedSec to remainingSec
        }
        val style = MaterialTheme.typography.labelMedium
        SingleLineText(
            formatSeconds(secondTimes.first),
            style = style,
            modifier = Modifier.align(Alignment.CenterStart),
        )
        PlayerAudioSpecsBlock(
            song = song,
            style = style,
            modifier = Modifier
                .align(Alignment.Center)
                .padding(horizontal = 56.dp),
        )
        val rightTimeText = if (showTotalDuration) {
            formatSeconds(songLength.inWholeSeconds.coerceAtLeast(0L))
        } else {
            formatSeconds(secondTimes.second)
        }
        SingleLineText(
            rightTimeText,
            style = style,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

/**
 * Isolated from 1 Hz playback timer ticks so specs, active codec/AutoEq, and Dolby Atmos / Steam Audio
 * perform 0 recompositions per second while playing.
 */
@Composable
private fun PlayerAudioSpecsBlock(
    song: Song,
    style: androidx.compose.ui.text.TextStyle,
    modifier: Modifier = Modifier,
) {
    val showAudioSpecs by Preferences.showAudioSpecs.state
    if (!showAudioSpecs) return

    var audioSpecs by remember(song.uniqueKey) {
        mutableStateOf(audioSpecsCache[song.uniqueKey].orEmpty())
    }
    LaunchedEffect(song.uniqueKey) {
        val cached = audioSpecsCache[song.uniqueKey]
        if (cached != null) {
            audioSpecs = cached
        } else {
            audioSpecs = withContext(Dispatchers.IO) {
                resolveSongAudioSpecs(song)
            }
        }
    }

    val audioOutputInfo by AudioOutputMonitor.currentOutput.collectAsState()
    val peqEnabled by io.github.felipepf.semifusa.audio.ParametricEqManager.isEnabled.collectAsState()
    val activeAutoEqName by io.github.felipepf.semifusa.audio.ParametricEqManager.activeAutoEqProfileName.collectAsState()
    val isAutoEqShowing = peqEnabled && activeAutoEqName.isNotBlank()
    val activeCodecText = if (isAutoEqShowing) {
        activeAutoEqName
    } else {
        audioOutputInfo.codecRes?.let { stringResource(it) } ?: audioOutputInfo.codec
    }

    val spatialEnabled by Preferences.spatialAudioEnabled.state
    val spatialModeId by Preferences.spatialAudioMode.state
    val context = LocalContext.current
    var dolbyStatus by remember { mutableStateOf<SystemSpatialStatus?>(null) }
    LaunchedEffect(context) {
        dolbyStatus = withContext(Dispatchers.IO) { DolbyAtmosDetector.detect(context) }
    }
    DisposableEffect(context) {
        val unregister = DolbyAtmosDetector.observeChanges(context) { updated ->
            dolbyStatus = updated
        }
        onDispose { unregister() }
    }

    val isDolbySystemActive = dolbyStatus?.let { it.isSupported && it.isSystemActive == true } == true
    val spatialMode = SpatialAudioMode.fromId(spatialModeId)
    val isDolbyShowing = isDolbySystemActive ||
        (spatialEnabled && spatialMode == SpatialAudioMode.DOLBY_ATMOS &&
            dolbyStatus?.isSupported == true && dolbyStatus?.isSystemActive != false)
    val activeSpatialLabel = when {
        isDolbyShowing -> "Dolby Atmos"
        spatialEnabled -> when (spatialMode) {
            SpatialAudioMode.STEAM_AUDIO_HRTF -> "Steam Audio"
            SpatialAudioMode.WIDE_SOUNDSTAGE -> "Steam Audio • ${stringResource(Res.string.settings_spatial_mode_wide)}"
            SpatialAudioMode.STUDIO_MONITORS -> "Steam Audio • ${stringResource(Res.string.settings_spatial_mode_studio)}"
            SpatialAudioMode.DOLBY_ATMOS -> null
        }
        else -> null
    }

    val defaultColor = LocalContentColor.current
    val isLightUi = defaultColor.luminance() < 0.5f
    val losslessColor = if (isLightUi) LOSSLESS_BLUE_LIGHT else LOSSLESS_BLUE_DARK
    val hiresColor = if (isLightUi) HIRES_GOLD_LIGHT else HIRES_GOLD_DARK
    val accentShadow = remember(isLightUi) {
        Shadow(
            color = Color.Black.copy(alpha = if (isLightUi) 0.18f else 0.55f),
            offset = Offset(0f, 1f),
            blurRadius = 2.5f,
        )
    }
    val annotatedSpecs = remember(audioSpecs, defaultColor, isLightUi) {
        buildAnnotatedString {
            audioSpecs.forEachIndexed { index, segment ->
                if (index > 0) {
                    withStyle(SpanStyle(color = defaultColor)) {
                        append(" • ")
                    }
                }
                when (segment.tier) {
                    AudioQualityTier.BASIC -> {
                        withStyle(SpanStyle(color = defaultColor)) {
                            append(segment.text)
                        }
                    }
                    AudioQualityTier.LOSSLESS -> {
                        withStyle(
                            SpanStyle(
                                color = losslessColor,
                                fontWeight = FontWeight.SemiBold,
                                shadow = accentShadow,
                            )
                        ) {
                            append(segment.text)
                        }
                    }
                    AudioQualityTier.HIRES -> {
                        withStyle(
                            SpanStyle(
                                color = hiresColor,
                                fontWeight = FontWeight.SemiBold,
                                shadow = accentShadow,
                            )
                        ) {
                            append(segment.text)
                        }
                    }
                }
            }
        }
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (audioSpecs.isNotEmpty()) {
            Text(
                text = annotatedSpecs,
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (activeCodecText.isNotBlank()) {
            Text(
                text = activeCodecText,
                style = MaterialTheme.typography.labelSmall,
                color = if (isAutoEqShowing || audioOutputInfo.isHiRes) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
        if (!activeSpatialLabel.isNullOrBlank()) {
            Text(
                text = activeSpatialLabel,
                style = MaterialTheme.typography.labelSmall.copy(
                    fontWeight = FontWeight.SemiBold,
                    shadow = accentShadow,
                ),
                color = if (isDolbyShowing) losslessColor else hiresColor,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
            )
        }
    }
}

private val waveformHeight = 32.dp
val fakeHeight = run {
    val seekerTrackHeight = 4.dp // See TrackHeight in Seeker.kt
    seekerTrackHeight / waveformHeight / 2.0
}

private const val MAX_WAVEFORM_PEAK_FACTOR = 0.82

@Composable
internal fun WaveformUI(
    modifier: Modifier,
    activePercent: Density.(Size) -> Float,
    player: PlayerController,
) {
    Column(modifier.graphicsLayer()) {
        SingleWaveformUI({
            val wf by player.DecodedSongData()
            Triple(
                wf?.analyzedFrames ?: 0L,
                wf?.waveformsPerChannel?.first(),
                wf?.maxAmplitude ?: 1.0
            )
        }, false, activePercent)
        SingleWaveformUI({
            val wf by player.DecodedSongData()
            Triple(
                wf?.analyzedFrames ?: 0L,
                wf?.waveformsPerChannel?.getOrNull(1) ?: wf?.waveformsPerChannel?.first(),
                wf?.maxAmplitude ?: 1.0
            )
        }, true, activePercent)
    }
}

@Composable
private fun SingleWaveformUI(
    wfData: @Composable () -> Triple<Long, DoubleArray?, Double>,
    invert: Boolean,
    activePercent: Density.(Size) -> Float,
) {
    val waveformBuffer = remember { DoubleArray(SongDecoder.WAVEFORM_SIZE) }
    val versionState = remember { mutableIntStateOf(0) }
    waveformAnimations(wfData, waveformBuffer, versionState)
    val modifier = Modifier.fillMaxWidth().height(waveformHeight)
    ActualWaveform(
        modifier = modifier,
        animatedWaveform = { waveformBuffer },
        waveformVersion = { versionState.intValue },
        invert = invert,
        activePercent = activePercent,
        startAlpha = INACTIVE_ALPHA,
        activeAlpha = .8f,
        endAlpha = INACTIVE_ALPHA,
    )
}

@Composable
private fun waveformAnimations(
    wfData: @Composable () -> Triple<Long, DoubleArray?, Double>,
    waveformBuffer: DoubleArray,
    versionState: MutableIntState,
) {
    val wfdata = wfData()
    val animatable = remember { Animatable(0f) }
    val fromBuffer = remember { DoubleArray(SongDecoder.WAVEFORM_SIZE) }
    val targetBuffer = remember { DoubleArray(SongDecoder.WAVEFORM_SIZE) }

    LaunchedEffect(wfdata.first, wfdata.second, wfdata.third) {
        val (_, wf, scale) = wfdata
        val safeScale = if (scale > 0.0) scale else 1.0
        val baseHeight = fakeHeight / 2.0
        val maxAllowed = MAX_WAVEFORM_PEAK_FACTOR
        val count = SongDecoder.WAVEFORM_SIZE

        // Perfil dinâmico da faixa: calcula a média de amplitude para faixas ativas
        var sum = 0.0
        var activeCount = 0
        for (i in 0 until count) {
            val v = wf?.getOrZero(i)?.div(safeScale) ?: 0.0
            if (v > 0.03) {
                sum += v
                activeCount++
            }
        }
        val avgAmplitude = if (activeCount > 0) sum / activeCount else 0.35

        val dynamicExponent = (1.6 + (avgAmplitude - 0.25).coerceAtLeast(0.0) * 1.8).coerceIn(1.5, 2.5)

        for (index in 0 until count) {
            val rawH = wf?.getOrZero(index)?.div(safeScale) ?: fakeHeight
            val h = rawH.coerceIn(0.0, 1.0)
            val expandedH = h.pow(dynamicExponent)
            targetBuffer[index] = baseHeight + expandedH * (maxAllowed - baseHeight)
        }

        val isFirst = versionState.intValue == 0

        if (isFirst) {
            targetBuffer.copyInto(waveformBuffer)
            versionState.intValue++
        } else {
            waveformBuffer.copyInto(fromBuffer)
            animatable.snapTo(0f)
            animatable.animateTo(
                targetValue = 1f,
                animationSpec = tween(
                    durationMillis = 400,
                    easing = FastOutSlowInEasing
                )
            ) {
                val progress = value.toDouble()
                for (i in 0 until count) {
                    waveformBuffer[i] = fromBuffer[i] + (targetBuffer[i] - fromBuffer[i]) * progress
                }
                versionState.intValue++
            }
        }
    }
}

@Composable
private fun ActualWaveform(
    modifier: Modifier,
    animatedWaveform: () -> DoubleArray,
    waveformVersion: () -> Int,
    invert: Boolean,
    activePercent: Density.(Size) -> Float,
    startAlpha: Float,
    activeAlpha: Float,
    endAlpha: Float,
) {
    val color = LocalContentColor.current
    ProgressWaveform(
        modifier = modifier,
        waveform = animatedWaveform,
        waveformVersion = waveformVersion,
        invert = invert,
        activePercent = activePercent,
        color = color,
        startAlpha = startAlpha,
        activeAlpha = activeAlpha,
        endAlpha = endAlpha,
    )
}


@Composable
private fun PlayerIcon(
    cs: CoroutineScope,
    icon: ImageVector,
    label: String,
    iconModifier: Modifier = Modifier,
    size: Dp = 40.dp,
    enabled: Boolean = true,
    active: Boolean = true,
    onClick: suspend CoroutineScope.() -> Unit
) {
    val alphaState = animateFloatAsState(if (active) 1f else INACTIVE_ALPHA)
    BigIconButton(size = size, {
        cs.launch {
            onClick()
        }
    }, enabled = enabled) {
        Icon(
            icon,
            label,
            iconModifier
                .padding(4.dp)
                .graphicsLayer {
                    alpha = alphaState.value
                    compositingStrategy = CompositingStrategy.ModulateAlpha
                }
        )
    }
}

@Composable
fun VolumeSlider(player: PlayerController) {
    val level = player.level
    val cs = rememberCoroutineScope()
    var nonZeroLevel by remember { mutableStateOf(level) }
    if (level > 0) {
        nonZeroLevel = level
    }
    var seeking by remember { mutableStateOf(false) }
    Row(verticalAlignment = Alignment.CenterVertically) {
        PlayerIcon(
            cs,
            if (level == 0f) Icons.AutoMirrored.Default.VolumeOff else Icons.AutoMirrored.Default.VolumeDown,
            label = stringResource(Res.string.action_mute_volume)
        ) {
            player.setLevel(if (level == 0f) nonZeroLevel else 0f)
        }
        Slider(
            value = level,
            onValueChange = {
                val start = !seeking
                seeking = true
                cs.launch {
                    if (start) {
                        player.enterLowLatencyMode()
                    }
                    player.setLevel(it)
                }
            },
            onValueChangeFinished = {
                cs.launch {
                    player.exitLowLatencyMode()
                }
                seeking = false
            },
            modifier = Modifier.width(176.dp),
            colors = SliderDefaults.colors(
                thumbColor = LocalContentColor.current,
                activeTrackColor = LocalContentColor.current,
            ),
        )
        PlayerIcon(
            cs,
            Icons.AutoMirrored.Default.VolumeUp,
            label = stringResource(Res.string.action_max_volume),
        ) {
            player.setLevel(1f)
        }
    }
}

/**
 * 4-Quadrant Flex / Tabletop Mode layout for partially folded devices in landscape:
 * - Top-Left:  Album artwork (ARGB_8888 + optional music reaction)
 * - Top-Right: Synchronized / plain lyrics with sync offset & manual search
 * - Bottom-Left: Embedded Audio Lab spectrogram with mode selector
 * - Bottom-Right: Song info, waveform seeker, playback controls, and adaptive volume
 */
@Composable
fun FlexTabletopPlayerUI(
    foldPosture: FoldPosture,
    openSettings: () -> Unit,
    exitFlexTemporarily: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val queue = player.queue ?: return
    val song = queue.currentSong
    val onlineLyricsEnabled by Preferences.onlineLyricsEnabled.state
    val lyricsFocusMode by Preferences.lyricsFocusMode.state
    val coverMusicReaction by Preferences.coverMusicReaction.state
    val lyricsRepoVersion by OnlineLyricsRepository.version.collectAsState()
    val isUiActive = LocalUiActive.current
    val isCoverReactionActive = isUiActive && coverMusicReaction && !player.pause

    DisposableEffect(isCoverReactionActive) {
        AudioLabManager.setCoverReactionActive(isCoverReactionActive)
        onDispose {
            AudioLabManager.setCoverReactionActive(false)
        }
    }

    var showLyricsSearchDialog by remember { mutableStateOf(false) }
    var resolvedLyrics by remember(song.uniqueKey) {
        mutableStateOf(OnlineLyricsRepository.peekCached(song))
    }
    var isFetchingLyrics by remember(song.uniqueKey) { mutableStateOf(false) }

    LaunchedEffect(song.uniqueKey, onlineLyricsEnabled, lyricsRepoVersion) {
        val peeked = OnlineLyricsRepository.peekCached(song)
        resolvedLyrics = peeked
        val allowFetch = onlineLyricsEnabled
        val needsResolve = when {
            peeked.lyrics == null -> true
            peeked.lyrics !is Lyrics.Synchronized && !peeked.isFromOnlineCache && allowFetch -> true
            else -> false
        }
        if (needsResolve) {
            isFetchingLyrics = peeked.lyrics == null && allowFetch
            try {
                resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = allowFetch)
            } finally {
                isFetchingLyrics = false
            }
        } else {
            isFetchingLyrics = false
        }
    }

    if (showLyricsSearchDialog) {
        OnlineLyricsSearchDialog(
            song = song,
            hasCustomLink = resolvedLyrics.isFromOnlineCache,
            currentProvider = resolvedLyrics.provider,
            isCurrentSynced = resolvedLyrics.lyrics is Lyrics.Synchronized,
            onDismiss = { showLyricsSearchDialog = false },
            onLinked = { linked ->
                resolvedLyrics = linked
                showLyricsSearchDialog = false
            },
            onCleared = {
                cs.launch {
                    OnlineLyricsRepository.clearLink(song)
                    resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = false)
                    showLyricsSearchDialog = false
                }
            },
        )
    }

    BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val totalHeight = maxHeight
        val totalHeightPx = with(density) { totalHeight.toPx() }.coerceAtLeast(1f)
        val rawTopPx = foldPosture.hingeTopPx.toFloat()
        val rawBottomPx = foldPosture.hingeBottomPx.toFloat().coerceAtLeast(rawTopPx)
        val hasValidHinge = rawTopPx > 0f && rawTopPx < totalHeightPx

        val physicalHingePx = if (hasValidHinge) (rawBottomPx - rawTopPx).coerceAtLeast(0f) else 0f
        val hingeGapDp = with(density) { physicalHingePx.toDp() }.coerceAtLeast(10.dp)
        val topHalfHeight = (if (hasValidHinge) {
            val hingeCenterPx = ((rawTopPx + rawBottomPx) * 0.5f)
                .coerceIn(totalHeightPx * 0.36f, totalHeightPx * 0.64f)
            with(density) { (hingeCenterPx - physicalHingePx * 0.5f).toDp() }
                .coerceIn(totalHeight * 0.34f, totalHeight * 0.62f)
        } else {
            (totalHeight - hingeGapDp) * 0.5f
        }).coerceAtLeast(0.dp)

        Column(modifier = Modifier.fillMaxSize()) {
            // ================= TOP HALF (ABOVE HINGE) =================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(topHalfHeight)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Top-Left: Album Cover
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(0.42f)
                        .fillMaxHeight(),
                    contentAlignment = Alignment.Center,
                ) {
                    val coverSize = minOf(maxWidth, maxHeight).coerceAtLeast(0.dp)
                    CoverOrLyrics(
                        modifier = Modifier.size(coverSize),
                        song = song,
                        shape = RoundedCornerShape(18.dp),
                        elevation = 12.dp,
                        isFull = false,
                        musicReactionActive = isCoverReactionActive,
                    )
                }

                // Top-Right: Synchronized Lyrics
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.24f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.09f)),
                    modifier = Modifier
                        .weight(0.58f)
                        .fillMaxHeight(),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lyrics,
                                    contentDescription = null,
                                    modifier = Modifier.size(15.dp),
                                    tint = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = stringResource(Res.string.lyrics_button),
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                )
                            }

                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Surface(
                                    onClick = { io.github.felipepf.semifusa.AppState.openAudioLab.value = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    contentColor = MaterialTheme.colorScheme.onSurface,
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.GraphicEq,
                                            contentDescription = stringResource(Res.string.audio_lab),
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = stringResource(Res.string.audio_lab),
                                            style = MaterialTheme.typography.labelSmall,
                                            maxLines = 1,
                                        )
                                    }
                                }
                                if (resolvedLyrics.lyrics is Lyrics.Synchronized) {
                                    val offsetMs = resolvedLyrics.offsetMs
                                    Surface(
                                        shape = CircleShape,
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            Text(
                                                text = "-0.5s",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier
                                                    .clickable {
                                                        val newOffset = offsetMs - 500
                                                        cs.launch {
                                                            OnlineLyricsRepository.updateOffset(song, newOffset)
                                                            resolvedLyrics = OnlineLyricsRepository.peekCached(song)
                                                        }
                                                    }
                                                    .padding(horizontal = 5.dp, vertical = 3.dp),
                                            )
                                            Text(
                                                text = if (offsetMs == 0) {
                                                    stringResource(Res.string.lyrics_sync_offset)
                                                } else {
                                                    val tenths = offsetMs / 100
                                                    val sign = if (tenths >= 0) "+" else "-"
                                                    val absT = kotlin.math.abs(tenths)
                                                    "$sign${absT / 10}.${absT % 10}s"
                                                },
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.padding(horizontal = 3.dp),
                                            )
                                            Text(
                                                text = "+0.5s",
                                                style = MaterialTheme.typography.labelSmall,
                                                modifier = Modifier
                                                    .clickable {
                                                        val newOffset = offsetMs + 500
                                                        cs.launch {
                                                            OnlineLyricsRepository.updateOffset(song, newOffset)
                                                            resolvedLyrics = OnlineLyricsRepository.peekCached(song)
                                                        }
                                                    }
                                                    .padding(horizontal = 5.dp, vertical = 3.dp),
                                            )
                                        }
                                    }
                                }

                                Surface(
                                    onClick = { showLyricsSearchDialog = true },
                                    shape = CircleShape,
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)),
                                ) {
                                    Box(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Search,
                                            contentDescription = stringResource(Res.string.lyrics_search_manual),
                                            modifier = Modifier.size(15.dp),
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(4.dp))

                        PlayerLyricsPanel(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            song = song,
                            player = player,
                            resolved = resolvedLyrics,
                            isLoading = isFetchingLyrics,
                            focusMode = lyricsFocusMode,
                            onSearchManual = { showLyricsSearchDialog = true },
                        )
                    }
                }
            }

            // ================= HINGE / CREASE CLEARANCE =================
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(hingeGapDp),
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier = Modifier
                        .width(56.dp)
                        .height(2.dp)
                        .background(
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.16f),
                            CircleShape,
                        )
                )
            }

            // ================= BOTTOM HALF (BELOW HINGE) =================
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .windowInsetsPadding(
                        WindowInsets.safeDrawing.only(WindowInsetsSides.Bottom + WindowInsetsSides.Horizontal)
                    )
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Bottom-Left: Spectrogram & Audio Lab Mode Selector
                EmbeddedAudioLabPanel(
                    modifier = Modifier
                        .weight(0.50f)
                        .fillMaxHeight(),
                    active = isUiActive,
                )

                // Bottom-Right: Player Controls
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surface.copy(alpha = 0.28f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f)),
                    modifier = Modifier
                        .weight(0.50f)
                        .fillMaxHeight(),
                ) {
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        val panelWidth = maxWidth
                        val panelHeight = maxHeight
                        val showVolume = panelHeight >= 225.dp
                        val useLargeButtons = panelWidth >= 340.dp && panelHeight >= 205.dp

                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.SpaceBetween,
                        ) {
                            // Track metadata + quick actions (Library / Settings)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    key(song.uniqueKey) {
                                        Text(
                                            text = song.title,
                                            style = MaterialTheme.typography.titleMedium,
                                            maxLines = 1,
                                            modifier = Modifier.basicMarquee(),
                                        )
                                    }
                                    SingleLineText(
                                        text = "${song.album.artist.name} • ${song.album.title}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                                ) {
                                    IconButton(
                                        onClick = exitFlexTemporarily,
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.LibraryMusic,
                                            contentDescription = stringResource(Res.string.main_menu_library),
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                    IconButton(
                                        onClick = openSettings,
                                        modifier = Modifier.size(34.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Settings,
                                            contentDescription = stringResource(Res.string.action_open_settings),
                                            modifier = Modifier.size(19.dp),
                                        )
                                    }
                                }
                            }

                            // Waveform Seeker + Time / Audio Specs
                            Column(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                            ) {
                                Seeker(Modifier.fillMaxWidth(), player, song)
                                Spacer(Modifier.height(4.dp))
                                SeekerTime(Modifier.fillMaxWidth(), player, song)
                            }

                            // Playback Controls (Shuffle, Prev, Play/Pause, Next, Repeat)
                            PlaybackControlsRow(
                                cs = cs,
                                player = player,
                                queue = queue,
                                largeControls = useLargeButtons,
                                totalWidth = panelWidth,
                            )

                            // Adaptive Volume Control (when vertical room allows)
                            if (showVolume) {
                                FlexVolumeRow(
                                    player = player,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun FlexVolumeRow(
    player: PlayerController,
    modifier: Modifier = Modifier,
) {
    val level = player.level
    val cs = rememberCoroutineScope()
    var nonZeroLevel by remember { mutableStateOf(level) }
    if (level > 0f) {
        nonZeroLevel = level
    }
    var seeking by remember { mutableStateOf(false) }
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        PlayerIcon(
            cs = cs,
            icon = if (level == 0f) Icons.AutoMirrored.Default.VolumeOff else Icons.AutoMirrored.Default.VolumeDown,
            label = stringResource(Res.string.action_mute_volume),
            size = 34.dp,
            iconModifier = Modifier.size(22.dp),
        ) {
            player.setLevel(if (level == 0f) nonZeroLevel else 0f)
        }
        Slider(
            value = level,
            onValueChange = {
                val start = !seeking
                seeking = true
                cs.launch {
                    if (start) {
                        player.enterLowLatencyMode()
                    }
                    player.setLevel(it)
                }
            },
            onValueChangeFinished = {
                cs.launch {
                    player.exitLowLatencyMode()
                }
                seeking = false
            },
            modifier = Modifier
                .weight(1f)
                .height(28.dp),
            colors = SliderDefaults.colors(
                thumbColor = LocalContentColor.current,
                activeTrackColor = LocalContentColor.current,
            ),
        )
        PlayerIcon(
            cs = cs,
            icon = Icons.AutoMirrored.Default.VolumeUp,
            label = stringResource(Res.string.action_max_volume),
            size = 34.dp,
            iconModifier = Modifier.size(22.dp),
        ) {
            player.setLevel(1f)
        }
    }
}

/**
 * Top-Half Flex Mode layout when the OS (e.g. Samsung One UI Flex Mode Panel)
 * occupies the bottom half with system media controls and resizes the app to the top half:
 * - Left:  High-res Album artwork (ARGB_8888 + optional cover music reaction)
 * - Right: Synchronized / plain song lyrics only (clean, distraction-free)
 */
@Composable
fun FlexTopHalfPlayerUI(
    modifier: Modifier = Modifier,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val queue = player.queue ?: return
    val song = queue.currentSong
    val onlineLyricsEnabled by Preferences.onlineLyricsEnabled.state
    val coverMusicReaction by Preferences.coverMusicReaction.state
    val lyricsRepoVersion by OnlineLyricsRepository.version.collectAsState()
    val isUiActive = LocalUiActive.current
    val isCoverReactionActive = isUiActive && coverMusicReaction && !player.pause

    DisposableEffect(isCoverReactionActive) {
        AudioLabManager.setCoverReactionActive(isCoverReactionActive)
        onDispose {
            AudioLabManager.setCoverReactionActive(false)
        }
    }

    var showLyricsSearchDialog by remember { mutableStateOf(false) }
    var resolvedLyrics by remember(song.uniqueKey) {
        mutableStateOf(OnlineLyricsRepository.peekCached(song))
    }
    var isFetchingLyrics by remember(song.uniqueKey) { mutableStateOf(false) }

    LaunchedEffect(song.uniqueKey, onlineLyricsEnabled, lyricsRepoVersion) {
        val peeked = OnlineLyricsRepository.peekCached(song)
        resolvedLyrics = peeked
        val allowFetch = onlineLyricsEnabled
        val needsResolve = when {
            peeked.lyrics == null -> true
            peeked.lyrics !is Lyrics.Synchronized && !peeked.isFromOnlineCache && allowFetch -> true
            else -> false
        }
        if (needsResolve) {
            isFetchingLyrics = peeked.lyrics == null && allowFetch
            try {
                resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = allowFetch)
            } finally {
                isFetchingLyrics = false
            }
        } else {
            isFetchingLyrics = false
        }
    }

    if (showLyricsSearchDialog) {
        OnlineLyricsSearchDialog(
            song = song,
            hasCustomLink = resolvedLyrics.isFromOnlineCache,
            currentProvider = resolvedLyrics.provider,
            isCurrentSynced = resolvedLyrics.lyrics is Lyrics.Synchronized,
            onDismiss = { showLyricsSearchDialog = false },
            onLinked = { linked ->
                resolvedLyrics = linked
                showLyricsSearchDialog = false
            },
            onCleared = {
                cs.launch {
                    OnlineLyricsRepository.clearLink(song)
                    resolvedLyrics = OnlineLyricsRepository.resolveLyrics(song, allowOnlineFetch = false)
                    showLyricsSearchDialog = false
                }
            },
        )
    }

    Row(
        modifier = modifier
            .fillMaxSize()
            .windowInsetsPadding(
                WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal)
            )
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Left: Album Cover
        BoxWithConstraints(
            modifier = Modifier
                .weight(0.42f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            val coverSize = minOf(maxWidth, maxHeight).coerceAtLeast(0.dp)
            CoverOrLyrics(
                modifier = Modifier.size(coverSize),
                song = song,
                shape = RoundedCornerShape(18.dp),
                elevation = 12.dp,
                isFull = false,
                musicReactionActive = isCoverReactionActive,
            )
        }

        // Right: Song Lyrics only
        Box(
            modifier = Modifier
                .weight(0.58f)
                .fillMaxHeight(),
            contentAlignment = Alignment.Center,
        ) {
            PlayerLyricsPanel(
                modifier = Modifier.fillMaxSize(),
                song = song,
                player = player,
                resolved = resolvedLyrics,
                isLoading = isFetchingLyrics,
                focusMode = true,
                onSearchManual = { showLyricsSearchDialog = true },
            )
        }
    }
}