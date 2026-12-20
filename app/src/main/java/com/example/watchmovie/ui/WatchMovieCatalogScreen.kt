package com.example.watchmovie.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LocalMovies
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.MovieProgressEntity
import com.example.watchmovie.data.toMediaItem
import com.example.watchmovie.model.DomainResolutionStatus
import com.example.watchmovie.model.WatchCatalogSnapshot
import com.example.watchmovie.model.WatchCategory
import com.example.watchmovie.model.WatchMediaItem

@Composable
fun WatchMovieCatalogScreen(
    resolutionStatus: DomainResolutionStatus,
    catalog: WatchCatalogSnapshot?,
    isLoading: Boolean,
    selectedCategory: WatchCategory?,
    continueWatching: List<MovieProgressEntity>,
    recentEpisodes: List<MovieProgressEntity>,
    myList: List<MovieMyListEntity>,
    onSelectCategory: (WatchCategory?) -> Unit,
    onPlayItem: (WatchMediaItem) -> Unit,
    onResumeProgress: (MovieProgressEntity) -> Unit,
    onOpenDetail: (WatchMediaItem) -> Unit,
    onToggleMyList: (WatchMediaItem) -> Unit,
    onRemoveContinueWatching: (String) -> Unit,
    onRefresh: () -> Unit,
    onOpenSearch: () -> Unit,
    onOpenDirectUrl: () -> Unit
) {
    val hero = catalog?.heroItem
    val isHeroInList = hero != null && myList.any { it.itemId == hero.id }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(WatchColors.Background)
            .testTag("watch_movie_catalog_screen"),
        contentPadding = PaddingValues(bottom = 110.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Rounded.LocalMovies,
                        contentDescription = null,
                        tint = WatchColors.AccentRed,
                        modifier = Modifier.size(26.dp)
                    )
                    Text(
                        text = "WATCH MOVIE",
                        color = Color.White,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Black,
                        letterSpacing = 1.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    IconButton(
                        onClick = onOpenDirectUrl,
                        modifier = Modifier.testTag("watch_direct_url_button")
                    ) {
                        Icon(Icons.Rounded.Link, contentDescription = "Play direct HTTPS stream URL", tint = Color.White)
                    }
                    IconButton(
                        onClick = onOpenSearch,
                        modifier = Modifier.testTag("watch_header_search_button")
                    ) {
                        Icon(Icons.Rounded.Search, contentDescription = "Search movies and series", tint = Color.White)
                    }
                }
            }
        }

        if (hero != null) {
            item {
                HeroBanner(
                    item = hero,
                    isInMyList = isHeroInList,
                    onPlay = { onPlayItem(hero) },
                    onOpenDetail = { onOpenDetail(hero) },
                    onToggleMyList = { onToggleMyList(hero) },
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        if (resolutionStatus is DomainResolutionStatus.ChallengeRequired || resolutionStatus is DomainResolutionStatus.Unavailable) {
            item {
                SourceStatusBanner(
                    status = resolutionStatus,
                    onRetry = onRefresh,
                    onOpenDirectUrl = onOpenDirectUrl,
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
                Spacer(modifier = Modifier.height(14.dp))
            }
        }

        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = selectedCategory == null,
                    onClick = { onSelectCategory(null) },
                    label = { Text("All") },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WatchColors.AccentRed,
                        selectedLabelColor = Color.White,
                        containerColor = WatchColors.SurfaceCard,
                        labelColor = WatchColors.TextSecondary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
                WatchCategory.entries.forEach { cat ->
                    FilterChip(
                        selected = selectedCategory == cat,
                        onClick = { onSelectCategory(if (selectedCategory == cat) null else cat) },
                        label = { Text(cat.shortChipLabel) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = WatchColors.AccentRed,
                            selectedLabelColor = Color.White,
                            containerColor = WatchColors.SurfaceCard,
                            labelColor = WatchColors.TextSecondary
                        ),
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }

        if (continueWatching.isNotEmpty() && selectedCategory == null) {
            item {
                SectionHeader("Continue Watching")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(continueWatching, key = { it.progressKey }) { entry ->
                        ContinueWatchingCard(
                            progress = entry,
                            onResume = { onResumeProgress(entry) },
                            onRemove = { onRemoveContinueWatching(entry.progressKey) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        if (recentEpisodes.isNotEmpty() && selectedCategory == null) {
            item {
                SectionHeader("Recently Watched Episodes")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(recentEpisodes, key = { "ep_${it.progressKey}" }) { entry ->
                        ContinueWatchingCard(
                            progress = entry,
                            onResume = { onResumeProgress(entry) },
                            onRemove = { onRemoveContinueWatching(entry.progressKey) }
                        )
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        if (myList.isNotEmpty() && selectedCategory == null) {
            item {
                SectionHeader("My List")
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(myList.take(15), key = { "ml_${it.itemId}" }) { saved ->
                        val item = saved.toMediaItem()
                        MoviePosterCard(item = item, onClick = { onPlayItem(item) })
                    }
                }
                Spacer(modifier = Modifier.height(20.dp))
            }
        }

        if (isLoading && catalog == null) {
            items(3) { rowIdx ->
                Column(modifier = Modifier.padding(bottom = 20.dp)) {
                    ShimmerBox(
                        modifier = Modifier
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                            .width(160.dp)
                            .height(18.dp)
                            .clip(RoundedCornerShape(6.dp))
                    )
                    LazyRow(
                        contentPadding = PaddingValues(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(4) { col ->
                            ShimmerBox(
                                modifier = Modifier
                                    .width(128.dp)
                                    .height(192.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                        }
                    }
                }
            }
        } else if (catalog != null) {
            val orderedCategories = if (selectedCategory != null) {
                listOf(selectedCategory)
            } else {
                WatchCategory.entries
            }
            var shownAny = false
            orderedCategories.forEach { category ->
                val list = catalog.categories[category].orEmpty()
                if (list.isNotEmpty()) {
                    shownAny = true
                    item(key = "cat_${category.id}") {
                        SectionHeader(
                            title = category.title,
                            badge = if (category.isBanglaPriority) "BANGLA FIRST" else null
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(list, key = { "${category.id}_${it.id}" }) { movie ->
                                MoviePosterCard(item = movie, onClick = { onPlayItem(movie) })
                            }
                        }
                        Spacer(modifier = Modifier.height(22.dp))
                    }
                }
            }
            if (!shownAny) {
                item {
                    EmptyCatalogMessage(
                        title = selectedCategory?.let { "No titles in ${it.title}" } ?: "Catalog unavailable right now",
                        subtitle = if (selectedCategory != null) {
                            "No matching items were found in this section right now. Try All or refresh."
                        } else {
                            "Pull to retry or tap Play URL to stream a direct HTTPS video."
                        }
                    )
                }
            }
        } else if (!isLoading) {
            item {
                EmptyCatalogMessage(
                    title = "Catalog unavailable right now",
                    subtitle = "Pull to retry or tap Play URL to stream a direct HTTPS video."
                )
            }
        }
    }
}

@Composable
private fun HeroBanner(
    item: WatchMediaItem,
    isInMyList: Boolean,
    onPlay: () -> Unit,
    onOpenDetail: () -> Unit,
    onToggleMyList: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = WatchColors.SurfaceCard,
        modifier = modifier
            .fillMaxWidth()
            .height(296.dp)
            .border(1.dp, WatchColors.Outline, RoundedCornerShape(18.dp))
            .testTag("watch_hero_banner")
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val url = item.backdropUrl.ifBlank { item.posterUrl }
            if (url.isNotBlank()) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(context).data(url).crossfade(true).build(),
                    contentDescription = item.title,
                    contentScale = ContentScale.Crop,
                    loading = { ShimmerBox(Modifier.fillMaxSize()) },
                    error = { PosterFallback(item.title) },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                PosterFallback(item.title)
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0f to Color.Transparent,
                            0.42f to Color(0x660A0A0D),
                            1f to Color(0xF50A0A0D)
                        )
                    )
            )
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(18.dp)
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (item.isBanglaContent) {
                        BadgePill(text = "BANGLA", containerColor = WatchColors.AccentRed)
                    }
                    if (item.quality.isNotBlank()) {
                        BadgePill(text = item.quality, containerColor = Color.Black.copy(alpha = 0.72f))
                    }
                    if (item.rating.isNotBlank()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            Icon(Icons.Rounded.Star, contentDescription = null, tint = WatchColors.Gold, modifier = Modifier.size(12.dp))
                            Text(item.rating, color = WatchColors.Gold, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                val meta = listOf(item.year, item.language, item.ottPlatform)
                    .filter { it.isNotBlank() }
                    .joinToString(" \u00B7 ")
                if (meta.isNotBlank()) {
                    Text(meta, color = WatchColors.TextSecondary, style = MaterialTheme.typography.labelMedium)
                }
                Spacer(modifier = Modifier.height(12.dp))
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onPlay,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color.Black),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("watch_hero_play_button")
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Play", fontWeight = FontWeight.Bold, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenDetail,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("watch_hero_details_button")
                    ) {
                        Icon(Icons.Rounded.Info, contentDescription = "Details", modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Details", maxLines = 1)
                    }
                    IconButton(
                        onClick = onToggleMyList,
                        modifier = Modifier
                            .size(48.dp)
                            .border(1.dp, Color.White.copy(alpha = 0.45f), RoundedCornerShape(50))
                            .testTag("watch_hero_mylist_button")
                    ) {
                        Icon(
                            imageVector = if (isInMyList) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = if (isInMyList) "Remove from My List" else "Add to My List",
                            tint = Color.White
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, badge: String? = null) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Text(
            text = title,
            color = WatchColors.TextPrimary,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        if (badge != null) {
            BadgePill(text = badge, containerColor = WatchColors.AccentRedSoft, contentColor = WatchColors.AccentRedGlow)
        }
    }
}

@Composable
private fun EmptyCatalogMessage(title: String, subtitle: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp, vertical = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(Icons.Rounded.LocalMovies, contentDescription = null, tint = WatchColors.TextSecondary, modifier = Modifier.size(44.dp))
        Spacer(modifier = Modifier.height(10.dp))
        Text(title, color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Spacer(modifier = Modifier.height(6.dp))
        Text(subtitle, color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
    }
}
