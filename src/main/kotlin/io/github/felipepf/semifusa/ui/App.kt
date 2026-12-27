package io.github.felipepf.semifusa.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.felipepf.semifusa.LocalAppearanceSettings
import io.github.felipepf.semifusa.LocalUiActive
import io.github.felipepf.semifusa.audio.PlayerController
import io.github.felipepf.semifusa.data.*
import io.github.felipepf.semifusa.generated.resources.*
import io.github.felipepf.semifusa.playerController
import io.github.felipepf.semifusa.ui.LibraryUIState.*
import io.github.felipepf.semifusa.ui.Panel.*
import io.github.felipepf.semifusa.utils.AlbumCoverStyle
import io.github.felipepf.semifusa.utils.HSLColor
import io.github.felipepf.semifusa.utils.LibraryViewMode
import io.github.felipepf.semifusa.utils.LocalFoldPosture
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.hsb
import io.github.felipepf.semifusa.utils.orNoop
import io.github.felipepf.semifusa.utils.throttle
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.milliseconds

enum class Panel(
    val icon: ImageVector,
    val label: StringResource,
) {
    HOME(Icons.Filled.Home, Res.string.main_menu_home),
    LIBRARY(Icons.Filled.LibraryMusic, Res.string.main_menu_library),
    PLAYER(Icons.Filled.PlayCircleFilled, Res.string.main_menu_player),
    QUEUE(Icons.AutoMirrored.Default.QueueMusic, Res.string.main_menu_queue),
    ;

    companion object {
        val entriesSet = Panel.entries.toSet()
    }
}


@Composable
fun App(
    library: Library?,
    selectedPanel: Panel,
    selectPanel: (Panel) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    libraryTab: LibraryHeaderTab?,
    selectLibraryTab: (LibraryHeaderTab?) -> Unit,
) {
    var rawListOptions by remember {
        mutableStateOf(
            SongListOptions(
                artistSorter = Preferences.libraryArtistSorter.get(),
                albumSorter = Preferences.libraryAlbumSorter.get(),
                songSorter = Preferences.librarySongSorter.get(),
                songSorterInAlbum = Preferences.librarySongSorterInAlbum.get(),
            )
        )
    }
    val listOptions = remember(rawListOptions, library) { rawListOptions.adjust(library) }
    val libraryViewMode by Preferences.libraryViewMode.state
    val flightController = remember { AlbumCoverFlightController() }
    var gridAlbumEntryArtistFilter by remember { mutableStateOf<ArtistKey?>(null) }
    var selectedFolderPath by remember { mutableStateOf<String?>(null) }
    var showPlaylistsInLibrary by remember { mutableStateOf(false) }

    val canStepBackFromAlbumGrid = libraryViewMode == LibraryViewMode.ALBUM_GRID && listOptions.albumFilter != null
    val canStepBackFromArtistGrid = libraryViewMode == LibraryViewMode.ARTIST_GRID &&
        (listOptions.artistFilter != null || listOptions.albumFilter != null)
    val canStepBackFromFolder = libraryViewMode == LibraryViewMode.FOLDER_LIST && selectedFolderPath != null

    BackHandler(
        enabled = selectedPanel == LIBRARY && libraryTab == null &&
            (showPlaylistsInLibrary || canStepBackFromAlbumGrid || canStepBackFromArtistGrid || canStepBackFromFolder)
    ) {
        when {
            showPlaylistsInLibrary -> {
                showPlaylistsInLibrary = false
            }
            canStepBackFromFolder -> {
                selectedFolderPath = null
            }
            canStepBackFromAlbumGrid -> {
                listOptions.albumFilter?.let { albumKey ->
                    val cover = library?.albums?.firstOrNull { it.uniqueKey == albumKey }?.cover
                    flightController.startReverse(albumKey, cover)
                }
                rawListOptions = rawListOptions.copy(
                    albumFilter = null,
                    artistFilter = gridAlbumEntryArtistFilter,
                )
                gridAlbumEntryArtistFilter = null
            }
            canStepBackFromArtistGrid -> {
                rawListOptions = if (listOptions.albumFilter != null) {
                    rawListOptions.copy(albumFilter = null)
                } else {
                    rawListOptions.withArtistFilter(null)
                }
            }
        }
    }
    val player = playerController.current
    val accentColor = LocalAppearanceSettings.current.accentColor
    val fallbackCover = remember(library, accentColor) {
        library?.findCoverByColor(accentColor)
    }
    val mainImage by remember(fallbackCover) {
        snapshotFlow {
            player.queue?.currentSong?.cover ?: fallbackCover
        }.throttle(100.milliseconds)
    }.collectAsState(initial = fallbackCover)

    MaterialTheme(
        typography = SemifusaTheme.typography,
        colorScheme = mainImage?.colorScheme?.auto() ?: MaterialTheme.colorScheme,
        shapes = SemifusaTheme.shapes,
    ) {
        // AlbumCoverBackground already fills 100% of the screen opaquely; Transparent avoids a redundant full-screen overdraw pass
        Surface(
            color = Color.Transparent,
            contentColor = MaterialTheme.colorScheme.onBackground,
        ) {
            AlbumCoverBackground(mainImage, Modifier.fillMaxSize())
            Box(Modifier.fillMaxSize()) {
                val libUIState by remember(library) {
                    derivedStateOf {
                        if (player.queue != null) NORMAL else library.toUIState()
                    }
                }
                LibraryContainer(
                    state = libUIState,
                    library = library,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { lib ->
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val configuration = LocalConfiguration.current
                        val foldPosture = LocalFoldPosture.current
                        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || maxWidth > maxHeight
                        val large = maxWidth >= 600.dp
                        val aspectRatio = if (maxHeight > 0.dp) maxWidth / maxHeight else 1f

                        // Mode 2: OS Flex Mode Panel (e.g. Samsung media controls on bottom half, app resized to top half)
                        val isFlexTopHalfWindow = foldPosture.isPhysicallyHalfFolded &&
                            maxWidth >= 420.dp &&
                            maxHeight <= 460.dp &&
                            aspectRatio >= 1.35f

                        // Mode 1: Full-screen partially folded in landscape (4-Quadrant Tabletop Mode)
                        val isFlexFullTabletopWindow = !isFlexTopHalfWindow && (
                            (foldPosture.isTabletop && (isLandscape || maxWidth >= 540.dp)) ||
                            (!foldPosture.hasFoldingFeature && foldPosture.isHingeAngleHalfOpen && isLandscape && maxWidth >= 540.dp && maxHeight > 460.dp)
                        )

                        val flexMode = when {
                            player.queue == null -> 0
                            isFlexTopHalfWindow -> 2
                            isFlexFullTabletopWindow -> 1
                            else -> 0
                        }
                        var flexDismissedForPosture by remember { mutableStateOf(false) }
                        LaunchedEffect(flexMode) {
                            flexDismissedForPosture = false
                        }
                        val activeFlexMode = if (flexDismissedForPosture) 0 else flexMode
                        BackHandler(enabled = activeFlexMode != 0) {
                            flexDismissedForPosture = true
                        }

                        LaunchedEffect(large) {
                            if (large && selectedPanel == PLAYER) {
                                selectPanel(LIBRARY)
                            }
                        }
                        val leftPanel = if (selectedPanel == PLAYER) LIBRARY else selectedPanel
                        val visiblePanels = if (large) {
                            listOf(leftPanel, PLAYER)
                        } else {
                            listOf(selectedPanel)
                        }
                        val pagerPanels = remember { listOf(HOME, LIBRARY, PLAYER, QUEUE) }
                        val pagerState = rememberPagerState(
                            initialPage = pagerPanels.indexOf(selectedPanel).coerceAtLeast(0)
                        ) { pagerPanels.size }

                        LaunchedEffect(selectedPanel) {
                            if (!large) {
                                val targetPage = pagerPanels.indexOf(selectedPanel)
                                if (targetPage >= 0 && targetPage != pagerState.currentPage) {
                                    pagerState.animateScrollToPage(targetPage)
                                }
                            }
                        }

                        LaunchedEffect(pagerState.settledPage) {
                            if (!large) {
                                val newPanel = pagerPanels[pagerState.settledPage]
                                if (newPanel != selectedPanel) {
                                    selectPanel(newPanel)
                                }
                            }
                        }

                        when (activeFlexMode) {
                            1 -> FlexTabletopPlayerUI(
                                foldPosture = foldPosture,
                                openSettings = openSettings,
                                exitFlexTemporarily = { flexDismissedForPosture = true },
                                modifier = Modifier.fillMaxSize(),
                            )
                            2 -> FlexTopHalfPlayerUI(
                                modifier = Modifier.fillMaxSize(),
                            )
                            else -> Box(Modifier.fillMaxSize()) {
                                BoxWithConstraints(
                                    modifier = Modifier.fillMaxSize(),
                                ) {
                                    MainContent(
                                        modifier = Modifier.fillMaxSize(),
                                        large = large,
                                        isLandscape = isLandscape,
                                        height = maxHeight,
                                        selectedPanel = if (large) leftPanel else selectedPanel,
                                        visiblePanels = visiblePanels,
                                        selectPanel = selectPanel,
                                        library = lib,
                                        listOptions = listOptions,
                                        setListOptions = { newOptions ->
                                            if (libraryViewMode == LibraryViewMode.ALBUM_GRID &&
                                                rawListOptions.albumFilter != null &&
                                                newOptions.albumFilter == null
                                            ) {
                                                rawListOptions.albumFilter?.let { albumKey ->
                                                    val cover = lib?.albums?.firstOrNull { it.uniqueKey == albumKey }?.cover
                                                    flightController.startReverse(albumKey, cover)
                                                }
                                            }
                                            if (newOptions.artistSorter != rawListOptions.artistSorter) {
                                                Preferences.libraryArtistSorter.set(newOptions.artistSorter)
                                            }
                                            if (newOptions.albumSorter != rawListOptions.albumSorter) {
                                                Preferences.libraryAlbumSorter.set(newOptions.albumSorter)
                                            }
                                            if (newOptions.songSorter != rawListOptions.songSorter) {
                                                Preferences.librarySongSorter.set(newOptions.songSorter)
                                            }
                                            if (newOptions.songSorterInAlbum != rawListOptions.songSorterInAlbum) {
                                                Preferences.librarySongSorterInAlbum.set(newOptions.songSorterInAlbum)
                                            }
                                            rawListOptions = newOptions
                                        },
                                        openSettings = openSettings,
                                        closeApp = closeApp,
                                        libraryTab = libraryTab,
                                        selectLibraryTab = selectLibraryTab,
                                        libraryViewMode = libraryViewMode,
                                        onSelectLibraryViewMode = { newMode ->
                                            selectLibraryTab(null)
                                            showPlaylistsInLibrary = false
                                            selectedFolderPath = null
                                            if (newMode == LibraryViewMode.ALBUM_GRID) {
                                                gridAlbumEntryArtistFilter = null
                                                if (rawListOptions.albumFilter != null) {
                                                    rawListOptions = rawListOptions.withAlbumFilter(null)
                                                }
                                            } else if (newMode == LibraryViewMode.ARTIST_GRID) {
                                                gridAlbumEntryArtistFilter = null
                                                if (rawListOptions.artistFilter != null || rawListOptions.albumFilter != null) {
                                                    rawListOptions = rawListOptions.withArtistFilter(null)
                                                }
                                            }
                                            Preferences.libraryViewMode.set(newMode)
                                        },
                                        onAlbumClickFromGrid = { album ->
                                            gridAlbumEntryArtistFilter = rawListOptions.artistFilter
                                            rawListOptions = rawListOptions.withAlbumFilter(album.uniqueKey)
                                        },
                                        onArtistClickFromGrid = { artist ->
                                            rawListOptions = rawListOptions.withArtistFilter(artist.uniqueKey)
                                        },
                                        selectedFolderPath = selectedFolderPath,
                                        onSelectFolderPath = { selectedFolderPath = it },
                                        showPlaylistsInLibrary = showPlaylistsInLibrary,
                                        setShowPlaylistsInLibrary = { showPlaylistsInLibrary = it },
                                        pagerState = pagerState,
                                        pagerPanels = pagerPanels,
                                        flightController = flightController,
                                    )
                                }
                                if (!large) {
                                    PagerBottomBar(
                                        pagerState = pagerState,
                                        pagerPanels = pagerPanels,
                                        selectPanel = selectPanel,
                                        openSettings = openSettings,
                                        closeApp = closeApp,
                                        player = player,
                                        modifier = Modifier.align(Alignment.BottomCenter),
                                    )
                                }
                                if (flexMode != 0 && flexDismissedForPosture) {
                                    SmallFloatingActionButton(
                                        onClick = { flexDismissedForPosture = false },
                                        containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f),
                                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .windowInsetsPadding(
                                                WindowInsets.statusBars
                                                    .union(WindowInsets.displayCutout)
                                                    .only(WindowInsetsSides.Top)
                                            )
                                            .padding(top = 8.dp, end = 12.dp),
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.GridView,
                                            contentDescription = stringResource(Res.string.main_menu_player),
                                        )
                                    }
                                }
                                val albumCoverStyle by Preferences.albumCoverStyle.state
                                val isFullCover = albumCoverStyle == io.github.felipepf.semifusa.utils.AlbumCoverStyle.FULL
                                val playerPageIndex = remember(pagerPanels) { pagerPanels.indexOf(PLAYER) }
                                CameraCutoutStatusBar(
                                    player = player,
                                    accentColor = mainImage?.colorPalette?.firstOrNull() ?: MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .align(Alignment.TopCenter)
                                        .graphicsLayer {
                                            alpha = if (!isFullCover || large || playerPageIndex < 0) {
                                                1f
                                            } else {
                                                val pagePos = pagerState.currentPage + pagerState.currentPageOffsetFraction
                                                val distFromPlayer = kotlin.math.abs(pagePos - playerPageIndex.toFloat())
                                                // Vanishes/returns immediately during the swipe (0 at Player, 1 by 45% away)
                                                ((distFromPlayer - 0.10f) / 0.35f).coerceIn(0f, 1f)
                                            }
                                        },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun Library.findCoverByColor(color: Triple<Double, Double, Double>?): AlbumCover? {
    return if (color == null) {
        albums.firstOrNull { it.cover != null }?.cover ?: songs.firstOrNull()?.cover
    } else {
        val accentColor = HSLColor.fromRgb(color)
        val albumCovers = albums.mapNotNullTo(mutableSetOf()) { it.cover }
        val candidates = albumCovers.ifEmpty { songs.mapNotNullTo(mutableSetOf()) { it.cover } }
        candidates.minByOrNull {
            val coverHsb = it.colorPalette.first().hsb()
            // Multiplied by how important each component is
            5 * coverHsb.hueDistance(accentColor) / 180f +
                    (coverHsb.lightness - accentColor.lightness).absoluteValue +
                    (coverHsb.saturation - accentColor.saturation).absoluteValue
        }
    }
}

@Composable
private fun PagerBottomBar(
    pagerState: PagerState,
    pagerPanels: List<Panel>,
    selectPanel: (Panel) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    player: PlayerController,
    modifier: Modifier = Modifier,
) {
    val activePanel by remember(pagerState, pagerPanels) {
        derivedStateOf { pagerPanels[pagerState.currentPage] }
    }
    SemifusaBottomBar(
        selectedPanel = activePanel,
        selectPanel = selectPanel,
        openSettings = openSettings,
        closeApp = closeApp,
        player = player,
        modifier = modifier,
    )
}

data class LibraryExtended(
    val library: Library,
    val sortedLib: Library,
    val filteredLib: Library,
    val listItems: List<SongListItem>,
)

@Composable
private fun MainContent(
    modifier: Modifier,
    large: Boolean,
    isLandscape: Boolean,
    height: Dp,
    selectedPanel: Panel,
    visiblePanels: List<Panel>,
    selectPanel: (Panel) -> Unit,
    library: Library?,
    listOptions: SongListOptions,
    setListOptions: (SongListOptions) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    libraryTab: LibraryHeaderTab?,
    selectLibraryTab: (LibraryHeaderTab?) -> Unit,
    libraryViewMode: LibraryViewMode,
    onSelectLibraryViewMode: (LibraryViewMode) -> Unit,
    onAlbumClickFromGrid: (Album) -> Unit,
    onArtistClickFromGrid: (Artist) -> Unit,
    selectedFolderPath: String?,
    onSelectFolderPath: (String?) -> Unit,
    showPlaylistsInLibrary: Boolean,
    setShowPlaylistsInLibrary: (Boolean) -> Unit,
    pagerState: PagerState,
    pagerPanels: List<Panel>,
    flightController: AlbumCoverFlightController,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val sortKey = listOptions.sortKey()
    val sortedLibState = produceState<Library?>(
        initialValue = remember(library, sortKey) { library?.let { if (it.songs.size <= 300) it.sort(listOptions) else null } },
        key1 = library,
        key2 = sortKey,
    ) {
        val lib = library
        if (lib == null) {
            value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            lib.sort(listOptions)
        }
    }
    val sortedLib = sortedLibState.value

    var debouncedQuery by remember { mutableStateOf(listOptions.queryFilter) }
    LaunchedEffect(listOptions.queryFilter) {
        if (listOptions.queryFilter.isEmpty()) {
            debouncedQuery = ""
        } else {
            delay(110L)
            debouncedQuery = listOptions.queryFilter
        }
    }

    val effectiveFilterOptions = remember(listOptions, debouncedQuery) {
        if (debouncedQuery == listOptions.queryFilter) listOptions
        else listOptions.copy(queryFilter = debouncedQuery)
    }

    val libraryExtendedState = produceState<LibraryExtended?>(
        initialValue = null,
        key1 = library,
        key2 = sortedLib,
        key3 = effectiveFilterOptions,
    ) {
        val lib = library
        val sorted = sortedLib
        if (lib == null || sorted == null) {
            if (lib == null) value = null
            return@produceState
        }
        value = withContext(Dispatchers.Default) {
            val filteredLib = sorted.filter(effectiveFilterOptions)
            LibraryExtended(
                library = lib,
                sortedLib = sorted,
                filteredLib = filteredLib,
                listItems = filteredLib.toListItems(effectiveFilterOptions),
            )
        }
    }
    val libraryExtended = libraryExtendedState.value

    // This is done like this to avoid recompositions when the song changes
    val libraryScrollState = remember { mutableStateOf<LazyListState?>(null) }
    val albumGridState = rememberLazyGridState()
    val artistGridState = rememberLazyGridState()
    val flatSongListState = rememberLazyListState()
    val folderListState = rememberLazyListState()
    val folderSongsState = rememberLazyListState()
    rememberInjectedLazySongListState(
        height = height,
        items = libraryExtended?.listItems.orEmpty(),
        tryNotToScroll = true,
        sortOrder = listOptions.sortKey(),
        state = libraryScrollState
    )

    var showLyrics by remember { mutableStateOf(false) }

    if (large) {
        val parentUiActive = LocalUiActive.current
        val leftPanels = remember { listOf(Panel.HOME, Panel.LIBRARY, Panel.QUEUE) }
        val initialLeftIndex = leftPanels.indexOf(selectedPanel).coerceAtLeast(0)
        val leftPagerState = rememberPagerState(
            initialPage = initialLeftIndex,
            pageCount = { leftPanels.size },
        )

        // Sync external panel changes (button tap, Player song title -> Library, etc.) into the left pager
        LaunchedEffect(selectedPanel) {
            val idx = leftPanels.indexOf(selectedPanel)
            if (idx >= 0 && leftPagerState.currentPage != idx) {
                leftPagerState.animateScrollToPage(idx)
            }
        }

        // Sync user swipe gestures on the left half back to selectedPanel
        LaunchedEffect(leftPagerState) {
            snapshotFlow { leftPagerState.settledPage }.collect { page ->
                val panel = leftPanels.getOrNull(page)
                if (panel != null && panel != selectedPanel) {
                    selectPanel(panel)
                }
            }
        }

        Row(modifier = modifier) {
            HorizontalPager(
                state = leftPagerState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight(),
                beyondViewportPageCount = 1,
                key = { page -> leftPanels[page] },
            ) { page ->
                val isPageActive by remember(leftPagerState, page, parentUiActive) {
                    derivedStateOf {
                        parentUiActive && (
                            leftPagerState.currentPage == page ||
                                leftPagerState.targetPage == page ||
                                leftPagerState.isScrollInProgress
                            )
                    }
                }
                CompositionLocalProvider(LocalUiActive provides isPageActive) {
                    PanelContent(
                        panel = leftPanels[page],
                        libraryExtended = libraryExtended,
                        listOptions = listOptions,
                        setListOptions = setListOptions,
                        openSettings = openSettings,
                        closeApp = closeApp,
                        libraryTab = libraryTab,
                        selectLibraryTab = selectLibraryTab,
                        libraryViewMode = libraryViewMode,
                        onSelectLibraryViewMode = onSelectLibraryViewMode,
                        onAlbumClickFromGrid = onAlbumClickFromGrid,
                        onArtistClickFromGrid = onArtistClickFromGrid,
                        selectedFolderPath = selectedFolderPath,
                        onSelectFolderPath = onSelectFolderPath,
                        showPlaylistsInLibrary = showPlaylistsInLibrary,
                        setShowPlaylistsInLibrary = setShowPlaylistsInLibrary,
                        libraryScrollState = libraryScrollState,
                        albumGridState = albumGridState,
                        artistGridState = artistGridState,
                        flatSongListState = flatSongListState,
                        folderListState = folderListState,
                        folderSongsState = folderSongsState,
                        flightController = flightController,
                        cs = cs,
                        player = player,
                        large = true,
                        isLandscape = isLandscape,
                        showLyrics = showLyrics,
                        setShowLyrics = { showLyrics = it },
                        selectedPanel = selectedPanel,
                        selectPanel = selectPanel,
                    )
                }
            }

            if (Panel.PLAYER in visiblePanels) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight(),
                ) {
                    PanelContent(
                        panel = Panel.PLAYER,
                        libraryExtended = libraryExtended,
                        listOptions = listOptions,
                        setListOptions = setListOptions,
                        openSettings = openSettings,
                        closeApp = closeApp,
                        libraryTab = libraryTab,
                        selectLibraryTab = selectLibraryTab,
                        libraryViewMode = libraryViewMode,
                        onSelectLibraryViewMode = onSelectLibraryViewMode,
                        onAlbumClickFromGrid = onAlbumClickFromGrid,
                        onArtistClickFromGrid = onArtistClickFromGrid,
                        selectedFolderPath = selectedFolderPath,
                        onSelectFolderPath = onSelectFolderPath,
                        showPlaylistsInLibrary = showPlaylistsInLibrary,
                        setShowPlaylistsInLibrary = setShowPlaylistsInLibrary,
                        libraryScrollState = libraryScrollState,
                        albumGridState = albumGridState,
                        artistGridState = artistGridState,
                        flatSongListState = flatSongListState,
                        folderListState = folderListState,
                        folderSongsState = folderSongsState,
                        flightController = flightController,
                        cs = cs,
                        player = player,
                        large = true,
                        isLandscape = isLandscape,
                        showLyrics = showLyrics,
                        setShowLyrics = { showLyrics = it },
                        selectedPanel = selectedPanel,
                        selectPanel = selectPanel,
                    )
                }
            }
        }
    } else {
        val parentUiActive = LocalUiActive.current
        // Defer composing off-screen adjacent pages (Playlists/Player) until after frame 1 for faster cold start
        var beyondPageCount by remember { mutableIntStateOf(0) }
        LaunchedEffect(Unit) {
            withFrameNanos { }
            beyondPageCount = 1
        }
        HorizontalPager(
            state = pagerState,
            modifier = modifier,
            beyondViewportPageCount = beyondPageCount,
            key = { page -> pagerPanels[page] },
        ) { page ->
            // Gate per-page GPU/animation loops so off-screen beyondViewport pages (e.g. PlayerUI) stay idle
            val isPageActive by remember(pagerState, page, parentUiActive) {
                derivedStateOf {
                    parentUiActive && (
                        pagerState.currentPage == page ||
                            pagerState.targetPage == page ||
                            pagerState.isScrollInProgress
                        )
                }
            }
            CompositionLocalProvider(LocalUiActive provides isPageActive) {
                PanelContent(
                    panel = pagerPanels[page],
                    libraryExtended = libraryExtended,
                    listOptions = listOptions,
                    setListOptions = setListOptions,
                    openSettings = openSettings,
                    closeApp = closeApp,
                    libraryTab = libraryTab,
                    selectLibraryTab = selectLibraryTab,
                    libraryViewMode = libraryViewMode,
                    onSelectLibraryViewMode = onSelectLibraryViewMode,
                    onAlbumClickFromGrid = onAlbumClickFromGrid,
                    onArtistClickFromGrid = onArtistClickFromGrid,
                    selectedFolderPath = selectedFolderPath,
                    onSelectFolderPath = onSelectFolderPath,
                    showPlaylistsInLibrary = showPlaylistsInLibrary,
                    setShowPlaylistsInLibrary = setShowPlaylistsInLibrary,
                    libraryScrollState = libraryScrollState,
                    albumGridState = albumGridState,
                    artistGridState = artistGridState,
                    flatSongListState = flatSongListState,
                    folderListState = folderListState,
                    folderSongsState = folderSongsState,
                    flightController = flightController,
                    cs = cs,
                    player = player,
                    large = false,
                    isLandscape = isLandscape,
                    showLyrics = showLyrics,
                    setShowLyrics = { showLyrics = it },
                    selectedPanel = selectedPanel,
                    selectPanel = selectPanel,
                )
            }
        }
    }
}

@Composable
private fun PanelContent(
    panel: Panel,
    libraryExtended: LibraryExtended?,
    listOptions: SongListOptions,
    setListOptions: (SongListOptions) -> Unit,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    libraryTab: LibraryHeaderTab?,
    selectLibraryTab: (LibraryHeaderTab?) -> Unit,
    libraryViewMode: LibraryViewMode,
    onSelectLibraryViewMode: (LibraryViewMode) -> Unit,
    onAlbumClickFromGrid: (Album) -> Unit,
    onArtistClickFromGrid: (Artist) -> Unit,
    selectedFolderPath: String?,
    onSelectFolderPath: (String?) -> Unit,
    showPlaylistsInLibrary: Boolean,
    setShowPlaylistsInLibrary: (Boolean) -> Unit,
    libraryScrollState: State<LazyListState?>,
    albumGridState: LazyGridState,
    artistGridState: LazyGridState,
    flatSongListState: LazyListState,
    folderListState: LazyListState,
    folderSongsState: LazyListState,
    flightController: AlbumCoverFlightController,
    cs: CoroutineScope,
    player: PlayerController,
    large: Boolean,
    isLandscape: Boolean,
    showLyrics: Boolean,
    setShowLyrics: (Boolean) -> Unit,
    selectedPanel: Panel,
    selectPanel: (Panel) -> Unit,
) {
    val showToolbar = false
    when (panel) {
        LIBRARY -> {
            Box(Modifier.fillMaxSize()) {
                LibraryContainer(
                    library = libraryExtended,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { libraryExtended ->
                    val controller = remember(cs, libraryExtended, player, selectLibraryTab) {
                        SongQueueController(
                            cs,
                            libraryExtended.sortedLib,
                            libraryExtended.filteredLib.songs.map { it.uniqueKey },
                            player
                        ) {
                            selectLibraryTab(null)
                        }
                    }
                    CompositionLocalProvider(LocalAlbumCoverFlight provides flightController) {
                        val albumDetailScrollState = rememberLazyListState()
                        val showNoResults = listOptions.queryFilter.isNotEmpty() && libraryExtended.filteredLib.songs.isEmpty()
                        Box(modifier = Modifier.fillMaxSize()) {
                            LibraryHeader(
                                modifier = Modifier.fillMaxSize(),
                                library = libraryExtended.library,
                                options = listOptions,
                                setOptions = setListOptions,
                                tab = libraryTab,
                                setTab = selectLibraryTab,
                                viewMode = libraryViewMode,
                                onSelectViewMode = onSelectLibraryViewMode,
                                showToolbar = showToolbar,
                                openSettings = openSettings,
                                closeApp = closeApp,
                                showPlaylistsMode = showPlaylistsInLibrary,
                                onTogglePlaylistsMode = { setShowPlaylistsInLibrary(!showPlaylistsInLibrary) },
                                isAtTop = {
                                    when {
                                        showPlaylistsInLibrary -> true
                                        showNoResults -> true
                                        libraryViewMode == LibraryViewMode.ALBUM_GRID && listOptions.albumFilter == null ->
                                            albumGridState.firstVisibleItemIndex == 0 && albumGridState.firstVisibleItemScrollOffset == 0
                                        libraryViewMode == LibraryViewMode.ALBUM_GRID && listOptions.albumFilter != null ->
                                            albumDetailScrollState.firstVisibleItemIndex == 0 && albumDetailScrollState.firstVisibleItemScrollOffset == 0
                                        libraryViewMode == LibraryViewMode.FLAT_SONGS ->
                                            flatSongListState.firstVisibleItemIndex == 0 && flatSongListState.firstVisibleItemScrollOffset == 0
                                        libraryViewMode == LibraryViewMode.ARTIST_GRID &&
                                            listOptions.artistFilter == null &&
                                            listOptions.albumFilter == null ->
                                            artistGridState.firstVisibleItemIndex == 0 && artistGridState.firstVisibleItemScrollOffset == 0
                                        libraryViewMode == LibraryViewMode.FOLDER_LIST -> {
                                            val st = if (selectedFolderPath == null) folderListState else folderSongsState
                                            st.firstVisibleItemIndex == 0 && st.firstVisibleItemScrollOffset == 0
                                        }
                                        else -> libraryScrollState.value?.let {
                                            it.firstVisibleItemIndex == 0 && it.firstVisibleItemScrollOffset == 0
                                        } ?: true
                                    }
                                },
                            ) { topContentPadding ->
                                val flatMixedSongs = remember(libraryExtended, listOptions.songSorter, libraryViewMode) {
                                    if (libraryViewMode == LibraryViewMode.FLAT_SONGS) {
                                        libraryExtended.filteredLib.songs.sortedWith(listOptions.songSorter.comparator.orNoop())
                                    } else {
                                        emptyList()
                                    }
                                }
                                val targetViewMode = when {
                                    showNoResults -> 0
                                    libraryViewMode == LibraryViewMode.ALBUM_GRID && listOptions.albumFilter == null -> 1
                                    libraryViewMode == LibraryViewMode.FLAT_SONGS -> 2
                                    libraryViewMode == LibraryViewMode.ARTIST_GRID &&
                                        listOptions.artistFilter == null &&
                                        listOptions.albumFilter == null -> 3
                                    libraryViewMode == LibraryViewMode.FOLDER_LIST -> 4
                                    else -> 5
                                }
                                val hasNonAlbumFilter = listOptions.artistFilter != null ||
                                    listOptions.playlistFilter != null ||
                                    listOptions.queryFilter.isNotEmpty()
                                val gridAlbums = if (!hasNonAlbumFilter) {
                                    libraryExtended.sortedLib.albums
                                } else {
                                    libraryExtended.filteredLib.albums
                                }
                                val gridSongsByAlbum = if (!hasNonAlbumFilter) {
                                    libraryExtended.sortedLib.songsByAlbum
                                } else {
                                    libraryExtended.filteredLib.songsByAlbum
                                }
                                // Keep the last full artist/query-filtered grid during the 1-frame async transition back from an album
                                var savedAlbumGridState by remember {
                                    mutableStateOf<Pair<List<Album>, Map<Album, List<Song>>>?>(null)
                                }
                                if (targetViewMode == 1 && (!hasNonAlbumFilter || gridAlbums.size > 1)) {
                                    savedAlbumGridState = gridAlbums to gridSongsByAlbum
                                }
                                val effectiveGridAlbums = if (hasNonAlbumFilter && gridAlbums.size <= 1) {
                                    savedAlbumGridState?.first ?: gridAlbums
                                } else {
                                    gridAlbums
                                }
                                val effectiveGridSongsByAlbum = if (hasNonAlbumFilter && gridAlbums.size <= 1) {
                                    savedAlbumGridState?.second ?: gridSongsByAlbum
                                } else {
                                    gridSongsByAlbum
                                }
                                val isAlbumGridFlow = !showPlaylistsInLibrary && !showNoResults && libraryViewMode == LibraryViewMode.ALBUM_GRID
                                if (showPlaylistsInLibrary) {
                                    PlaylistsUI(
                                        library = libraryExtended.library,
                                        player = player,
                                        openSettings = openSettings,
                                        closeApp = closeApp,
                                        topContentPadding = topContentPadding,
                                    )
                                } else if (isAlbumGridFlow) {
                                    // Keep AlbumGridUI permanently mounted while viewing an opened album so
                                    // pressing Back NEVER recreates 12+ tiles, NEVER re-runs BoxWithConstraints/FadeIn,
                                    // NEVER resets scroll Y, and flies back at a locked 120 FPS!
                                    val isViewingAlbum = listOptions.albumFilter != null
                                    val gridAlphaState = androidx.compose.animation.core.animateFloatAsState(
                                        targetValue = if (isViewingAlbum) 0f else 1f,
                                        animationSpec = tween(durationMillis = 220),
                                        label = "albumGridAlpha",
                                    )
                                    val hasSongSubFilter = listOptions.playlistFilter != null || listOptions.queryFilter.isNotEmpty()
                                    val currentAlbumDetail = remember(
                                        libraryExtended.sortedLib,
                                        libraryExtended.filteredLib,
                                        listOptions.albumFilter,
                                        hasSongSubFilter,
                                    ) {
                                        val key = listOptions.albumFilter ?: return@remember null
                                        val sourceLib = if (hasSongSubFilter) libraryExtended.filteredLib else libraryExtended.sortedLib
                                        val album = sourceLib.albums.firstOrNull { it.uniqueKey == key }
                                            ?: libraryExtended.sortedLib.albums.firstOrNull { it.uniqueKey == key }
                                            ?: return@remember null
                                        val songs = sourceLib.songsByAlbum[album]
                                            ?: libraryExtended.sortedLib.songsByAlbum[album]
                                            ?: return@remember null
                                        val maxTrack = album.stats.maxTrackNumber
                                        Pair(maxTrack, listOf<SongListItem>(SongListItem.AlbumListItem(album, songs)))
                                    }
                                    var lastAlbumDetail by remember {
                                        mutableStateOf<Pair<Int?, List<SongListItem>>>(null to emptyList())
                                    }
                                    if (currentAlbumDetail != null) {
                                        lastAlbumDetail = currentAlbumDetail
                                    }
                                    LaunchedEffect(listOptions.albumFilter) {
                                        if (listOptions.albumFilter != null) {
                                            albumDetailScrollState.scrollToItem(0)
                                        }
                                    }
                                    Box(
                                        Modifier
                                            .fillMaxSize()
                                            .clipToBounds()
                                            .onGloballyPositioned { coords ->
                                                if (coords.isAttached) {
                                                    flightController.containerOffsetInRoot = coords.positionInRoot()
                                                }
                                            }
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .graphicsLayer {
                                                    alpha = gridAlphaState.value
                                                    compositingStrategy = CompositingStrategy.ModulateAlpha
                                                }
                                        ) {
                                            val albumLetterIndex = remember(effectiveGridAlbums, listOptions.albumSorter, listOptions.artistSorter) {
                                                if (effectiveGridAlbums.size < 8) emptyMap()
                                                else LinkedHashMap<Char, Int>().apply {
                                                    val useArtistName = listOptions.artistSorter != ArtistSorter.NONE &&
                                                        listOptions.albumSorter != AlbumSorter.ALPHABETICAL &&
                                                        listOptions.albumSorter != AlbumSorter.ALPHABETICAL_DESC
                                                    effectiveGridAlbums.forEachIndexed { idx, album ->
                                                        val key = alphabetBucket(if (useArtistName) album.artist.name else album.title)
                                                        putIfAbsent(key, idx)
                                                    }
                                                }
                                            }
                                            AlbumGridUI(
                                                albums = effectiveGridAlbums,
                                                songsByAlbum = effectiveGridSongsByAlbum,
                                                state = albumGridState,
                                                onAlbumClick = { album ->
                                                    if (!isViewingAlbum) onAlbumClickFromGrid(album)
                                                },
                                                controller = controller,
                                                contentPadding = PaddingValues(
                                                    start = 8.dp,
                                                    end = if (albumLetterIndex.size >= 4) 24.dp else 8.dp,
                                                    top = topContentPadding + 8.dp,
                                                    bottom = 128.dp,
                                                ),
                                            )
                                            if (!isViewingAlbum && albumLetterIndex.size >= 4) {
                                                AlphabetFastScroller(
                                                    letterToIndex = albumLetterIndex,
                                                    onScrollToIndex = { targetIdx ->
                                                        cs.launch { albumGridState.scrollToItem(targetIdx) }
                                                    },
                                                    modifier = Modifier
                                                        .align(Alignment.CenterEnd)
                                                        .padding(top = topContentPadding + 12.dp, bottom = 92.dp),
                                                )
                                            }
                                        }
                                        AnimatedVisibility(
                                            visible = isViewingAlbum,
                                            enter = fadeIn(tween(220)),
                                            exit = fadeOut(tween(220)),
                                        ) {
                                            SongListUI(
                                                lastAlbumDetail.first,
                                                lastAlbumDetail.second,
                                                { albumDetailScrollState },
                                                controller,
                                                contentPadding = PaddingValues(
                                                    top = topContentPadding,
                                                    bottom = 128.dp,
                                                ),
                                            )
                                        }
                                        AlbumCoverFlightOverlay(controller = flightController)
                                    }
                                } else {
                                    Crossfade(
                                        targetState = targetViewMode,
                                        animationSpec = tween(durationMillis = 220),
                                        label = "libraryViewMode",
                                    ) { mode ->
                                        when (mode) {
                                            0 -> LibraryNoSearchResultsComposable { setListOptions(listOptions.removeSearch()) }
                                            1 -> AlbumGridUI(
                                                albums = effectiveGridAlbums,
                                                songsByAlbum = effectiveGridSongsByAlbum,
                                                state = albumGridState,
                                                onAlbumClick = onAlbumClickFromGrid,
                                                controller = controller,
                                                contentPadding = PaddingValues(
                                                    start = 8.dp,
                                                    end = 8.dp,
                                                    top = topContentPadding + 8.dp,
                                                    bottom = 128.dp,
                                                ),
                                            )
                                            2 -> {
                                                val songLetterIndex = remember(flatMixedSongs) {
                                                    if (flatMixedSongs.size < 12) emptyMap()
                                                    else LinkedHashMap<Char, Int>().apply {
                                                        flatMixedSongs.forEachIndexed { idx, s ->
                                                            putIfAbsent(alphabetBucket(s.title), idx)
                                                        }
                                                    }
                                                }
                                                Box(Modifier.fillMaxSize()) {
                                                    FlatSongListUI(
                                                        songs = flatMixedSongs,
                                                        maxTrackNumber = libraryExtended.filteredLib.stats.maxTrackNumber,
                                                        state = flatSongListState,
                                                        controller = controller,
                                                        contentPadding = PaddingValues(
                                                            start = 12.dp,
                                                            end = if (songLetterIndex.size >= 4) 28.dp else 12.dp,
                                                            top = topContentPadding + 4.dp,
                                                            bottom = 128.dp,
                                                        ),
                                                    )
                                                    if (songLetterIndex.size >= 4) {
                                                        AlphabetFastScroller(
                                                            letterToIndex = songLetterIndex,
                                                            onScrollToIndex = { targetIdx ->
                                                                cs.launch { flatSongListState.scrollToItem(targetIdx) }
                                                            },
                                                            modifier = Modifier
                                                                .align(Alignment.CenterEnd)
                                                                .padding(top = topContentPadding + 12.dp, bottom = 92.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            3 -> {
                                                val artistLetterIndex = remember(libraryExtended.filteredLib.artists) {
                                                    if (libraryExtended.filteredLib.artists.size < 8) emptyMap()
                                                    else LinkedHashMap<Char, Int>().apply {
                                                        libraryExtended.filteredLib.artists.forEachIndexed { idx, a ->
                                                            putIfAbsent(alphabetBucket(a.name), idx)
                                                        }
                                                    }
                                                }
                                                Box(Modifier.fillMaxSize()) {
                                                    ArtistGridUI(
                                                        artists = libraryExtended.filteredLib.artists,
                                                        songsByArtist = libraryExtended.filteredLib.songsByArtist,
                                                        state = artistGridState,
                                                        onArtistClick = onArtistClickFromGrid,
                                                        contentPadding = PaddingValues(
                                                            start = 8.dp,
                                                            end = if (artistLetterIndex.size >= 4) 24.dp else 8.dp,
                                                            top = topContentPadding + 8.dp,
                                                            bottom = 128.dp,
                                                        ),
                                                    )
                                                    if (artistLetterIndex.size >= 4) {
                                                        AlphabetFastScroller(
                                                            letterToIndex = artistLetterIndex,
                                                            onScrollToIndex = { targetIdx ->
                                                                cs.launch { artistGridState.scrollToItem(targetIdx) }
                                                            },
                                                            modifier = Modifier
                                                                .align(Alignment.CenterEnd)
                                                                .padding(top = topContentPadding + 12.dp, bottom = 92.dp),
                                                        )
                                                    }
                                                }
                                            }
                                            4 -> FolderListUI(
                                                songs = libraryExtended.filteredLib.songs,
                                                maxTrackNumber = libraryExtended.filteredLib.stats.maxTrackNumber,
                                                selectedFolderPath = selectedFolderPath,
                                                onSelectFolder = onSelectFolderPath,
                                                folderListState = folderListState,
                                                folderSongsState = folderSongsState,
                                                controller = controller,
                                                contentPadding = PaddingValues(
                                                    start = 12.dp,
                                                    end = 12.dp,
                                                    top = topContentPadding + 4.dp,
                                                    bottom = 128.dp,
                                                ),
                                            )
                                            else -> SongListUI(
                                                libraryExtended.filteredLib.stats.maxTrackNumber,
                                                libraryExtended.listItems,
                                                { checkNotNull(libraryScrollState.value) },
                                                controller,
                                                contentPadding = PaddingValues(
                                                    top = topContentPadding,
                                                    bottom = 128.dp,
                                                ),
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

        HOME -> {
            Box(Modifier.fillMaxSize()) {
                LibraryContainer(
                    state = libraryExtended?.library.toUIState(false),
                    library = libraryExtended,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { libraryExtended ->
                    HomeUI(
                        library = libraryExtended?.library,
                        player = player,
                        openSettings = openSettings,
                        onOpenPlayer = { selectPanel(PLAYER) },
                        onOpenPlaylistsInLibrary = {
                            setShowPlaylistsInLibrary(true)
                            selectPanel(LIBRARY)
                        },
                    )
                }
            }
        }

        QUEUE -> {
            Box(Modifier.fillMaxSize()) {
                LibraryContainer(
                    state = libraryExtended?.library.toUIState(false),
                    library = libraryExtended,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { libraryExtended ->
                    libraryExtended as LibraryExtended
                    SongQueueUI(
                        sortedLibrary = libraryExtended.sortedLib,
                        showToolbar = showToolbar,
                        openSettings = openSettings,
                        closeApp = closeApp,
                        modifier = Modifier
                            .windowInsetsPadding(
                                WindowInsets.statusBars
                                    .union(WindowInsets.displayCutout)
                                    .only(WindowInsetsSides.Top)
                            )
                            .padding(top = 4.dp),
                    )
                }
            }
        }

        PLAYER -> {
            val hideBottomNavButtons by Preferences.hideBottomNavButtons.state
            val playerBottomBarPadding = if (hideBottomNavButtons) 0.dp else 74.dp
            WindowDraggableArea {
                Box(
                    if (!large) Modifier.fillMaxSize().padding(bottom = playerBottomBarPadding).navigationBarsPadding()
                    else Modifier.fillMaxSize()
                ) {
                    Box(
                        if (large) Modifier.fillMaxSize().padding(bottom = playerBottomBarPadding).navigationBarsPadding()
                        else Modifier.fillMaxSize()
                    ) {
                        PlayerUI(
                            showToolbar = showToolbar,
                            showLyrics = showLyrics,
                            openSettings = openSettings,
                            setShowLyrics = setShowLyrics,
                            closeApp = closeApp,
                            large = large,
                            isLandscape = isLandscape,
                            selectedPanel = selectedPanel,
                            selectPanel = selectPanel,
                            onOpenAlbum = { album ->
                                setShowPlaylistsInLibrary(false)
                                onSelectFolderPath(null)
                                selectLibraryTab(null)
                                setListOptions(
                                    listOptions.copy(
                                        artistFilter = null,
                                        albumFilter = album.uniqueKey,
                                        playlistFilter = null,
                                        queryFilter = "",
                                    )
                                )
                                selectPanel(LIBRARY)
                            },
                        )
                    }
                    if (large) {
                        SemifusaBottomBar(
                            selectedPanel = selectedPanel,
                            selectPanel = selectPanel,
                            openSettings = openSettings,
                            closeApp = closeApp,
                            player = player,
                            modifier = Modifier.align(Alignment.BottomCenter),
                            panels = listOf(Panel.LIBRARY, Panel.QUEUE),
                        )
                    }
                }
            }
        }
    }
}

private enum class LibraryUIState {
    EMPTY, LOADING, NORMAL
}

private fun Library?.toUIState(handleEmpty: Boolean = true): LibraryUIState {
    return when {
        this == null -> LOADING
        handleEmpty && songs.isEmpty() -> EMPTY
        else -> NORMAL
    }
}

@OptIn(ExperimentalAnimationApi::class)
@Composable
private fun <T> LibraryContainer(
    state: LibraryUIState,
    library: T?,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    f: @Composable (T?) -> Unit
) {
    val transition = updateTransition(state to library)
    transition.Crossfade(contentKey = { it.first }) { (state, lib) ->
        when (state) {
            EMPTY -> LibraryEmptyComposable(openSettings, closeApp)
            LOADING -> LoadingLibraryComposable(openSettings, closeApp)
            NORMAL -> f(lib)
        }
    }
}

@Composable
private fun LibraryContainer(
    library: LibraryExtended?,
    openSettings: () -> Unit,
    closeApp: () -> Unit,
    f: @Composable (LibraryExtended) -> Unit
) {
    LibraryContainer(
        state = library?.library.toUIState(),
        library = library,
        openSettings = openSettings,
        closeApp = closeApp,
    ) { lib ->
        f(lib as LibraryExtended)
    }
}

@Composable
private fun LoadingLibraryComposable(openSettings: () -> Unit, closeApp: () -> Unit) {
    WindowDraggableArea {
        Column(Modifier.statusBarsPadding()) {
            AppToolbar(openSettings = openSettings, closeApp = closeApp)
            BigMessage(
                Modifier.fillMaxSize(),
                Icons.Default.LibraryMusic,
            ) {
                CircularProgressIndicator()
            }
        }
    }
}

@Composable
private fun LibraryEmptyComposable(openSettings: () -> Unit, closeApp: () -> Unit) {
    WindowDraggableArea {
        Column(Modifier.statusBarsPadding()) {
            AppToolbar(openSettings = openSettings, closeApp = closeApp)
            BigMessage(
                Modifier.fillMaxSize(),
                Icons.Default.LibraryMusic,
                stringResource(Res.string.empty_library),
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { Preferences.requestLibraryRescan() }) {
                        Text(stringResource(Res.string.reload_library))
                    }
                    OutlinedButton(openSettings) {
                        Text(stringResource(Res.string.action_open_settings))
                    }
                }
            }
        }
    }
}

@Composable
private fun LibraryNoSearchResultsComposable(clearSearch: () -> Unit) {
    WindowDraggableArea {
        BigMessage(
            Modifier.fillMaxSize(),
            Icons.Default.SearchOff,
            stringResource(Res.string.no_search_results),
        ) {
            Button(clearSearch) {
                Text(stringResource(Res.string.action_remove_filter))
            }
        }
    }
}
