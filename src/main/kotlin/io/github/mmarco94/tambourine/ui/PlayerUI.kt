package io.github.mmarco94.tambourine.ui

import android.content.ContentUris
import android.media.AudioFormat
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.mmarco94.tambourine.AppContextHolder
import io.github.mmarco94.tambourine.audio.PlayerController
import io.github.mmarco94.tambourine.audio.Position
import io.github.mmarco94.tambourine.audio.SongDecoder
import io.github.mmarco94.tambourine.data.RepeatMode
import io.github.mmarco94.tambourine.data.Song
import io.github.mmarco94.tambourine.data.SongKey
import io.github.mmarco94.tambourine.data.SongQueue
import io.github.mmarco94.tambourine.generated.resources.*
import io.github.mmarco94.tambourine.playerController
import io.github.mmarco94.tambourine.utils.*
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
    selectedPanel: Panel? = null,
    selectPanel: ((Panel) -> Unit)? = null,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val queue = player.queue
    val song = queue?.currentSong
    val albumCoverStyle by Preferences.albumCoverStyle.state
    val isFullCover = albumCoverStyle == AlbumCoverStyle.FULL
    val shouldMoveControlsToBottom = large && selectedPanel != null && selectPanel != null
    BoxWithConstraints {
        val totalHeight = this@BoxWithConstraints.maxHeight
        val totalWidth = this@BoxWithConstraints.maxWidth
        if (song == null) {
            Column(Modifier.statusBarsPadding()) {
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
                if (isFullCover) Modifier.fillMaxSize() else Modifier.fillMaxSize().statusBarsPadding(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = if (large) Arrangement.Top else Arrangement.Center,
            ) {
                if (totalHeight > ALBUM_COVER_MIN_TOTAL_HEIGHT) {
                    if (large) {
                        // In unfolded mode, the cover height matches totalWidth (1:1 square)
                        // bounded by remaining space so it never clips or overlaps controls
                        val maxCoverHeight = (totalHeight - 290.dp).coerceAtLeast(200.dp)
                        val unfoldedCoverHeight = totalWidth.coerceAtMost(maxCoverHeight)
                        Box(
                            Modifier.fillMaxWidth().height(unfoldedCoverHeight),
                            contentAlignment = if (isFullCover) Alignment.BottomCenter else Alignment.Center
                        ) {
                            if (isFullCover) {
                                CoverOrLyrics(
                                    modifier = Modifier.fillMaxSize(),
                                    song = song,
                                    showLyrics = showLyrics,
                                    isFull = true,
                                )
                            } else {
                                CoverOrLyrics(
                                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxHeight(),
                                    song = song,
                                    showLyrics = showLyrics,
                                    isFull = false,
                                )
                            }
                        }
                    } else {
                        if (!isFullCover) {
                            val topSpacerHeight = 24.dp + 40.dp * TOP_SPACER_HEIGHT_EXPANSION.percent(totalHeight)
                            Spacer(Modifier.height(topSpacerHeight))
                        }
                        Box(
                            Modifier.weight(3f).fillMaxWidth(),
                            contentAlignment = if (isFullCover) Alignment.BottomCenter else Alignment.Center
                        ) {
                            if (isFullCover) {
                                CoverOrLyrics(
                                    modifier = Modifier.fillMaxSize(),
                                    song = song,
                                    showLyrics = showLyrics,
                                    isFull = true,
                                )
                            } else {
                                val coverWeight = 1f - ALBUM_COVER_HEIGHT_COLLAPSE.percent(totalHeight) * .5f
                                CoverOrLyrics(
                                    modifier = Modifier.padding(horizontal = 16.dp).fillMaxHeight(coverWeight),
                                    song = song,
                                    showLyrics = showLyrics,
                                    isFull = false,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(if (large) 16.dp else 24.dp))
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).then(if (large) Modifier.weight(1f) else Modifier),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    key(song.uniqueKey) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee()
                        )
                    }
                    Spacer(Modifier.height(if (large) 4.dp else 8.dp))
                    SingleLineText(song.album.title, style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(if (large) 2.dp else 4.dp))
                    SingleLineText(song.album.artist.name, style = MaterialTheme.typography.titleMedium)
                    if (song.date != null) {
                        Spacer(Modifier.height(if (large) 2.dp else 4.dp))
                        SingleLineText(song.date.toString(), style = MaterialTheme.typography.titleSmall)
                    }
                    Spacer(Modifier.height(if (large) 16.dp else 24.dp))

                    Column(Modifier.widthIn(max = 480.dp)) {
                        Seeker(Modifier, player, song)
                        SeekerTime(Modifier, player, song)
                    }

                    if (!shouldMoveControlsToBottom) {
                        Spacer(Modifier.height(24.dp))
                        PlaybackControlsRow(
                            cs = cs,
                            player = player,
                            queue = queue,
                            song = song,
                            showLyrics = showLyrics,
                            setShowLyrics = setShowLyrics,
                            largeControls = false,
                        )
                        Spacer(Modifier.height(24.dp))
                        VolumeSlider(player)
                    } else {
                        Spacer(Modifier.weight(1f))
                        PlaybackControlsRow(
                            cs = cs,
                            player = player,
                            queue = queue,
                            song = song,
                            showLyrics = showLyrics,
                            setShowLyrics = setShowLyrics,
                            largeControls = true,
                        )
                        Spacer(Modifier.weight(1f))
                        Spacer(Modifier.height(60.dp))
                    }
                }

                if (!large) {
                    Spacer(Modifier.height(24.dp))
                    val bottomSpacerWeight = BOTTOM_SPACER_HEIGHT_EXPANSION.percent(totalHeight)
                    if (bottomSpacerWeight > 0) {
                        Spacer(Modifier.weight(bottomSpacerWeight))
                    }
                }
            }

            if (shouldMoveControlsToBottom) {
                PlayerBottomBar(
                    selectedPanel = selectedPanel!!,
                    selectPanel = selectPanel!!,
                    openSettings = openSettings,
                    closeApp = closeApp,
                    player = player,
                    modifier = Modifier.align(Alignment.BottomCenter)
                )
            }

            if (showToolbar && !shouldMoveControlsToBottom) {
                AppToolbar(
                    openSettings = openSettings,
                    closeApp = closeApp,
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding()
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
    song: Song,
    showLyrics: Boolean,
    setShowLyrics: (Boolean) -> Unit,
    largeControls: Boolean = false,
) {
    val playPauseSize = if (largeControls) 60.dp else 48.dp
    val playPauseIconSize = if (largeControls) 54.dp else 48.dp
    val skipSize = if (largeControls) 48.dp else 40.dp
    val skipIconSize = if (largeControls) 38.dp else 24.dp
    val modeSize = if (largeControls) 44.dp else 40.dp
    val modeIconSize = if (largeControls) 32.dp else 24.dp
    val outerSpacing = if (largeControls) 20.dp else 16.dp
    val innerSpacing = if (largeControls) 12.dp else 8.dp
    val lyricsOffset = if (largeControls) 64.dp else 56.dp

    Row(verticalAlignment = Alignment.CenterVertically) {
        if (song.lyrics != null) {
            Spacer(Modifier.width(lyricsOffset))
        }
        ShuffleIcon(
            cs = cs,
            queue = queue,
            size = modeSize,
            iconModifier = Modifier.size(modeIconSize),
        )
        Spacer(Modifier.width(outerSpacing))
        PlayerIcon(
            cs = cs,
            icon = Icons.Default.SkipPrevious,
            label = stringResource(Res.string.action_go_to_previous_song),
            size = skipSize,
            iconModifier = Modifier.size(skipIconSize),
        ) {
            player.transformQueue { queue ->
                queue?.previous() to Position.Beginning
            }
            player.play()
        }
        Spacer(Modifier.width(innerSpacing))
        PlayerIcon(
            cs = cs,
            icon = if (player.pause) Icons.Default.PlayArrow else Icons.Default.Pause,
            label = stringResource(if (player.pause) Res.string.action_play else Res.string.action_pause),
            iconModifier = Modifier.size(playPauseIconSize),
            size = playPauseSize,
        ) {
            if (player.pause) {
                player.play()
            } else {
                player.pause()
            }
        }
        Spacer(Modifier.width(innerSpacing))
        PlayerIcon(
            cs = cs,
            icon = Icons.Default.SkipNext,
            label = stringResource(Res.string.action_go_to_next_song),
            size = skipSize,
            iconModifier = Modifier.size(skipIconSize),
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
        if (song.lyrics != null) {
            Spacer(Modifier.width(outerSpacing))
            LyricsIcon(
                cs = cs,
                showLyrics = showLyrics,
                size = modeSize,
                iconModifier = Modifier.size(modeIconSize),
            ) { setShowLyrics(!showLyrics) }
        }
    }
}

@Composable
private fun PlayerBottomBar(
    selectedPanel: Panel,
    selectPanel: (Panel) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    player: PlayerController,
    modifier: Modifier = Modifier,
) {
    val useSystemDecorations by Preferences.useSystemDecorations.state
    var showVolumePopup by remember { mutableStateOf(false) }
    val level = player.level
    val volumeIcon = when {
        level == 0f -> Icons.AutoMirrored.Filled.VolumeOff
        level < 0.5f -> Icons.AutoMirrored.Filled.VolumeDown
        else -> Icons.AutoMirrored.Filled.VolumeUp
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 6.dp)
            .navigationBarsPadding(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            IconButton(
                onClick = { selectPanel(Panel.LIBRARY) },
                modifier = Modifier.background(
                    color = if (selectedPanel == Panel.LIBRARY) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    shape = CircleShape
                )
            ) {
                Icon(
                    Icons.Default.Home,
                    stringResource(Res.string.main_menu_library),
                    tint = if (selectedPanel == Panel.LIBRARY) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
            IconButton(
                onClick = { selectPanel(Panel.QUEUE) },
                modifier = Modifier.background(
                    color = if (selectedPanel == Panel.QUEUE) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                    shape = CircleShape
                )
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.QueueMusic,
                    stringResource(Res.string.main_menu_queue),
                    tint = if (selectedPanel == Panel.QUEUE) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                )
            }
            Box {
                IconButton(
                    onClick = { showVolumePopup = !showVolumePopup },
                    modifier = Modifier.background(
                        color = if (showVolumePopup) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface.copy(alpha = 0.5f),
                        shape = CircleShape
                    )
                ) {
                    Icon(
                        volumeIcon,
                        stringResource(Res.string.settings_audio),
                        tint = if (showVolumePopup) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                    )
                }
                DropdownMenu(
                    expanded = showVolumePopup,
                    onDismissRequest = { showVolumePopup = false },
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            text = "${(level * 100).roundToInt()}%",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        VolumeSlider(player)
                    }
                }
            }
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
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
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun CoverOrLyrics(
    modifier: Modifier,
    song: Song,
    showLyrics: Boolean,
    isFull: Boolean = false,
) {
    val cs = rememberCoroutineScope()
    Box(
        modifier = modifier,
        contentAlignment = if (isFull) Alignment.BottomCenter else Alignment.Center
    ) {
        val containerShape = if (isFull) {
            RectangleShape
        } else {
            MaterialTheme.shapes.large
        }
        val elevation = if (isFull) 0.dp else 16.dp
        AlbumContainer(
            modifier = if (isFull) Modifier.fillMaxSize() else Modifier.fillMaxHeight(),
            shape = containerShape,
            elevation = elevation,
            aspectRatio = if (isFull) null else 1f,
        ) {
            FadeIn(
                targetState = song.cover to song,
                contentKey = { (cover, _) -> cover },
                duration = 300.milliseconds,
            ) { (cover, song) ->
                val lyricsSong = (if (showLyrics) song else null)
                val hasLyrics = lyricsSong?.lyrics != null
                val lyricToNormal by animateFloatAsState(if (hasLyrics) 1f else 0f)
                val blur = 16.dp * lyricToNormal
                val paper = 0.075f * lyricToNormal
                val saturation by animateFloatAsState(if (hasLyrics) 0.6f else 1f)
                val baseColor = song.cover?.colorPalette?.first() ?: TambourineTheme.getDefaultScheme().primary
                val bgColor = remember(baseColor) {
                    baseColor.hsb().makeContrasty().color
                }
                val bgColorAnimated by animateColorAsState(
                    bgColor.copy(if (cover == null) 1f else if (hasLyrics) 0.75f else 0f)
                )
                val contentColor by animateColorAsState(
                    bgColor.hsb().contrast().color
                )
                Box(Modifier.fillMaxSize()) {
                    AlbumCoverContent(
                        cover,
                        colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(saturation) }),
                        fullResolutionSource = if (lyricToNormal < 1f) song else null,
                        alignment = if (isFull) Alignment.BottomCenter else Alignment.Center,
                        modifier = Modifier.paperNoise(baseBgColor = bgColorAnimated, strength = paper).blur(blur)
                            .fillMaxSize(),
                    )
                    Crossfade(lyricsSong) { lyricsSong ->
                        if (lyricsSong?.lyrics != null) {
                            val player = playerController.current
                            CompositionLocalProvider(LocalContentColor provides contentColor) {
                                LyricsComposable(
                                    lyricsSong.lyrics,
                                    getPosition = { transform ->
                                        var pos by remember { mutableStateOf(transform(ZERO)) }
                                        player.ObservePosition {
                                            if (player.queue?.currentSongKey == lyricsSong.uniqueKey) {
                                                pos = transform(it)
                                            }
                                        }
                                        pos
                                    },
                                    setPosition = { position ->
                                        cs.launch {
                                            player.transformQueue { queue ->
                                                if (queue?.currentSongKey == lyricsSong.uniqueKey) {
                                                    queue to Position.Specific(position)
                                                } else
                                                    queue to Position.Current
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun Seeker(
    modifier: Modifier,
    player: PlayerController,
    song: Song
) {
    val cs = rememberCoroutineScope()
    var seeking by remember { mutableStateOf(false) }
    val maxMs = song.length.toFloat(DurationUnit.MILLISECONDS).coerceAtLeast(1f)
    var currentMs by remember(song.length, player) {
        mutableFloatStateOf(player.position(Clock.System.now()).toFloat(DurationUnit.MILLISECONDS).coerceIn(0f, maxMs))
    }
    player.ObservePosition {
        if (!seeking) {
            currentMs = it.toFloat(DurationUnit.MILLISECONDS).coerceIn(0f, maxMs)
        }
    }
    Slider(
        modifier = modifier,
        value = currentMs.coerceIn(0f, maxMs),
        valueRange = 0f..maxMs,
        onValueChange = {
            currentMs = it
            val newPosition = it.roundToInt().milliseconds
            val startSeek = !seeking
            seeking = true
            cs.launch {
                if (startSeek) {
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
        },
        onValueChangeFinished = {
            seeking = false
            cs.launch {
                player.endSeek()
            }
        },
        track = { pos ->
            var mousePositionX by remember { mutableStateOf<Float?>(null) }
            WaveformUI(
                modifier = Modifier.fillMaxWidth().pointerInput(Unit) {
                    awaitPointerEventScope {
                        while (true) {
                            val e = awaitPointerEvent(PointerEventPass.Initial)
                            if (e.type == PointerEventType.Move) {
                                mousePositionX = e.changes.last().position.x
                            } else if (e.type == PointerEventType.Exit) {
                                mousePositionX = null
                            }
                        }
                    }
                },
                player = player,
                activePercent = { pos.value / pos.valueRange.endInclusive },
                mousePercent = mousePositionX?.let { p ->
                    { size -> p / size.width }
                },
            )
        },
        thumb = { }
    )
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
private val LOSSLESS_BLUE_COLOR = Color(0xFF38BDF8)
private val HIRES_GOLD_COLOR = Color(0xFFFFD54F)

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

    if (bitsPerSample == null || sampleRate == null || formatName == null) {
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

    if (bitsPerSample == null || sampleRate == null || formatName == null) {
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
    val audioSpecs by produceState(
        initialValue = audioSpecsCache[song.uniqueKey].orEmpty(),
        key1 = song.uniqueKey,
    ) {
        if (value.isEmpty()) {
            value = withContext(Dispatchers.IO) {
                resolveSongAudioSpecs(song)
            }
        }
    }
    Box(
        modifier.fillMaxWidth().padding(horizontal = 16.dp),
    ) {
        val songLength by rememberUpdatedState(song.length)
        val secondTimes by player.Position { pos ->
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
        val showAudioSpecs by Preferences.showAudioSpecs.state
        if (showAudioSpecs && audioSpecs.isNotEmpty()) {
            val defaultColor = LocalContentColor.current
            val annotatedSpecs = remember(audioSpecs, defaultColor) {
                buildAnnotatedString {
                    audioSpecs.forEachIndexed { index, segment ->
                        if (index > 0) {
                            withStyle(SpanStyle(color = defaultColor)) {
                                append(" • ")
                            }
                        }
                        val segmentColor = when (segment.tier) {
                            AudioQualityTier.BASIC -> defaultColor
                            AudioQualityTier.LOSSLESS -> LOSSLESS_BLUE_COLOR
                            AudioQualityTier.HIRES -> HIRES_GOLD_COLOR
                        }
                        withStyle(SpanStyle(color = segmentColor)) {
                            append(segment.text)
                        }
                    }
                }
            }
            Text(
                text = annotatedSpecs,
                style = style,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center,
                modifier = Modifier.align(Alignment.Center).padding(horizontal = 56.dp),
            )
        }
        SingleLineText(
            formatSeconds(secondTimes.second),
            style = style,
            modifier = Modifier.align(Alignment.CenterEnd),
        )
    }
}

private val waveformHeight = 32.dp
val fakeHeight = run {
    val seekerTrackHeight = 4.dp // See TrackHeight in Seeker.kt
    seekerTrackHeight / waveformHeight / 2.0
}

@Composable
private fun WaveformUI(
    modifier: Modifier,
    activePercent: Density.(Size) -> Float,
    mousePercent: (Density.(Size) -> Float)?,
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
        }, false, activePercent, mousePercent)
        SingleWaveformUI({
            val wf by player.DecodedSongData()
            Triple(
                wf?.analyzedFrames ?: 0L,
                wf?.waveformsPerChannel?.getOrNull(1) ?: wf?.waveformsPerChannel?.first(),
                wf?.maxAmplitude ?: 1.0
            )
        }, true, activePercent, mousePercent)
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun SingleWaveformUI(
    wfData: @Composable () -> Triple<Long, DoubleArray?, Double>,
    invert: Boolean,
    activePercent: Density.(Size) -> Float,
    mousePercent: (Density.(Size) -> Float)?,
) {
    // This is the most efficient way to do this. 10/10 would do again
    val animations = remember { mutableStateOf(DoubleArray(SongDecoder.WAVEFORM_SIZE)) }
    waveformAnimations(wfData, animations)
    val modifier = Modifier.fillMaxWidth().height(waveformHeight)
    Box {
        ActualWaveform(modifier, { animations.value }, invert, activePercent, INACTIVE_ALPHA, .8f, INACTIVE_ALPHA)
        val t = updateTransition(mousePercent)
        t.Crossfade(contentKey = { it == null }, animationSpec = spring(stiffness = Spring.StiffnessLow)) { mp ->
            if (mp != null) {
                ActualWaveform(modifier, { animations.value }, invert, mp, 0.6f, .8f, 0f)
            }
        }
    }
}

@Composable
private fun waveformAnimations(
    /**
     * A triple of:
     *  - "update counter", a number that should change every time the waveform changes
     *  - the waveform, as a double array. THIS IS mutable (that's why "update counter" is necessary)
     *  - the scale
     */
    wfData: @Composable () -> Triple<Long, DoubleArray?, Double>,
    animationStates: MutableState<DoubleArray>,
) {
    val wfdata = wfData()
    LaunchedEffect(wfdata.first, wfdata.second, wfdata.third) {
        val (_, wf, scale) = wfdata
        val safeScale = if (scale > 0.0) scale else 1.0
        animationStates.value = DoubleArray(SongDecoder.WAVEFORM_SIZE) { index ->
            val h = wf?.getOrZero(index)?.div(safeScale) ?: fakeHeight
            val baseHeight = fakeHeight / 2
            baseHeight + h * (1 - baseHeight)
        }
    }
}

@Composable
private fun ActualWaveform(
    modifier: Modifier,
    animatedWaveform: () -> DoubleArray,
    invert: Boolean,
    mousePercent: Density.(Size) -> Float,
    startAlpha: Float,
    activeAlpha: Float,
    endAlpha: Float,
) {
    val color = LocalContentColor.current
    Spectrometer(
        modifier,
        animatedWaveform,
        { ceil(it.width / 2.dp.toPx()).roundToInt() },
        linear = true,
        invert = invert,
        brush = { size ->
            val s = color.copy(alpha = startAlpha)
            val a = color.copy(alpha = activeAlpha)
            val e = color.copy(alpha = endAlpha)
            val mp = mousePercent(this, size)
            Brush.horizontalGradient(
                0f to s,
                mp to a,
                mp to e,
            )
        }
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
    val alpha by animateFloatAsState(if (active) 1f else INACTIVE_ALPHA)
    BigIconButton(size = size, {
        cs.launch {
            onClick()
        }
    }, enabled = enabled) {
        Icon(icon, label, iconModifier.padding(4.dp).alpha(alpha))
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