package io.github.felipepf.semifusa.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.AppState
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.audio.SleepTimer
import io.github.felipepf.semifusa.data.*
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.time.LocalDate
import java.time.LocalTime
import java.util.Locale
import kotlin.random.Random

@Immutable
private data class HomeComputedData(
    val recentSongs: List<Song>,
    val topAlbums: List<Album>,
    val monthlyStats: ListeningStatsSummary?,
)

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeUI(
    library: Library?,
    player: PlayerController,
    openSettings: () -> Unit,
    onOpenPlayer: () -> Unit,
    onOpenPlaylistsInLibrary: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val cs = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val statsVersion by ListeningStatsManager.version.collectAsState()
    val userPlaylists by PlaylistManager.playlists.collectAsState()
    var discoverSeedOffset by remember { mutableIntStateOf(0) }
    var inspectingAlbum by remember { mutableStateOf<Album?>(null) }
    var showSleepTimerDialog by remember { mutableStateOf(false) }
    val sleepTimerState by SleepTimer.state.collectAsState()

    if (showSleepTimerDialog) {
        SleepTimerDialog(onDismissRequest = { showSleepTimerDialog = false })
    }

    val queueController = remember(cs, library, player) {
        if (library != null) {
            SongQueueController(
                cs,
                library,
                library.songs.map { it.uniqueKey },
                player,
            ) {}
        } else null
    }

    inspectingAlbum?.let { album ->
        val albumSongs = library?.songsByAlbum?.get(album).orEmpty()
        AlbumDetailsDialog(
            album = album,
            songs = albumSongs,
            onDismiss = { inspectingAlbum = null },
            onPlay = if (queueController != null && albumSongs.isNotEmpty()) {
                { shuffle ->
                    queueController.playSongs(
                        albumSongs,
                        if (shuffle) null else albumSongs.firstOrNull(),
                        shuffle = shuffle,
                    )
                    onOpenPlayer()
                }
            } else null,
        )
    }

    val songByPath = remember(library) {
        if (library == null) emptyMap()
        else HashMap<String, Song>(library.songs.size).apply {
            for (s in library.songs) {
                put(s.file.toString(), s)
            }
        }
    }

    val homeData by produceState<HomeComputedData?>(
        initialValue = null,
        key1 = library,
        key2 = statsVersion,
    ) {
        val lib = library
        if (lib == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val recentKeys = ListeningStatsManager.getRecentSongKeys(limit = 14)
            val recentSongs = recentKeys.mapNotNull { songByPath[it] }

            val monthly = if (ListeningStatsManager.getEventCount() > 0) {
                ListeningStatsManager.computeSummary(StatsPeriod.MONTHLY, Locale.getDefault())
            } else null

            val topAlbums = if (monthly != null && monthly.topAlbums.isNotEmpty()) {
                val seen = HashSet<AlbumKey>()
                monthly.topAlbums.mapNotNull { stat ->
                    val album = songByPath[stat.sampleSongKey]?.album
                        ?: lib.albums.firstOrNull {
                            it.title.equals(stat.album, ignoreCase = true) &&
                                it.artist.name.equals(stat.artist, ignoreCase = true)
                        }
                    if (album != null && seen.add(album.uniqueKey)) album else null
                }.take(10)
            } else {
                emptyList()
            }

            HomeComputedData(
                recentSongs = recentSongs,
                topAlbums = topAlbums,
                monthlyStats = monthly,
            )
        }
    }

    val uiActive = LocalUiActive.current
    var currentHour by remember { mutableIntStateOf(LocalTime.now().hour) }
    var todayEpoch by remember { mutableLongStateOf(LocalDate.now().toEpochDay()) }
    LaunchedEffect(uiActive) {
        if (uiActive) {
            currentHour = LocalTime.now().hour
            todayEpoch = LocalDate.now().toEpochDay()
        }
    }

    val discoverAlbums = remember(library, todayEpoch, discoverSeedOffset) {
        val lib = library ?: return@remember emptyList()
        val daySeed = todayEpoch + discoverSeedOffset * 997L
        val rng = Random(daySeed)
        if (lib.albums.size <= 10) {
            lib.albums.shuffled(rng)
        } else {
            lib.albums.shuffled(rng).take(10)
        }
    }

    val greetingRes = when (currentHour) {
        in 5..11 -> Res.string.home_greeting_morning
        in 12..17 -> Res.string.home_greeting_afternoon
        in 18..22 -> Res.string.home_greeting_evening
        else -> Res.string.home_greeting_night
    }

    val greetingText = stringResource(greetingRes)
    val userName by Preferences.userName.state
    val appLanguageTag by Preferences.appLanguage.state
    val quoteLocale = remember(appLanguageTag) {
        if (appLanguageTag.isNotBlank()) Locale.forLanguageTag(appLanguageTag) else Locale.getDefault()
    }

    val topSafeInset = WindowInsets.statusBars
        .union(WindowInsets.displayCutout)
        .only(WindowInsetsSides.Top)
        .asPaddingValues()
        .calculateTopPadding()

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            top = topSafeInset + 8.dp,
            bottom = 136.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        // 1. Dynamic Greeting + Quick Tool Shortcuts
        item(key = "home_header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    TerminalGreetingText(
                        greeting = greetingText,
                        userName = userName,
                    )
                    if (library != null) {
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = stringResource(
                                Res.string.home_library_summary,
                                library.songs.size,
                                library.albums.size,
                                library.artists.size,
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    HomeHeaderIconButton(
                        icon = if (sleepTimerState.isRunning) Icons.Default.HourglassTop else Icons.Default.Snooze,
                        contentDescription = stringResource(Res.string.sleep_timer),
                        highlighted = sleepTimerState.isRunning,
                        onClick = { showSleepTimerDialog = true },
                    )
                    HomeHeaderIconButton(
                        icon = Icons.Default.Settings,
                        contentDescription = stringResource(Res.string.settings),
                        onClick = openSettings,
                    )
                }
            }
        }

        // 1.5. Daily Quote Card (rotates automatically every 12 hours: 00:00 and 12:00)
        item(key = "home_daily_quote") {
            val quoteSlot = todayEpoch * 2L + (currentHour / 12L)
            val quote = remember(quoteSlot) { DailyQuotes.quoteOfTheDay(quoteSlot) }
            val quoteText = quote.localizedText(quoteLocale)
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.38f),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.30f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(IntrinsicSize.Min)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .fillMaxHeight()
                            .clip(CircleShape)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.72f))
                    )
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = "“$quoteText”",
                            style = MaterialTheme.typography.bodyMedium.copy(
                                fontStyle = FontStyle.Italic,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "— ${quote.author}",
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                            color = MaterialTheme.colorScheme.primary,
                            textAlign = TextAlign.End,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // 2. Quick-Start Action Strip (Shuffle All, Surprise Mix, Playlists)
        if (library != null && library.songs.isNotEmpty()) {
            item(key = "home_quick_actions") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    HomeQuickActionCard(
                        icon = Icons.Default.Shuffle,
                        label = stringResource(Res.string.home_action_shuffle_all),
                        accent = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            queueController?.playSongs(library.songs, null, shuffle = true)
                            onOpenPlayer()
                        },
                    )
                    HomeQuickActionCard(
                        icon = Icons.Default.AutoAwesome,
                        label = stringResource(Res.string.home_action_surprise),
                        accent = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.weight(1f),
                        onClick = {
                            val randomAlbum = library.albums.randomOrNull()
                            val albumSongs = randomAlbum?.let { library.songsByAlbum[it] }.orEmpty()
                            if (albumSongs.isNotEmpty()) {
                                queueController?.playSongs(albumSongs, albumSongs.first(), shuffle = false)
                                onOpenPlayer()
                            }
                        },
                    )
                    HomeQuickActionCard(
                        icon = Icons.AutoMirrored.Filled.PlaylistPlay,
                        label = stringResource(Res.string.main_menu_playlists),
                        accent = MaterialTheme.colorScheme.tertiary,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenPlaylistsInLibrary,
                    )
                }
            }
        }

        // 3. Listening Pulse Banner (when user has monthly stats)
        val monthly = homeData?.monthlyStats
        if (monthly != null && monthly.totalPlays > 0) {
            item(key = "home_listening_pulse") {
                val mins = (monthly.totalDurationMs / 60_000L).coerceAtLeast(1L)
                val timeLabel = if (mins >= 60L) "${mins / 60L}h ${mins % 60L}m" else "${mins}m"
                Surface(
                    onClick = { AppState.openStats.value = true },
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column {
                            Text(
                                text = stringResource(Res.string.home_monthly_pulse),
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Spacer(Modifier.height(2.dp))
                            Text(
                                text = stringResource(
                                    Res.string.home_monthly_pulse_detail,
                                    timeLabel,
                                    monthly.totalPlays,
                                ),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (monthly.currentStreakDays > 0) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalFireDepartment,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(15.dp),
                                    )
                                    Text(
                                        text = "${monthly.currentStreakDays}d",
                                        style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // 5. Recently Played Carousel
        val recentSongs = homeData?.recentSongs.orEmpty()
        if (recentSongs.isNotEmpty()) {
            item(key = "home_recent_section") {
                Column {
                    HomeSectionTitle(
                        title = stringResource(Res.string.home_recently_played),
                        icon = Icons.Default.History,
                    )
                    Spacer(Modifier.height(10.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        items(recentSongs, key = { "recent:${it.file}" }) { song ->
                            val tint = song.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
                            Column(
                                modifier = Modifier
                                    .width(114.dp)
                                    .combinedClickable(
                                        onClick = {
                                            queueController?.play(song, shuffle = false)
                                            onOpenPlayer()
                                        },
                                        onLongClick = {
                                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                            inspectingAlbum = song.album
                                        },
                                    ),
                            ) {
                                AlbumCover(
                                    cover = song.cover,
                                    modifier = Modifier.size(114.dp),
                                    shape = RoundedCornerShape(14.dp),
                                    elevation = 8.dp,
                                    shadowColor = tint,
                                    physicalBorder = true,
                                )
                                Spacer(Modifier.height(8.dp))
                                Text(
                                    text = song.title,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = song.artist.name,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }
            }
        }

        // 6. Most Played Albums (when available)
        val topAlbums = homeData?.topAlbums.orEmpty()
        if (topAlbums.isNotEmpty() && library != null) {
            item(key = "home_top_albums") {
                Column {
                    HomeSectionTitle(
                        title = stringResource(Res.string.home_top_albums),
                        icon = Icons.Default.Star,
                    )
                    Spacer(Modifier.height(10.dp))
                    HomeAlbumCarousel(
                        albums = topAlbums,
                        library = library,
                        onPlayAlbum = { albumSongs ->
                            queueController?.playSongs(albumSongs, albumSongs.first(), shuffle = false)
                            onOpenPlayer()
                        },
                        onInspectAlbum = { album ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            inspectingAlbum = album
                        },
                    )
                }
            }
        }

        // 7. Rediscover / Daily Spotlight Albums (with refresh button!)
        if (discoverAlbums.isNotEmpty() && library != null) {
            item(key = "home_discover_albums") {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Explore,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = stringResource(Res.string.home_rediscover),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        IconButton(
                            onClick = { discoverSeedOffset++ },
                            modifier = Modifier.size(32.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = stringResource(Res.string.home_refresh_picks),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    HomeAlbumCarousel(
                        albums = discoverAlbums,
                        library = library,
                        onPlayAlbum = { albumSongs ->
                            queueController?.playSongs(albumSongs, albumSongs.first(), shuffle = false)
                            onOpenPlayer()
                        },
                        onInspectAlbum = { album ->
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            inspectingAlbum = album
                        },
                    )
                }
            }
        }

        // 8. Quick Playlists Shelf (if user has playlists)
        if (userPlaylists.isNotEmpty() && library != null) {
            item(key = "home_playlists_shelf") {
                Column {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.PlaylistPlay,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Text(
                                text = stringResource(Res.string.main_menu_playlists),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            )
                        }
                        TextButton(onClick = onOpenPlaylistsInLibrary) {
                            Text(stringResource(Res.string.home_see_all))
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 20.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(userPlaylists, key = { "home_pl:${it.file}" }) { pl ->
                            val resolved = remember(pl, songByPath) { pl.songFilePaths.mapNotNull { songByPath[it] } }
                            val plCover = remember(pl, songByPath, resolved) {
                                pl.coverSongPath?.let { songByPath[it]?.cover }
                                    ?: resolved.firstOrNull { it.cover != null }?.cover
                            }
                            Surface(
                                onClick = {
                                    if (resolved.isNotEmpty()) {
                                        queueController?.playSongs(resolved, resolved.first(), shuffle = false)
                                        onOpenPlayer()
                                    } else {
                                        onOpenPlaylistsInLibrary()
                                    }
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
                                modifier = Modifier.width(172.dp),
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    if (plCover != null) {
                                        AlbumCover(
                                            cover = plCover,
                                            modifier = Modifier.size(40.dp),
                                            shape = RoundedCornerShape(10.dp),
                                            elevation = 3.dp,
                                        )
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f), CircleShape),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PlayArrow,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = pl.name,
                                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = stringResource(Res.string.playlist_songs_count, resolved.size),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeHeaderIconButton(
    icon: ImageVector,
    contentDescription: String,
    highlighted: Boolean = false,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (highlighted) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
        } else {
            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.48f)
        },
        border = BorderStroke(
            1.dp,
            if (highlighted) MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f),
        ),
        modifier = Modifier.size(38.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (highlighted) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

@Composable
private fun HomeQuickActionCard(
    icon: ImageVector,
    label: String,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        color = accent.copy(alpha = 0.14f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.32f)),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HomeSectionTitle(
    title: String,
    icon: ImageVector,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeAlbumCarousel(
    albums: List<Album>,
    library: Library,
    onPlayAlbum: (List<Song>) -> Unit,
    onInspectAlbum: (Album) -> Unit,
) {
    LazyRow(
        contentPadding = PaddingValues(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        items(albums, key = { "home_alb:${it.artist.name}:${it.title}" }) { album ->
            val albumSongs = library.songsByAlbum[album].orEmpty()
            val formatLabel = remember(albumSongs) { resolveAlbumFormatLabel(albumSongs) }
            val tint = album.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
            Column(
                modifier = Modifier
                    .width(136.dp)
                    .combinedClickable(
                        onClick = {
                            if (albumSongs.isNotEmpty()) onPlayAlbum(albumSongs)
                        },
                        onLongClick = { onInspectAlbum(album) },
                    ),
            ) {
                AlbumCover(
                    cover = album.cover,
                    modifier = Modifier.size(136.dp),
                    shape = RoundedCornerShape(14.dp),
                    elevation = 10.dp,
                    shadowColor = tint,
                    physicalBorder = true,
                    fullResolutionSource = albumSongs.firstOrNull(),
                    matchScreenPixels = true,
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = album.title,
                    style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = album.artist.name,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    if (formatLabel != null) {
                        AudioFormatMicroBadge(formatLabel)
                    }
                }
            }
        }
    }
}

@Composable
private fun TerminalGreetingText(
    greeting: String,
    userName: String,
) {
    val uiActive = LocalUiActive.current
    val cleanName = remember(userName) { userName.trim() }
    val targets = remember(greeting, cleanName) {
        if (cleanName.isNotEmpty()) listOf(greeting, cleanName) else listOf(greeting)
    }

    var displayedText by remember(targets) { mutableStateOf(greeting) }
    var cursorVisible by remember { mutableStateOf(true) }

    LaunchedEffect(uiActive) {
        if (!uiActive) {
            cursorVisible = true
            return@LaunchedEffect
        }
        while (true) {
            delay(530L)
            cursorVisible = !cursorVisible
        }
    }

    LaunchedEffect(targets, uiActive) {
        if (!uiActive) {
            displayedText = targets.first()
            return@LaunchedEffect
        }
        var index = 0
        while (true) {
            val target = targets[index]
            // Type character by character
            for (i in 1..target.length) {
                displayedText = target.substring(0, i)
                delay(75L)
            }
            // Hold full text
            delay(2500L)
            // Erase character by character
            for (i in target.length - 1 downTo 0) {
                displayedText = target.substring(0, i)
                delay(45L)
            }
            delay(320L)
            index = (index + 1) % targets.size
        }
    }

    val textColor = MaterialTheme.colorScheme.onSurface
    val cursorColor = MaterialTheme.colorScheme.primary
    val annotated = buildAnnotatedString {
        withStyle(SpanStyle(color = textColor)) {
            append(displayedText)
        }
        withStyle(
            SpanStyle(
                color = if (cursorVisible) cursorColor else Color.Transparent,
                fontWeight = FontWeight.Bold,
            )
        ) {
            append("_")
        }
    }

    Text(
        text = annotated,
        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold),
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}
