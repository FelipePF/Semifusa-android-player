package io.github.felipepf.semifusa.ui

import android.content.res.Configuration
import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.PlayCircleFilled
import androidx.compose.material.icons.filled.SearchOff
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import io.github.felipepf.semifusa.utils.Preferences
import io.github.felipepf.semifusa.utils.hsb
import io.github.felipepf.semifusa.utils.throttle
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource
import kotlin.math.absoluteValue
import kotlin.time.Duration.Companion.milliseconds

enum class Panel(
    val icon: ImageVector,
    val label: StringResource,
) {
    PLAYLISTS(Icons.AutoMirrored.Default.PlaylistAdd, Res.string.main_menu_playlists),
    LIBRARY(Icons.Filled.Home, Res.string.main_menu_library),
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
    var rawListOptions by remember { mutableStateOf(SongListOptions()) }
    val listOptions = rawListOptions.adjust(library)
    val isAlbumGridMode by Preferences.libraryAlbumGridMode.state
    var gridAlbumEntryArtistFilter by remember { mutableStateOf<ArtistKey?>(null) }

    BackHandler(
        enabled = selectedPanel == LIBRARY && libraryTab == null && isAlbumGridMode && listOptions.albumFilter != null
    ) {
        rawListOptions = rawListOptions.copy(
            albumFilter = null,
            artistFilter = gridAlbumEntryArtistFilter,
        )
        gridAlbumEntryArtistFilter = null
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
                val libUIState by derivedStateOf {
                    if (player.queue != null) NORMAL else library.toUIState()
                }
                LibraryContainer(
                    state = libUIState,
                    library = library,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { lib ->
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                        val configuration = LocalConfiguration.current
                        val isLandscape = configuration.orientation == Configuration.ORIENTATION_LANDSCAPE || maxWidth > maxHeight
                        val large = maxWidth >= 600.dp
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
                        val pagerPanels = remember { listOf(PLAYLISTS, LIBRARY, PLAYER, QUEUE) }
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

                        Box(Modifier.fillMaxSize()) {
                            BoxWithConstraints(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .then(if (!large) Modifier.padding(bottom = 74.dp).navigationBarsPadding() else Modifier),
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
                                    setListOptions = { rawListOptions = it },
                                    openSettings = openSettings,
                                    closeApp = closeApp,
                                    libraryTab = libraryTab,
                                    selectLibraryTab = selectLibraryTab,
                                    isAlbumGridMode = isAlbumGridMode,
                                    setAlbumGridMode = { Preferences.libraryAlbumGridMode.set(it) },
                                    onAlbumClickFromGrid = { album ->
                                        gridAlbumEntryArtistFilter = rawListOptions.artistFilter
                                        rawListOptions = rawListOptions.withAlbumFilter(album.uniqueKey)
                                    },
                                    onClearGridEntryArtistFilter = { gridAlbumEntryArtistFilter = null },
                                    pagerState = pagerState,
                                    pagerPanels = pagerPanels,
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
    isAlbumGridMode: Boolean,
    setAlbumGridMode: (Boolean) -> Unit,
    onAlbumClickFromGrid: (Album) -> Unit,
    onClearGridEntryArtistFilter: () -> Unit,
    pagerState: PagerState,
    pagerPanels: List<Panel>,
) {
    val cs = rememberCoroutineScope()
    val player = playerController.current
    val libraryExtended = remember(library, listOptions) {
        library?.let {
            val sortedLib = library.sort(listOptions)
            val filteredLib = sortedLib.filter(listOptions)
            LibraryExtended(
                library = library,
                sortedLib = sortedLib,
                filteredLib = filteredLib,
                listItems = filteredLib.toListItems(listOptions),
            )
        }

    }

    // This is done like this to avoid recompositions when the song changes
    val libraryScrollState = remember { mutableStateOf<LazyListState?>(null) }
    val albumGridState = rememberLazyGridState()
    rememberInjectedLazySongListState(
        height = height,
        items = libraryExtended?.listItems.orEmpty(),
        tryNotToScroll = true,
        sortOrder = listOptions.sortKey(),
        state = libraryScrollState
    )

    var showLyrics by remember { mutableStateOf(false) }

    if (large) {
        PanelContainer(modifier, Panel.entriesSet, visiblePanels) { panel ->
            PanelContent(
                panel = panel,
                libraryExtended = libraryExtended,
                listOptions = listOptions,
                setListOptions = setListOptions,
                openSettings = openSettings,
                closeApp = closeApp,
                libraryTab = libraryTab,
                selectLibraryTab = selectLibraryTab,
                isAlbumGridMode = isAlbumGridMode,
                setAlbumGridMode = setAlbumGridMode,
                onAlbumClickFromGrid = onAlbumClickFromGrid,
                onClearGridEntryArtistFilter = onClearGridEntryArtistFilter,
                libraryScrollState = libraryScrollState,
                albumGridState = albumGridState,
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
                    isAlbumGridMode = isAlbumGridMode,
                    setAlbumGridMode = setAlbumGridMode,
                    onAlbumClickFromGrid = onAlbumClickFromGrid,
                    onClearGridEntryArtistFilter = onClearGridEntryArtistFilter,
                    libraryScrollState = libraryScrollState,
                    albumGridState = albumGridState,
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
    isAlbumGridMode: Boolean,
    setAlbumGridMode: (Boolean) -> Unit,
    onAlbumClickFromGrid: (Album) -> Unit,
    onClearGridEntryArtistFilter: () -> Unit,
    libraryScrollState: State<LazyListState?>,
    albumGridState: LazyGridState,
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
                    LibraryHeader(
                        modifier = Modifier.fillMaxSize().statusBarsPadding(),
                        library = libraryExtended.library,
                        options = listOptions,
                        setOptions = setListOptions,
                        tab = libraryTab,
                        setTab = selectLibraryTab,
                        isAlbumGridMode = isAlbumGridMode,
                        onToggleAlbumGridMode = {
                            selectLibraryTab(null)
                            if (!isAlbumGridMode) {
                                onClearGridEntryArtistFilter()
                                if (listOptions.albumFilter != null) {
                                    setListOptions(listOptions.withAlbumFilter(null))
                                }
                                setAlbumGridMode(true)
                            } else {
                                setAlbumGridMode(false)
                            }
                        },
                        showToolbar = showToolbar,
                        openSettings = openSettings,
                        closeApp = closeApp,
                    ) {
                        val showNoResults = listOptions.queryFilter.isNotEmpty() && libraryExtended.filteredLib.songs.isEmpty()
                        val showAlbumGrid = isAlbumGridMode && listOptions.albumFilter == null
                        Crossfade(
                            targetState = when {
                                showNoResults -> 0
                                showAlbumGrid -> 1
                                else -> 2
                            }
                        ) { mode ->
                            when (mode) {
                                0 -> LibraryNoSearchResultsComposable { setListOptions(listOptions.removeSearch()) }
                                1 -> AlbumGridUI(
                                    albums = libraryExtended.filteredLib.albums,
                                    songsByAlbum = libraryExtended.filteredLib.songsByAlbum,
                                    state = albumGridState,
                                    onAlbumClick = onAlbumClickFromGrid,
                                )
                                else -> SongListUI(
                                    libraryExtended.filteredLib.stats.maxTrackNumber,
                                    libraryExtended.listItems,
                                    { checkNotNull(libraryScrollState.value) },
                                    controller
                                )
                            }
                        }
                    }
                }
                if (large && isLandscape) {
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

        PLAYLISTS -> {
            Box(Modifier.fillMaxSize()) {
                LibraryContainer(
                    state = libraryExtended?.library.toUIState(false),
                    library = libraryExtended,
                    openSettings = openSettings,
                    closeApp = closeApp,
                ) { libraryExtended ->
                    PlaylistsUI(
                        library = libraryExtended?.library,
                        player = player,
                        openSettings = openSettings,
                        closeApp = closeApp,
                        modifier = Modifier.statusBarsPadding(),
                    )
                }
                if (large && isLandscape) {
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
                        modifier = Modifier.statusBarsPadding(),
                    )
                }
                if (large && isLandscape) {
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

        PLAYER -> {
            WindowDraggableArea {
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
                )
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
