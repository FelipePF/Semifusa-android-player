package io.github.felipepf.semifusa.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.data.*
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.utils.Preferences
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.stringResource
import java.nio.file.Paths
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsWindow(
    library: Library?,
    player: PlayerController,
    close: () -> Unit,
) {
    val theme by Preferences.theme.state
    val isAmoled = theme == SemifusaTheme.UserPreference.AMOLED
    val statsVersion by ListeningStatsManager.version.collectAsState()
    var selectedPeriod by remember { mutableStateOf(StatsPeriod.MONTHLY) }
    var showClearDialog by remember { mutableStateOf(false) }

    // Flush active playback session immediately upon opening and periodically while playing
    LaunchedEffect(Unit) {
        player.flushListeningStatsNow()
        while (true) {
            delay(5000L)
            if (!player.pause && player.queue != null) {
                player.flushListeningStatsNow()
            }
        }
    }

    val locale = remember { Locale.getDefault() }
    val summaryState = produceState<ListeningStatsSummary?>(
        initialValue = null,
        key1 = selectedPeriod,
        key2 = statsVersion,
        key3 = locale,
    ) {
        value = withContext(Dispatchers.Default) {
            ListeningStatsManager.computeSummary(selectedPeriod, locale)
        }
    }
    val summary = summaryState.value ?: remember(selectedPeriod) {
        ListeningStatsSummary(
            period = selectedPeriod,
            totalDurationMs = 0L,
            totalPlays = 0,
            uniqueSongs = 0,
            uniqueArtists = 0,
            activeDays = 0,
            dailyAverageMs = 0L,
            currentStreakDays = 0,
            peakHour = null,
            favoriteDayPart = null,
            activityBuckets = emptyList(),
            topArtists = emptyList(),
            topSongs = emptyList(),
            topAlbums = emptyList(),
        )
    }

    // Direct O(1) lookup via Library.songsByKey only for the ~20 displayed items (avoids allocating full-library maps)
    val coverBySongKey = remember(library, summary) {
        if (library == null) emptyMap()
        else {
            val map = HashMap<String, AlbumCover?>(32)
            fun lookup(keyStr: String) {
                if (keyStr.isEmpty() || map.containsKey(keyStr)) return
                val cover = try {
                    library.songsByKey[SongKey(Paths.get(keyStr))]?.cover
                } catch (_: Exception) {
                    null
                }
                map[keyStr] = cover
            }
            summary.topArtists.forEach { lookup(it.sampleSongKey) }
            summary.topSongs.forEach { lookup(it.songKey) }
            summary.topAlbums.forEach { lookup(it.sampleSongKey) }
            map
        }
    }
    val coverByArtist = remember(library, summary) {
        if (library == null) emptyMap()
        else {
            val needed = summary.topArtists
                .filter { coverBySongKey[it.sampleSongKey] == null }
                .mapTo(HashSet()) { it.artist }
            if (needed.isEmpty()) emptyMap()
            else buildMap<String, AlbumCover?>(needed.size) {
                for (song in library.songs) {
                    if (song.cover != null && song.artist.name in needed && !containsKey(song.artist.name)) {
                        put(song.artist.name, song.cover)
                        if (size == needed.size) break
                    }
                }
            }
        }
    }

    BackHandler(enabled = true) {
        close()
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text(stringResource(Res.string.stats_clear_title)) },
            text = { Text(stringResource(Res.string.stats_clear_message)) },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text(stringResource(Res.string.cancel))
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        ListeningStatsManager.clearAll()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text(stringResource(Res.string.stats_clear_confirm))
                }
            },
        )
    }

    val bgColor = if (isAmoled) Color.Black else MaterialTheme.colorScheme.background
    val cardBg = if (isAmoled) Color(0xFF0E1014) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
    val cardBorder = if (isAmoled) {
        BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.25f))
    } else {
        BorderStroke(1.dp, MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
    }

    val periodSubtitle = when (selectedPeriod) {
        StatsPeriod.TODAY -> stringResource(Res.string.stats_subtitle_today)
        StatsPeriod.WEEKLY -> stringResource(Res.string.stats_subtitle_weekly)
        StatsPeriod.MONTHLY -> remember(locale) {
            val today = LocalDate.now()
            val month = today.month.getDisplayName(TextStyle.FULL, locale)
                .replaceFirstChar { it.titlecase(locale) }
            "$month ${today.year}"
        }
        StatsPeriod.YEARLY -> LocalDate.now().year.toString()
    }

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = bgColor,
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = bgColor,
                    scrolledContainerColor = bgColor,
                ),
                navigationIcon = {
                    IconButton(onClick = close) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(Res.string.action_close),
                        )
                    }
                },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier.size(34.dp),
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    imageVector = Icons.Default.BarChart,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text(
                                text = stringResource(Res.string.stats_title),
                                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = periodSubtitle,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1,
                            )
                        }
                    }
                },
                actions = {
                    if (summary.totalDurationMs > 0L || summary.currentStreakDays > 0) {
                        IconButton(onClick = { showClearDialog = true }) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = stringResource(Res.string.stats_clear_title),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            // Period selector bar: Hoje | Semanal | Mensal | Anual
            PeriodSelectorRow(
                selected = selectedPeriod,
                onSelect = { selectedPeriod = it },
                cardBg = cardBg,
                cardBorder = cardBorder,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            )

            AnimatedContent(
                targetState = selectedPeriod to (summary.totalDurationMs > 0L),
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "statsPeriodContent",
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) { (_, hasData) ->
                val data = summary
                if (!hasData) {
                    Box(
                        modifier = Modifier.fillMaxSize().padding(32.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f),
                                modifier = Modifier.size(72.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.BarChart,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(36.dp),
                                    )
                                }
                            }
                            Text(
                                text = stringResource(Res.string.stats_empty_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                textAlign = TextAlign.Center,
                            )
                            Text(
                                text = stringResource(Res.string.stats_empty_desc),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp),
                    ) {
                        // 1. Hero Card: Total Listening Time + Plays / Songs / Artists
                        HeroSummaryCard(
                            summary = data,
                            isAmoled = isAmoled,
                            cardBorder = cardBorder,
                        )

                        // 2. Activity Bar Chart
                        ActivityChartCard(
                            buckets = data.activityBuckets,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                        )

                        // 3. Insights (Streak, Daily Avg, Peak Hour, Favorite Day Part)
                        InsightsGrid(
                            summary = data,
                            cardBg = cardBg,
                            cardBorder = cardBorder,
                        )

                        // 4. Top Artists
                        if (data.topArtists.isNotEmpty()) {
                            TopArtistsCard(
                                artists = data.topArtists,
                                coverBySongKey = coverBySongKey,
                                coverByArtist = coverByArtist,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                            )
                        }

                        // 5. Top Songs (with play count)
                        if (data.topSongs.isNotEmpty()) {
                            TopSongsCard(
                                songs = data.topSongs,
                                coverBySongKey = coverBySongKey,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                            )
                        }

                        // 6. Top Albums
                        if (data.topAlbums.isNotEmpty()) {
                            TopAlbumsSection(
                                albums = data.topAlbums,
                                coverBySongKey = coverBySongKey,
                                cardBg = cardBg,
                                cardBorder = cardBorder,
                            )
                        }

                        Spacer(Modifier.height(24.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun PeriodSelectorRow(
    selected: StatsPeriod,
    onSelect: (StatsPeriod) -> Unit,
    cardBg: Color,
    cardBorder: BorderStroke,
    modifier: Modifier = Modifier,
) {
    val periods = listOf(
        StatsPeriod.TODAY to Res.string.stats_period_today,
        StatsPeriod.WEEKLY to Res.string.stats_period_weekly,
        StatsPeriod.MONTHLY to Res.string.stats_period_monthly,
        StatsPeriod.YEARLY to Res.string.stats_period_yearly,
    )
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            periods.forEach { (period, labelRes) ->
                val isSelected = period == selected
                val bg by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                    label = "periodTabBg",
                )
                val fg by animateColorAsState(
                    if (isSelected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    label = "periodTabFg",
                )
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(bg)
                        .clickable { onSelect(period) }
                        .padding(vertical = 9.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = stringResource(labelRes),
                        style = MaterialTheme.typography.labelLarge.copy(
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        ),
                        color = fg,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun HeroSummaryCard(
    summary: ListeningStatsSummary,
    isAmoled: Boolean,
    cardBorder: BorderStroke,
) {
    val primary = MaterialTheme.colorScheme.primary
    val primaryContainer = MaterialTheme.colorScheme.primaryContainer
    val brush = if (isAmoled) {
        Brush.linearGradient(
            listOf(primary.copy(alpha = 0.22f), Color(0xFF0E1014))
        )
    } else {
        Brush.linearGradient(
            listOf(primaryContainer.copy(alpha = 0.75f), MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
        )
    }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = Color.Transparent,
        border = cardBorder,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .background(brush)
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(
                text = stringResource(Res.string.stats_total_listening_time),
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = formatListeningDuration(summary.totalDurationMs),
                style = MaterialTheme.typography.displaySmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp,
                ),
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
            )
            Spacer(Modifier.height(18.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f))
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                HeroKpiItem(
                    value = summary.totalPlays.toString(),
                    label = stringResource(Res.string.stats_plays_label),
                    modifier = Modifier.weight(1f),
                )
                HeroKpiItem(
                    value = summary.uniqueSongs.toString(),
                    label = stringResource(Res.string.stats_unique_songs),
                    modifier = Modifier.weight(1f),
                )
                HeroKpiItem(
                    value = summary.uniqueArtists.toString(),
                    label = stringResource(Res.string.stats_unique_artists),
                    modifier = Modifier.weight(1f),
                )
            }
        }
    }
}

@Composable
private fun HeroKpiItem(
    value: String,
    label: String,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
            color = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
        )
    }
}

@Composable
private fun ActivityChartCard(
    buckets: List<ActivityBucket>,
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    val maxMs = (buckets.maxOfOrNull { it.durationMs } ?: 0L).coerceAtLeast(1L)
    val primary = MaterialTheme.colorScheme.primary
    val secondary = primary.copy(alpha = 0.45f)
    val emptyBar = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(Res.string.stats_activity_chart),
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                )
                Text(
                    text = formatListeningDuration(maxMs),
                    style = MaterialTheme.typography.labelMedium,
                    color = primary,
                )
            }
            Spacer(Modifier.height(14.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp),
                horizontalArrangement = Arrangement.spacedBy(if (buckets.size > 15) 2.dp else 6.dp),
                verticalAlignment = Alignment.Bottom,
            ) {
                buckets.forEach { bucket ->
                    val frac = (bucket.durationMs.toFloat() / maxMs.toFloat()).coerceIn(0f, 1f)
                    val barColor = when {
                        bucket.durationMs == 0L -> emptyBar
                        bucket.isCurrent -> primary
                        else -> secondary
                    }
                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Bottom,
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth(),
                            contentAlignment = Alignment.BottomCenter,
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(if (buckets.size > 15) 0.9f else 0.72f)
                                    .fillMaxHeight(if (bucket.durationMs == 0L) 0.04f else frac.coerceAtLeast(0.08f))
                                    .clip(RoundedCornerShape(topStart = 6.dp, topEnd = 6.dp, bottomStart = 2.dp, bottomEnd = 2.dp))
                                    .background(barColor),
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = bucket.label,
                            style = MaterialTheme.typography.labelSmall.copy(
                                fontSize = if (buckets.size > 15) 9.sp else 10.sp,
                                fontWeight = if (bucket.isCurrent) FontWeight.Bold else FontWeight.Normal,
                            ),
                            color = if (bucket.isCurrent) primary else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun InsightsGrid(
    summary: ListeningStatsSummary,
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    val streakText = when (summary.currentStreakDays) {
        1 -> stringResource(Res.string.stats_streak_day)
        else -> stringResource(Res.string.stats_streak_days, summary.currentStreakDays)
    }
    val peakHourText = summary.peakHour?.let { h ->
        val next = (h + 1) % 24
        val hStr = if (h < 10) "0$h" else "$h"
        val nStr = if (next < 10) "0$next" else "$next"
        "${hStr}h–${nStr}h"
    } ?: "—"

    val (dayPartText, dayPartIcon) = when (summary.favoriteDayPart) {
        DayPart.MORNING -> stringResource(Res.string.stats_time_morning) to Icons.Default.WbSunny
        DayPart.AFTERNOON -> stringResource(Res.string.stats_time_afternoon) to Icons.Default.LightMode
        DayPart.EVENING -> stringResource(Res.string.stats_time_evening) to Icons.Default.NightsStay
        DayPart.NIGHT -> stringResource(Res.string.stats_time_night) to Icons.Default.Bedtime
        null -> "—" to Icons.Default.Schedule
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(Res.string.stats_insights),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InsightTile(
                icon = Icons.Default.LocalFireDepartment,
                title = stringResource(Res.string.stats_streak_title),
                value = streakText,
                cardBg = cardBg,
                cardBorder = cardBorder,
                modifier = Modifier.weight(1f),
            )
            InsightTile(
                icon = Icons.Default.Schedule,
                title = stringResource(Res.string.stats_daily_avg_title),
                value = formatListeningDuration(summary.dailyAverageMs),
                cardBg = cardBg,
                cardBorder = cardBorder,
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            InsightTile(
                icon = Icons.Default.AccessTime,
                title = stringResource(Res.string.stats_peak_hour_title),
                value = peakHourText,
                cardBg = cardBg,
                cardBorder = cardBorder,
                modifier = Modifier.weight(1f),
            )
            InsightTile(
                icon = dayPartIcon,
                title = stringResource(Res.string.stats_favorite_time_title),
                value = dayPartText,
                cardBg = cardBg,
                cardBorder = cardBorder,
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
private fun InsightTile(
    icon: ImageVector,
    title: String,
    value: String,
    cardBg: Color,
    cardBorder: BorderStroke,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                modifier = Modifier.size(36.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(19.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = value,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
private fun TopArtistsCard(
    artists: List<ArtistStat>,
    coverBySongKey: Map<String, AlbumCover?>,
    coverByArtist: Map<String, AlbumCover?>,
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    val maxDur = (artists.firstOrNull()?.totalDurationMs ?: 1L).coerceAtLeast(1L)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = stringResource(Res.string.stats_top_artists),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            artists.forEachIndexed { index, item ->
                val cover = coverBySongKey[item.sampleSongKey] ?: coverByArtist[item.artist]
                val fraction = (item.totalDurationMs.toFloat() / maxDur.toFloat()).coerceIn(0.06f, 1f)
                val playsText = if (item.playCount == 1) {
                    stringResource(Res.string.stats_play_count_one)
                } else {
                    stringResource(Res.string.stats_play_count_many, item.playCount)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(22.dp),
                        textAlign = TextAlign.Center,
                    )
                    AlbumCover(
                        cover = cover,
                        modifier = Modifier.size(42.dp),
                        shape = CircleShape,
                        elevation = 2.dp,
                        overlay = {
                            if (cover == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Person,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                text = item.artist,
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "${formatListeningDuration(item.totalDurationMs)} • $playsText",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(5.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.onSurface.copy(alpha = 0.08f)),
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth(fraction)
                                    .fillMaxHeight()
                                    .clip(CircleShape)
                                    .background(
                                        if (index == 0) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.primary.copy(alpha = 0.65f)
                                    ),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun TopSongsCard(
    songs: List<SongStat>,
    coverBySongKey: Map<String, AlbumCover?>,
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = cardBg,
        border = cardBorder,
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = stringResource(Res.string.stats_top_songs),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            )
            songs.forEachIndexed { index, song ->
                val cover = coverBySongKey[song.songKey]
                val playsText = if (song.playCount == 1) {
                    stringResource(Res.string.stats_play_count_one)
                } else {
                    stringResource(Res.string.stats_play_count_many, song.playCount)
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Text(
                        text = "${index + 1}",
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                        color = if (index == 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.width(22.dp),
                        textAlign = TextAlign.Center,
                    )
                    AlbumCover(
                        cover = cover,
                        modifier = Modifier.size(44.dp),
                        shape = RoundedCornerShape(8.dp),
                        elevation = 2.dp,
                        overlay = {
                            if (cover == null) {
                                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.MusicNote,
                                        contentDescription = null,
                                        modifier = Modifier.size(20.dp),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        },
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = song.title,
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Text(
                            text = song.artist,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.6f),
                        ) {
                            Text(
                                text = playsText,
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = formatListeningDuration(song.totalDurationMs),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun TopAlbumsSection(
    albums: List<AlbumStat>,
    coverBySongKey: Map<String, AlbumCover?>,
    cardBg: Color,
    cardBorder: BorderStroke,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = stringResource(Res.string.stats_top_albums),
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            albums.forEach { album ->
                val cover = coverBySongKey[album.sampleSongKey]
                Surface(
                    modifier = Modifier.width(132.dp),
                    shape = RoundedCornerShape(16.dp),
                    color = cardBg,
                    border = cardBorder,
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        AlbumCover(
                            cover = cover,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(10.dp),
                            elevation = 4.dp,
                            overlay = {
                                if (cover == null) {
                                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                        Icon(
                                            imageVector = Icons.Default.Album,
                                            contentDescription = null,
                                            modifier = Modifier.size(32.dp),
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                        )
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = album.album,
                            style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Text(
                            text = album.artist,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = formatListeningDuration(album.totalDurationMs),
                            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Medium),
                            color = MaterialTheme.colorScheme.primary,
                            maxLines = 1,
                        )
                    }
                }
            }
        }
    }
}

private fun formatListeningDuration(durationMs: Long): String {
    val totalSec = (durationMs / 1000L).coerceAtLeast(0L)
    val hours = totalSec / 3600L
    val minutes = (totalSec % 3600L) / 60L
    val seconds = totalSec % 60L
    return when {
        hours > 0L -> "${hours}h ${minutes}m"
        minutes > 0L -> "${minutes}m ${seconds}s"
        else -> "${seconds}s"
    }
}
