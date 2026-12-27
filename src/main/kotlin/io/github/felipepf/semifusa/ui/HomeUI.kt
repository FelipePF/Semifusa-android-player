package io.github.felipepf.semifusa.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
    val dustyAlbums: List<Album>,
    val monthlyStats: ListeningStatsSummary?,
    val weeklyActivity: List<ActivityBucket>,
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
            val recentKeys = ListeningStatsManager.getRecentSongKeys(limit = 15)
            val recentSongs = recentKeys.mapNotNull { songByPath[it] }

            val hasEvents = ListeningStatsManager.getEventCount() > 0
            val locale = Locale.getDefault()
            val monthly = if (hasEvents) {
                ListeningStatsManager.computeSummary(StatsPeriod.MONTHLY, locale)
            } else null
            val weeklyActivity = if (hasEvents) {
                ListeningStatsManager.computeSummary(StatsPeriod.WEEKLY, locale).activityBuckets
            } else emptyList()

            val topAlbums = if (monthly != null && monthly.topAlbums.isNotEmpty()) {
                val seen = HashSet<AlbumKey>()
                monthly.topAlbums.mapNotNull { stat ->
                    val album = songByPath[stat.sampleSongKey]?.album
                        ?: lib.albums.firstOrNull {
                            it.title.equals(stat.album, ignoreCase = true) &&
                                it.artist.name.equals(stat.artist, ignoreCase = true)
                        }
                    if (album != null && seen.add(album.uniqueKey)) album else null
                }.take(12)
            } else {
                emptyList()
            }

            // "Dusty on the shelf": never-played albums first (daily shuffle), then albums not played in 30+ days
            val dustyAlbums = if (hasEvents && lib.albums.isNotEmpty()) {
                val lastPlayedBySong = ListeningStatsManager.getLastPlayedTimestampBySong()
                val topKeys = topAlbums.mapTo(HashSet(topAlbums.size)) { it.uniqueKey }
                val thirtyDaysAgoMs = System.currentTimeMillis() - 30L * 24L * 60L * 60L * 1000L
                val neverPlayed = ArrayList<Album>()
                val longUnplayed = ArrayList<Pair<Album, Long>>()

                for (album in lib.albums) {
                    if (album.uniqueKey in topKeys) continue
                    val songs = lib.songsByAlbum[album].orEmpty()
                    if (songs.isEmpty()) continue
                    var latestPlay = -1L
                    for (s in songs) {
                        val ts = lastPlayedBySong[s.file.toString()]
                        if (ts != null && ts > latestPlay) latestPlay = ts
                    }
                    if (latestPlay < 0L) {
                        neverPlayed.add(album)
                    } else if (latestPlay < thirtyDaysAgoMs) {
                        longUnplayed.add(album to latestPlay)
                    }
                }

                val dayRng = Random(LocalDate.now().toEpochDay() * 31L + 7L)
                neverPlayed.shuffle(dayRng)
                longUnplayed.sortBy { it.second }

                val combined = ArrayList<Album>(12)
                for (a in neverPlayed) {
                    if (combined.size >= 12) break
                    combined.add(a)
                }
                for ((a, _) in longUnplayed) {
                    if (combined.size >= 12) break
                    combined.add(a)
                }
                combined
            } else {
                emptyList()
            }

            HomeComputedData(
                recentSongs = recentSongs,
                topAlbums = topAlbums,
                dustyAlbums = dustyAlbums,
                monthlyStats = monthly,
                weeklyActivity = weeklyActivity,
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
        if (lib.albums.size <= 12) {
            lib.albums.shuffled(rng)
        } else {
            lib.albums.shuffled(rng).take(12)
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
                        icon = if (sleepTimerState.isRunning) TerminalIcons.Hourglass else TerminalIcons.Snooze,
                        contentDescription = stringResource(Res.string.sleep_timer),
                        highlighted = sleepTimerState.isRunning,
                        onClick = { showSleepTimerDialog = true },
                    )
                    HomeHeaderIconButton(
                        icon = TerminalIcons.Settings,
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        HomeQuickActionCard(
                            icon = TerminalIcons.Shuffle,
                            label = stringResource(Res.string.home_action_shuffle_all),
                            accent = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                            onClick = {
                                queueController?.playSongs(library.songs, null, shuffle = true)
                                onOpenPlayer()
                            },
                        )
                        HomeQuickActionCard(
                            icon = TerminalIcons.Sparkle,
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
                            icon = TerminalIcons.Queue,
                            label = stringResource(Res.string.main_menu_playlists),
                            accent = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.weight(1f),
                            onClick = onOpenPlaylistsInLibrary,
                        )
                    }

                    // 2.5. Timed Session Quick Chips ("Tenho 15 / 30 / 60 min")
                    HomeTimedSessionStrip(
                        onStartSession = { minutes ->
                            val session = buildTimedSessionQueue(library.songs, minutes)
                            if (session.isNotEmpty()) {
                                queueController?.playSongs(session, session.first(), shuffle = false)
                                onOpenPlayer()
                            }
                        },
                    )
                }
            }
        }

        // 3. Listening Pulse Banner + 7-day terminal sparkline (when user has monthly stats)
        val monthly = homeData?.monthlyStats
        val weeklyActivity = homeData?.weeklyActivity.orEmpty()
        if (monthly != null && monthly.totalPlays > 0) {
            item(key = "home_listening_pulse") {
                val mins = (monthly.totalDurationMs / 60_000L).coerceAtLeast(1L)
                val timeLabel = if (mins >= 60L) "${mins / 60L}h ${mins % 60L}m" else "${mins}m"
                Surface(
                    onClick = { AppState.openStats.value = true },
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.36f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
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
                                    shape = RoundedCornerShape(8.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        Icon(
                                            imageVector = TerminalIcons.Flame,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(14.dp),
                                        )
                                        Text(
                                            text = "${monthly.currentStreakDays}d",
                                            style = MaterialTheme.typography.labelMedium.copy(
                                                fontFamily = FontFamily.Monospace,
                                                fontWeight = FontWeight.Bold,
                                            ),
                                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        )
                                    }
                                }
                            }
                        }
                        if (weeklyActivity.size == 7) {
                            HomeWeeklyTerminalSparkline(buckets = weeklyActivity)
                        }
                    }
                }
            }
        }

        // 5. Recently Played (paginated 3 per page with < > arrows)
        val recentSongs = homeData?.recentSongs.orEmpty()
        if (recentSongs.isNotEmpty()) {
            item(key = "home_recent_section") {
                val pageCount = (recentSongs.size + 2) / 3
                var page by remember(recentSongs.size) { mutableIntStateOf(0) }
                val safePage = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                Column {
                    HomeSectionHeader(
                        title = stringResource(Res.string.home_recently_played),
                        icon = TerminalIcons.History,
                        page = safePage,
                        pageCount = pageCount,
                        onPrev = { if (safePage > 0) page = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                    )
                    Spacer(Modifier.height(10.dp))
                    HomePagedRow(
                        items = recentSongs,
                        page = safePage,
                    ) { song ->
                        val tint = song.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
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
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f),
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

        // 6. Most Played Albums (paginated 3 per page with < > arrows)
        val topAlbums = homeData?.topAlbums.orEmpty()
        if (topAlbums.isNotEmpty() && library != null) {
            item(key = "home_top_albums") {
                val pageCount = (topAlbums.size + 2) / 3
                var page by remember(topAlbums.size) { mutableIntStateOf(0) }
                val safePage = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                Column {
                    HomeSectionHeader(
                        title = stringResource(Res.string.home_top_albums),
                        icon = TerminalIcons.Star,
                        page = safePage,
                        pageCount = pageCount,
                        onPrev = { if (safePage > 0) page = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                    )
                    Spacer(Modifier.height(10.dp))
                    HomeAlbumPagedShelf(
                        albums = topAlbums,
                        page = safePage,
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

        // 6.5. Dusty on the Shelf (never played or not played in 30+ days)
        val dustyAlbums = homeData?.dustyAlbums.orEmpty()
        if (dustyAlbums.isNotEmpty() && library != null) {
            item(key = "home_dusty_shelf") {
                val pageCount = (dustyAlbums.size + 2) / 3
                var page by remember(dustyAlbums.size) { mutableIntStateOf(0) }
                val safePage = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                Column {
                    HomeSectionHeader(
                        title = stringResource(Res.string.home_dusty_shelf),
                        icon = TerminalIcons.Archive,
                        page = safePage,
                        pageCount = pageCount,
                        onPrev = { if (safePage > 0) page = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                    )
                    Spacer(Modifier.height(10.dp))
                    HomeAlbumPagedShelf(
                        albums = dustyAlbums,
                        page = safePage,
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

        // 7. Rediscover / Daily Spotlight Albums (paginated 3 per page with refresh + < > arrows)
        if (discoverAlbums.isNotEmpty() && library != null) {
            item(key = "home_discover_albums") {
                val pageCount = (discoverAlbums.size + 2) / 3
                var page by remember(discoverSeedOffset, discoverAlbums.size) { mutableIntStateOf(0) }
                val safePage = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                Column {
                    HomeSectionHeader(
                        title = stringResource(Res.string.home_rediscover),
                        icon = TerminalIcons.Compass,
                        page = safePage,
                        pageCount = pageCount,
                        onPrev = { if (safePage > 0) page = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                        extraAction = {
                            IconButton(
                                onClick = { discoverSeedOffset++ },
                                modifier = Modifier.size(30.dp),
                            ) {
                                Icon(
                                    imageVector = TerminalIcons.Refresh,
                                    contentDescription = stringResource(Res.string.home_refresh_picks),
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(16.dp),
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    HomeAlbumPagedShelf(
                        albums = discoverAlbums,
                        page = safePage,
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

        // 8. Quick Playlists Shelf (paginated 3 per page with < > arrows)
        if (userPlaylists.isNotEmpty() && library != null) {
            item(key = "home_playlists_shelf") {
                val pageCount = (userPlaylists.size + 2) / 3
                var page by remember(userPlaylists.size) { mutableIntStateOf(0) }
                val safePage = page.coerceIn(0, (pageCount - 1).coerceAtLeast(0))
                Column {
                    HomeSectionHeader(
                        title = stringResource(Res.string.main_menu_playlists),
                        icon = TerminalIcons.Queue,
                        page = safePage,
                        pageCount = pageCount,
                        onPrev = { if (safePage > 0) page = safePage - 1 },
                        onNext = { if (safePage < pageCount - 1) page = safePage + 1 },
                        extraAction = {
                            TextButton(
                                onClick = onOpenPlaylistsInLibrary,
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                                modifier = Modifier.height(30.dp),
                            ) {
                                Text(
                                    text = stringResource(Res.string.home_see_all),
                                    style = MaterialTheme.typography.labelMedium,
                                )
                            }
                        },
                    )
                    Spacer(Modifier.height(10.dp))
                    HomePagedRow(
                        items = userPlaylists,
                        page = safePage,
                    ) { pl ->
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
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.32f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(8.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                if (plCover != null) {
                                    AlbumCover(
                                        cover = plCover,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f),
                                        shape = RoundedCornerShape(10.dp),
                                        elevation = 3.dp,
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .aspectRatio(1f)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.7f)),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Icon(
                                            imageVector = TerminalIcons.Play,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(24.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = pl.name,
                                    style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Text(
                                    text = stringResource(Res.string.playlist_songs_count, resolved.size),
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
        shape = RoundedCornerShape(10.dp),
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
        shape = RoundedCornerShape(10.dp),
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
private fun HomeSectionHeader(
    title: String,
    icon: ImageVector,
    page: Int,
    pageCount: Int,
    onPrev: () -> Unit,
    onNext: () -> Unit,
    extraAction: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            modifier = Modifier.weight(1f),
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
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (extraAction != null) {
                extraAction()
            }
            if (pageCount > 1) {
                HomeShelfPageArrow(
                    symbol = "<",
                    enabled = page > 0,
                    onClick = onPrev,
                )
                HomeShelfPageArrow(
                    symbol = ">",
                    enabled = page < pageCount - 1,
                    onClick = onNext,
                )
            }
        }
    }
}

@Composable
private fun HomeShelfPageArrow(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = if (enabled) 0.55f else 0.22f),
        border = BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = if (enabled) 0.45f else 0.18f),
        ),
        modifier = Modifier
            .size(28.dp)
            .alpha(if (enabled) 1f else 0.4f),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Text(
                text = symbol,
                style = MaterialTheme.typography.labelLarge.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

@Composable
private fun <T> HomePagedRow(
    items: List<T>,
    page: Int,
    itemContent: @Composable (T) -> Unit,
) {
    AnimatedContent(
        targetState = page,
        transitionSpec = {
            val forward = targetState > initialState
            val enter = slideInHorizontally(tween(180)) { width -> if (forward) width / 4 else -width / 4 } +
                fadeIn(tween(160))
            val exit = slideOutHorizontally(tween(180)) { width -> if (forward) -width / 4 else width / 4 } +
                fadeOut(tween(140))
            enter togetherWith exit
        },
        label = "home_shelf_page",
    ) { targetPage ->
        val start = targetPage * 3
        val pageItems = if (start < items.size) {
            items.subList(start, (start + 3).coerceAtMost(items.size))
        } else {
            emptyList()
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            for (slot in 0 until 3) {
                Box(modifier = Modifier.weight(1f)) {
                    if (slot < pageItems.size) {
                        itemContent(pageItems[slot])
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeAlbumPagedShelf(
    albums: List<Album>,
    page: Int,
    library: Library,
    onPlayAlbum: (List<Song>) -> Unit,
    onInspectAlbum: (Album) -> Unit,
) {
    HomePagedRow(
        items = albums,
        page = page,
    ) { album ->
        val albumSongs = library.songsByAlbum[album].orEmpty()
        val formatLabel = remember(albumSongs) { resolveAlbumFormatLabel(albumSongs) }
        val tint = album.cover?.colorPalette?.firstOrNull() ?: Color.Unspecified
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    onClick = {
                        if (albumSongs.isNotEmpty()) onPlayAlbum(albumSongs)
                    },
                    onLongClick = { onInspectAlbum(album) },
                ),
        ) {
            AlbumCover(
                cover = album.cover,
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f),
                shape = RoundedCornerShape(14.dp),
                elevation = 10.dp,
                shadowColor = tint,
                physicalBorder = true,
                fullResolutionSource = albumSongs.firstOrNull(),
                matchScreenPixels = true,
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = album.title,
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.SemiBold),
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

@Composable
private fun HomeTimedSessionStrip(
    onStartSession: (Int) -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.34f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.28f)),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(
                    imageVector = TerminalIcons.Clock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(16.dp),
                )
                Text(
                    text = stringResource(Res.string.home_timed_session_label),
                    style = MaterialTheme.typography.labelMedium.copy(
                        fontWeight = FontWeight.SemiBold,
                    ),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                listOf(15, 30, 60).forEach { minutes ->
                    Surface(
                        onClick = { onStartSession(minutes) },
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.32f)),
                    ) {
                        Text(
                            text = stringResource(Res.string.home_timed_session_chip, minutes),
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.Bold,
                            ),
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                        )
                    }
                }
            }
        }
    }
}

private fun buildTimedSessionQueue(
    songs: List<Song>,
    targetMinutes: Int,
): List<Song> {
    if (songs.isEmpty()) return emptyList()
    val targetSeconds = targetMinutes * 60L
    val maxSeconds = targetSeconds + 90L
    val minStopSeconds = (targetSeconds - 90L).coerceAtLeast(60L)
    val shuffled = songs.shuffled()
    val picked = ArrayList<Song>()
    var totalSeconds = 0L

    for (song in shuffled) {
        val len = song.length.inWholeSeconds.coerceAtLeast(30L)
        if (picked.isEmpty() || totalSeconds + len <= maxSeconds) {
            picked.add(song)
            totalSeconds += len
            if (totalSeconds >= minStopSeconds) break
        }
    }
    if (picked.isEmpty()) {
        picked.add(shuffled.first())
    }
    return picked
}

@Composable
private fun HomeWeeklyTerminalSparkline(
    buckets: List<ActivityBucket>,
) {
    val maxDuration = remember(buckets) {
        buckets.maxOfOrNull { it.durationMs }?.coerceAtLeast(1L) ?: 1L
    }
    val primary = MaterialTheme.colorScheme.primary
    val idleColor = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.38f)
    val labelMuted = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        buckets.forEach { bucket ->
            val ratio = (bucket.durationMs.toFloat() / maxDuration.toFloat()).coerceIn(0f, 1f)
            val barHeight = if (bucket.durationMs <= 0L) 2.dp else (3f + ratio * 17f).dp
            val barColor = when {
                bucket.durationMs <= 0L -> idleColor
                bucket.isCurrent -> primary
                else -> primary.copy(alpha = 0.56f)
            }
            Column(
                modifier = Modifier.weight(1f),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(20.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Box(
                        modifier = Modifier
                            .width(12.dp)
                            .height(barHeight)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(barColor),
                    )
                }
                Text(
                    text = bucket.label.take(1).uppercase(),
                    style = MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 9.sp,
                        fontWeight = if (bucket.isCurrent) FontWeight.Bold else FontWeight.Normal,
                    ),
                    color = if (bucket.isCurrent) primary else labelMuted,
                    maxLines = 1,
                )
            }
        }
    }
}
