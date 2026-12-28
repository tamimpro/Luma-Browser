package com.example.watchmovie.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.IconButton
import androidx.compose.material3.TextButton
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.height
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRailItemDefaults
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScaffoldDefaults
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.example.ui.LocalOrientationController
import com.example.watchmovie.data.WatchMovieRepository
import com.example.watchmovie.player.WatchPlayerScreen

/**
 * Root container for the dedicated in-app Watch Movie streaming platform.
 * - Adaptive NavigationBar (phones) vs NavigationRail (tablets / landscape / DeX)
 * - Small floating popup "Browser" button to return cleanly to the browser -
 *   automatically DISAPPEARS while playing videos.
 */
@Composable
fun WatchMovieRoot(
    repository: WatchMovieRepository,
    onBackToBrowser: () -> Unit,
    onOpenUrlInBrowser: (String) -> Unit,
    onRequestPipForPlayer: () -> Unit,
    openOfflineNonce: Int = 0,
    watchViewModel: WatchMovieViewModel = viewModel(factory = WatchMovieViewModel.Factory(repository))
) {
    val route by watchViewModel.route.collectAsStateWithLifecycle()
    val resolutionStatus by watchViewModel.resolutionStatus.collectAsStateWithLifecycle()
    val catalog by watchViewModel.catalog.collectAsStateWithLifecycle()
    val isLoadingCatalog by watchViewModel.isLoadingCatalog.collectAsStateWithLifecycle()
    val selectedCategory by watchViewModel.selectedCategoryFilter.collectAsStateWithLifecycle()
    val detailState by watchViewModel.detailState.collectAsStateWithLifecycle()
    val isLoadingDetail by watchViewModel.isLoadingDetail.collectAsStateWithLifecycle()
    val detailError by watchViewModel.detailError.collectAsStateWithLifecycle()
    val detailProgress by watchViewModel.detailEpisodeProgress.collectAsStateWithLifecycle()
    val searchState by watchViewModel.searchState.collectAsStateWithLifecycle()
    val prefs by watchViewModel.prefs.collectAsStateWithLifecycle()
    val myList by watchViewModel.myList.collectAsStateWithLifecycle()
    val myListSubTab by watchViewModel.myListSubTab.collectAsStateWithLifecycle()
    val offlineVideos by watchViewModel.offlineVideos.collectAsStateWithLifecycle()
    val offlineLiveProgress by watchViewModel.offlineLiveProgress.collectAsStateWithLifecycle()
    val activeOfflineItems = remember(offlineVideos) {
        offlineVideos.filter {
            it.status == com.example.watchmovie.data.WatchOfflineStatus.DOWNLOADING ||
                it.status == com.example.watchmovie.data.WatchOfflineStatus.QUEUED
        }
    }
    val activeOfflineProgress = remember(activeOfflineItems) {
        if (activeOfflineItems.isEmpty()) -1f
        else activeOfflineItems.sumOf {
            com.example.watchmovie.data.WatchOfflinePolicy.progressFraction(it).toDouble()
        }.toFloat() / activeOfflineItems.size.toFloat()
    }
    val combinedProgressMap by watchViewModel.combinedProgressMap.collectAsStateWithLifecycle()
    val continueWatching by watchViewModel.continueWatching.collectAsStateWithLifecycle()
    val history by watchViewModel.history.collectAsStateWithLifecycle()
    val isVideoPlaying by watchViewModel.isVideoActivelyPlaying.collectAsStateWithLifecycle()
    val isResolvingPlayback by watchViewModel.isResolvingPlayback.collectAsStateWithLifecycle()
    val isSwitchingEpisode by watchViewModel.isSwitchingEpisode.collectAsStateWithLifecycle()
    val resolvingTitle by watchViewModel.resolvingPlaybackTitle.collectAsStateWithLifecycle()
    val showDirectUrlDialog by watchViewModel.showDirectUrlDialog.collectAsStateWithLifecycle()
    val toastMessage by watchViewModel.statusToast.collectAsStateWithLifecycle()
    val downloadBanner by watchViewModel.downloadBanner.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }

    LaunchedEffect(Unit) {
        watchViewModel.onEnterWatchMovie()
    }

    LaunchedEffect(openOfflineNonce) {
        if (openOfflineNonce > 0) {
            watchViewModel.openOfflineTab()
        }
    }

    LaunchedEffect(toastMessage) {
        val msg = toastMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        watchViewModel.consumeToast()
    }

    BackHandler {
        when {
            isResolvingPlayback -> watchViewModel.cancelResolvingPlayback()
            !watchViewModel.navigateBack() -> onBackToBrowser()
        }
    }

    val orientationHost = LocalOrientationController.current
    val isPlayerRoute = route is WatchMovieRoute.Player
    val showBackToBrowserPopup = !isPlayerRoute && !isVideoPlaying && !isResolvingPlayback

    LaunchedEffect(isPlayerRoute) {
        if (!isPlayerRoute) {
            orientationHost.onWatchPlayerActiveChanged(false)
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(if (isPlayerRoute) Color.Black else WatchColors.Background)
            .let { mod ->
                if (isPlayerRoute) mod
                else mod.windowInsetsPadding(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))
            }
            .testTag("watch_movie_root")
    ) {
        val useRail = maxWidth >= 600.dp
        val currentMainTab = (route as? WatchMovieRoute.Main)?.tab

        Scaffold(
            containerColor = if (isPlayerRoute) Color.Black else WatchColors.Background,
            contentWindowInsets = if (isPlayerRoute) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useRail && currentMainTab != null) {
                    NavigationBar(
                        containerColor = Color(0xFF0E0E14),
                        tonalElevation = 0.dp
                    ) {
                        WatchMovieTab.entries.forEach { tab ->
                            val selected = currentMainTab == tab
                            NavigationBarItem(
                                selected = selected,
                                onClick = { watchViewModel.selectTab(tab) },
                                icon = {
                                    WatchTabIconWithProgress(
                                        tab = tab,
                                        activeOfflineProgress = if (tab == WatchMovieTab.MY_LIST) activeOfflineProgress else -1f
                                    )
                                },
                                label = { Text(tabLabel(tab), maxLines = 1) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = WatchColors.AccentRed,
                                    selectedTextColor = Color.White,
                                    indicatorColor = WatchColors.AccentRedSoft,
                                    unselectedIconColor = WatchColors.TextSecondary,
                                    unselectedTextColor = WatchColors.TextSecondary
                                )
                            )
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (!useRail && currentMainTab != null) innerPadding.calculateBottomPadding() else 0.dp)
            ) {
                if (useRail && currentMainTab != null) {
                    NavigationRail(
                        containerColor = Color(0xFF0E0E14),
                        modifier = Modifier
                            .fillMaxHeight()
                            .statusBarsPadding()
                            .navigationBarsPadding()
                    ) {
                        Spacer(modifier = Modifier.weight(0.2f))
                        WatchMovieTab.entries.forEach { tab ->
                            val selected = currentMainTab == tab
                            NavigationRailItem(
                                selected = selected,
                                onClick = { watchViewModel.selectTab(tab) },
                                icon = {
                                    WatchTabIconWithProgress(
                                        tab = tab,
                                        activeOfflineProgress = if (tab == WatchMovieTab.MY_LIST) activeOfflineProgress else -1f
                                    )
                                },
                                label = { Text(tabLabel(tab)) },
                                colors = NavigationRailItemDefaults.colors(
                                    selectedIconColor = WatchColors.AccentRed,
                                    selectedTextColor = Color.White,
                                    indicatorColor = WatchColors.AccentRedSoft,
                                    unselectedIconColor = WatchColors.TextSecondary,
                                    unselectedTextColor = WatchColors.TextSecondary
                                )
                            )
                        }
                        Spacer(modifier = Modifier.weight(1f))
                    }
                }

                Box(modifier = Modifier.weight(1f).fillMaxHeight()) {
                    AnimatedContent(
                        targetState = route,
                        contentKey = { routeContentKey(it) },
                        transitionSpec = {
                            if (targetState is WatchMovieRoute.Player && initialState !is WatchMovieRoute.Player) {
                                (fadeIn(tween(240)) + scaleIn(initialScale = 0.98f, animationSpec = tween(240))) togetherWith
                                    fadeOut(tween(180))
                            } else {
                                fadeIn(tween(200)) togetherWith fadeOut(tween(160))
                            }
                        },
                        label = "watchMovieRoute"
                    ) { current ->
                        when (current) {
                            is WatchMovieRoute.Main -> when (current.tab) {
                                WatchMovieTab.HOME -> WatchMovieCatalogScreen(
                                    resolutionStatus = resolutionStatus,
                                    catalog = catalog,
                                    isLoading = isLoadingCatalog,
                                    selectedCategory = selectedCategory,
                                    continueWatching = continueWatching,
                                    myList = myList,
                                    onSelectCategory = { watchViewModel.selectCategoryFilter(it) },
                                    onPlayItem = { watchViewModel.playFromCard(it) },
                                    onResumeProgress = { watchViewModel.resumeFromProgress(it) },
                                    onOpenDetail = { watchViewModel.openDetail(it) },
                                    onToggleMyList = { watchViewModel.toggleMyList(it) },
                                    onRemoveContinueWatching = { watchViewModel.removeContinueWatching(it) },
                                    onRefresh = { watchViewModel.refreshCatalog(forceRefresh = true) },
                                    onOpenSearch = { watchViewModel.selectTab(WatchMovieTab.SEARCH) },
                                    onOpenDirectUrl = { watchViewModel.openDirectUrlDialog(true) }
                                )
                                WatchMovieTab.SEARCH -> WatchMovieSearchScreen(
                                    searchState = searchState,
                                    catalogItems = catalog?.allItems.orEmpty(),
                                    recentSearches = prefs.recentSearches,
                                    onQueryChange = { watchViewModel.onSearchQueryChanged(it) },
                                    onSubmitSearch = { watchViewModel.submitSearch(it) },
                                    onSelectLanguage = { watchViewModel.setSearchLanguage(it) },
                                    onSelectGenre = { watchViewModel.setSearchGenre(it) },
                                    onClearRecentSearches = { watchViewModel.clearRecentSearches() },
                                    onOpenDetail = { watchViewModel.openDetail(it) }
                                )
                                WatchMovieTab.MY_LIST -> WatchMovieMyListScreen(
                                    myList = myList,
                                    selectedSubTab = myListSubTab,
                                    offlineVideos = offlineVideos,
                                    offlineLiveProgress = offlineLiveProgress,
                                    offlineStorageSummary = remember(offlineVideos) {
                                        watchViewModel.computeOfflineStorageSummary(offlineVideos)
                                    },
                                    progressMap = combinedProgressMap,
                                    onSelectSubTab = { watchViewModel.selectMyListSubTab(it) },
                                    onOpenDetail = { watchViewModel.openDetail(it) },
                                    onPlayOffline = { watchViewModel.playOfflineVideo(it) },
                                    onPauseOffline = { watchViewModel.pauseOffline(it) },
                                    onResumeOffline = { watchViewModel.resumeOffline(it) },
                                    onRetryOffline = { watchViewModel.retryOffline(it) },
                                    onDeleteOffline = { watchViewModel.deleteOffline(it) },
                                    onDeleteOfflineSeries = { watchViewModel.deleteOfflineSeries(it) },
                                    onPauseAllOffline = { watchViewModel.pauseAllOffline() },
                                    onResumeAllOffline = { watchViewModel.resumeAllOffline() },
                                    onClearAllOffline = { watchViewModel.clearAllOffline() },
                                    onBrowseHome = { watchViewModel.selectTab(WatchMovieTab.HOME) },
                                    onOpenSearch = { watchViewModel.selectTab(WatchMovieTab.SEARCH) }
                                )
                                WatchMovieTab.HISTORY -> WatchMovieHistoryScreen(
                                    history = history,
                                    onOpenDetail = { watchViewModel.openDetail(it) },
                                    onDeleteItem = { watchViewModel.deleteHistoryItem(it) },
                                    onClearAll = { watchViewModel.clearHistory() }
                                )
                            }

                            is WatchMovieRoute.Detail -> {
                                val inList = myList.any { it.itemId == current.item.id }
                                val itemOfflineMap = remember(offlineVideos, current.item.id) {
                                    offlineVideos.filter { it.itemId == current.item.id }.associateBy { it.offlineKey }
                                }
                                WatchMovieDetailScreen(
                                    baseItem = current.item,
                                    detail = detailState?.takeIf { it.item.id == current.item.id },
                                    isLoading = isLoadingDetail,
                                    errorMessage = detailError,
                                    isInMyList = inList,
                                    prefs = prefs,
                                    progressMap = detailProgress,
                                    offlineMap = itemOfflineMap,
                                    offlineLiveProgress = offlineLiveProgress,
                                    onBack = {
                                        if (!watchViewModel.navigateBack()) onBackToBrowser()
                                    },
                                    onToggleMyList = { watchViewModel.toggleMyList(it) },
                                    onPlayStream = { item, stream, season, ep, allSeasons ->
                                        watchViewModel.playItem(item, stream, season, ep, allSeasons)
                                    },
                                    onOpenDirectUrl = { watchViewModel.openDirectUrlDialog(true) },
                                    onUpdateAutoplay = { watchViewModel.updateAutoplay(it) },
                                    onOpenRelated = { watchViewModel.openDetail(it) },
                                    onDownloadMovie = { item, detail -> watchViewModel.downloadMovie(item, detail) },
                                    onDownloadEpisode = { item, season, ep -> watchViewModel.downloadEpisode(item, season, ep) },
                                    onDownloadSeason = { item, season -> watchViewModel.downloadSeason(item, season) },
                                    onPauseOffline = { watchViewModel.pauseOffline(it) },
                                    onResumeOffline = { watchViewModel.resumeOffline(it) },
                                    onRetryOffline = { watchViewModel.retryOffline(it) },
                                    onOpenOfflineTab = { watchViewModel.openOfflineTab() },
                                    onRetryDetail = { watchViewModel.retryDetail(current.item) }
                                )
                            }

                            is WatchMovieRoute.Player -> {
                                WatchPlayerScreen(
                                    request = current.request,
                                    prefs = prefs,
                                    hasPreviousEpisode = watchViewModel.canJumpEpisode(-1),
                                    hasNextEpisode = watchViewModel.canJumpEpisode(+1),
                                    hasPlayableNextEpisode = watchViewModel.hasDirectPlayableNextEpisode(),
                                    isSwitchingEpisode = isSwitchingEpisode,
                                    episodeProgressMap = detailProgress,
                                    onPreviousEpisode = { watchViewModel.playAdjacentEpisode(-1) },
                                    onNextEpisode = { watchViewModel.playAdjacentEpisode(+1) },
                                    onSelectEpisode = { season, episode ->
                                        watchViewModel.selectEpisodeFromPlayer(season, episode)
                                    },
                                    onOpenExternalUrl = onOpenUrlInBrowser,
                                    onOpenDetails = { watchViewModel.openDetail(current.request.item) },
                                    onProgressTick = { req, pos, dur, audio, sub ->
                                        watchViewModel.onPlayerProgressTick(req, pos, dur, audio, sub)
                                    },
                                    onUpdateAutoplay = { watchViewModel.updateAutoplay(it) },
                                    onUpdateAudioLang = { watchViewModel.updateAudioLanguage(it) },
                                    onUpdateSubtitleLang = { lang, enabled -> watchViewModel.updateSubtitleLanguage(lang, enabled) },
                                    onUpdateSubtitleStyle = { size, opacity, color ->
                                        watchViewModel.updateSubtitleStyle(size, opacity, color)
                                    },
                                    onUpdateQualityHeight = { watchViewModel.updateQualityHeight(it) },
                                    onUpdateSpeed = { watchViewModel.updatePlaybackSpeed(it) },
                                    onPlayingChanged = { playing -> watchViewModel.setVideoActivelyPlaying(playing) },
                                    onRequestPip = {
                                        orientationHost.releaseWatchMovieOrientation("watch_root_pip", immediateDefault = true)
                                        onRequestPipForPlayer()
                                    },
                                    onExit = {
                                        orientationHost.onWatchPlayerActiveChanged(false)
                                        watchViewModel.navigateBack()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Small floating popup button for returning to Browser - strictly DISAPPEARS while playing videos.
        AnimatedVisibility(
            visible = showBackToBrowserPopup,
            enter = fadeIn() + scaleIn(initialScale = 0.85f),
            exit = fadeOut() + scaleOut(targetScale = 0.85f),
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .navigationBarsPadding()
                .padding(
                    end = 14.dp,
                    bottom = if (!useRail && currentMainTab != null) 92.dp else 20.dp
                )
        ) {
            Surface(
                onClick = onBackToBrowser,
                shape = RoundedCornerShape(50),
                color = WatchColors.SurfaceElevated.copy(alpha = 0.94f),
                shadowElevation = 8.dp,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .border(1.dp, WatchColors.AccentRed.copy(alpha = 0.55f), RoundedCornerShape(50))
                    .testTag("watch_back_to_browser_popup")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Public,
                        contentDescription = "Back to browser",
                        tint = WatchColors.AccentRedGlow,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Browser",
                        color = Color.White,
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }

        if (isResolvingPlayback) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.84f))
                    .testTag("watch_resolving_playback_overlay"),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    CircularProgressIndicator(
                        color = WatchColors.AccentRed,
                        strokeWidth = 3.dp,
                        modifier = Modifier.size(44.dp)
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Text(
                        text = resolvingTitle?.let { "Starting $it..." } ?: "Loading stream...",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    OutlinedButton(
                        onClick = { watchViewModel.cancelResolvingPlayback() },
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("watch_resolving_cancel_button")
                    ) {
                        Text("Cancel", color = Color.White)
                    }
                }
            }
        }

        // Top-screen download status banner so users immediately see when a download starts.
        AnimatedVisibility(
            visible = downloadBanner != null,
            enter = slideInVertically(initialOffsetY = { -it }) + fadeIn(tween(220)),
            exit = slideOutVertically(targetOffsetY = { -it }) + fadeOut(tween(180)),
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(top = 10.dp, start = 14.dp, end = 14.dp)
                .widthIn(max = 520.dp)
        ) {
            val banner = downloadBanner
            if (banner != null) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = WatchColors.SurfaceElevated.copy(alpha = 0.96f),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            if (banner.isError) WatchColors.AccentRed.copy(alpha = 0.7f) else WatchColors.AccentRedGlow.copy(alpha = 0.55f),
                            RoundedCornerShape(16.dp)
                        )
                        .testTag("watch_download_top_banner")
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 12.dp, top = 8.dp, bottom = 8.dp, end = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier.size(34.dp)
                        ) {
                            if (banner.isError) {
                                Icon(
                                    imageVector = Icons.Rounded.ErrorOutline,
                                    contentDescription = "Download error",
                                    tint = WatchColors.AccentRedGlow,
                                    modifier = Modifier.size(22.dp)
                                )
                            } else {
                                CircularProgressIndicator(
                                    color = WatchColors.AccentRedGlow,
                                    trackColor = Color.White.copy(alpha = 0.2f),
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.fillMaxSize()
                                )
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download started",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = banner.title,
                                color = Color.White,
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = banner.subtitle,
                                color = WatchColors.TextSecondary,
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!banner.isError) {
                            TextButton(
                                onClick = {
                                    watchViewModel.dismissDownloadBanner()
                                    watchViewModel.openOfflineTab()
                                },
                                modifier = Modifier
                                    .heightIn(min = 48.dp)
                                    .testTag("watch_download_top_banner_view")
                            ) {
                                Text(
                                    text = "View",
                                    color = WatchColors.AccentRedGlow,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                        IconButton(
                            onClick = { watchViewModel.dismissDownloadBanner() },
                            modifier = Modifier.testTag("watch_download_top_banner_close")
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss download notice",
                                tint = WatchColors.TextSecondary
                            )
                        }
                    }
                }
            }
        }

        if (showDirectUrlDialog) {
            DirectStreamUrlDialog(
                onDismiss = { watchViewModel.openDirectUrlDialog(false) },
                onPlay = { url, title -> watchViewModel.playDirectStreamUrl(url, title) }
            )
        }
    }
}

private fun tabIcon(tab: WatchMovieTab) = when (tab) {
    WatchMovieTab.HOME -> Icons.Rounded.Home
    WatchMovieTab.SEARCH -> Icons.Rounded.Search
    WatchMovieTab.MY_LIST -> Icons.Rounded.Bookmark
    WatchMovieTab.HISTORY -> Icons.Rounded.History
}

private fun routeContentKey(route: WatchMovieRoute): String = when (route) {
    is WatchMovieRoute.Main -> "main_${route.tab.name}"
    is WatchMovieRoute.Detail -> "detail_${route.item.id}"
    is WatchMovieRoute.Player -> "player"
}

@Composable
private fun WatchTabIconWithProgress(
    tab: WatchMovieTab,
    activeOfflineProgress: Float
) {
    if (activeOfflineProgress >= 0f) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(28.dp)) {
            if (activeOfflineProgress > 0.01f) {
                CircularProgressIndicator(
                    progress = { activeOfflineProgress },
                    color = WatchColors.AccentRedGlow,
                    trackColor = Color.White.copy(alpha = 0.22f),
                    strokeWidth = 2.dp,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                CircularProgressIndicator(
                    color = WatchColors.AccentRedGlow,
                    strokeWidth = 2.dp,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Icon(
                imageVector = tabIcon(tab),
                contentDescription = tabLabel(tab),
                modifier = Modifier.size(16.dp)
            )
        }
    } else {
        Icon(
            imageVector = tabIcon(tab),
            contentDescription = tabLabel(tab)
        )
    }
}

private fun tabLabel(tab: WatchMovieTab) = when (tab) {
    WatchMovieTab.HOME -> "Home"
    WatchMovieTab.SEARCH -> "Search"
    WatchMovieTab.MY_LIST -> "My List"
    WatchMovieTab.HISTORY -> "History"
}
