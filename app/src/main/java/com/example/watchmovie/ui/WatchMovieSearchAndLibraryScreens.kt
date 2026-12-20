package com.example.watchmovie.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.watchmovie.data.MovieHistoryEntity
import com.example.watchmovie.data.MovieMyListEntity
import com.example.watchmovie.data.toMediaItem
import com.example.watchmovie.model.WatchLanguageUtils
import com.example.watchmovie.model.WatchMediaItem

private val LANGUAGE_FILTERS = listOf("All", "Bangla", "Bangla Dubbed", "Hindi", "South Indian", "English", "Korean", "Japanese")
private val GENRE_FILTERS = listOf("All", "Action", "Thriller", "Drama", "Romance", "Comedy", "Horror", "Sci-Fi", "Crime", "Animation")

@Composable
fun WatchMovieSearchScreen(
    searchState: WatchSearchState,
    catalogItems: List<WatchMediaItem>,
    recentSearches: List<String>,
    onQueryChange: (String) -> Unit,
    onSubmitSearch: (String) -> Unit,
    onSelectLanguage: (String) -> Unit,
    onSelectGenre: (String) -> Unit,
    onClearRecentSearches: () -> Unit,
    onOpenDetail: (WatchMediaItem) -> Unit
) {
    val pool = if (searchState.query.trim().length >= 2 && searchState.remoteResults.isNotEmpty()) {
        searchState.remoteResults
    } else if (searchState.query.trim().length >= 2) {
        catalogItems.filter { it.title.contains(searchState.query.trim(), ignoreCase = true) }
    } else {
        catalogItems
    }
    val filtered = pool.filter { item ->
        val langOk = searchState.selectedLanguage == "All" ||
            item.language.contains(searchState.selectedLanguage, ignoreCase = true) ||
            item.title.contains(searchState.selectedLanguage, ignoreCase = true)
        val genreOk = searchState.selectedGenre == "All" ||
            item.genres.any { it.equals(searchState.selectedGenre, ignoreCase = true) }
        langOk && genreOk
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WatchColors.Background)
            .statusBarsPadding()
            .testTag("watch_movie_search_screen")
    ) {
        Text(
            text = "Search",
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
        )

        OutlinedTextField(
            value = searchState.query,
            onValueChange = onQueryChange,
            placeholder = { Text("Movies, Bangla series, OTT...", color = WatchColors.TextSecondary) },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null, tint = WatchColors.TextSecondary) },
            trailingIcon = {
                if (searchState.query.isNotEmpty()) {
                    IconButton(onClick = { onQueryChange("") }) {
                        Icon(Icons.Rounded.Close, contentDescription = "Clear search", tint = Color.White)
                    }
                }
            },
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSubmitSearch(searchState.query) }),
            colors = OutlinedTextFieldDefaults.colors(
                focusedTextColor = Color.White,
                unfocusedTextColor = Color.White,
                focusedBorderColor = WatchColors.AccentRed,
                unfocusedBorderColor = WatchColors.Outline,
                focusedContainerColor = WatchColors.SurfaceCard,
                unfocusedContainerColor = WatchColors.SurfaceCard
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .testTag("watch_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            LANGUAGE_FILTERS.forEach { lang ->
                FilterChip(
                    selected = searchState.selectedLanguage == lang,
                    onClick = { onSelectLanguage(lang) },
                    label = { Text(lang) },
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

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            GENRE_FILTERS.forEach { genre ->
                FilterChip(
                    selected = searchState.selectedGenre == genre,
                    onClick = { onSelectGenre(genre) },
                    label = { Text(genre) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = WatchColors.AccentRedSoft,
                        selectedLabelColor = WatchColors.AccentRedGlow,
                        containerColor = WatchColors.SurfaceCard,
                        labelColor = WatchColors.TextSecondary
                    ),
                    modifier = Modifier.heightIn(min = 48.dp)
                )
            }
        }

        val suggestions = if (searchState.query.isBlank()) recentSearches else searchState.suggestions
        if (suggestions.isNotEmpty() && searchState.query.length < 2) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = if (searchState.query.isBlank()) "Recent Searches" else "Suggestions",
                    color = WatchColors.TextSecondary,
                    style = MaterialTheme.typography.labelMedium
                )
                if (searchState.query.isBlank()) {
                    TextButton(onClick = onClearRecentSearches) {
                        Text("Clear", color = WatchColors.AccentRedGlow)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestions.forEach { s ->
                    FilterChip(
                        selected = false,
                        onClick = {
                            onQueryChange(s)
                            onSubmitSearch(s)
                        },
                        label = { Text(s, maxLines = 1) },
                        modifier = Modifier.heightIn(min = 48.dp)
                    )
                }
            }
        }

        if (searchState.isSearching) {
            Box(modifier = Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = WatchColors.AccentRed, strokeWidth = 2.5.dp)
            }
        }

        searchState.errorMessage?.let { msg ->
            Text(
                text = msg,
                color = WatchColors.AccentRedGlow,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)
            )
        }

        if (filtered.isEmpty() && !searchState.isSearching) {
            Box(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (searchState.query.isBlank()) {
                        "Type a movie or series name, or pick a language/genre filter."
                    } else {
                        "No matching results found for \"${searchState.query}\"."
                    },
                    color = WatchColors.TextSecondary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                modifier = Modifier.weight(1f)
            ) {
                items(filtered, key = { it.id }) { item ->
                    MoviePosterCard(item = item, onClick = { onOpenDetail(item) }, width = 120.dp)
                }
            }
        }
    }
}

@Composable
fun WatchMovieMyListScreen(
    myList: List<MovieMyListEntity>,
    onOpenDetail: (WatchMediaItem) -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WatchColors.Background)
            .statusBarsPadding()
            .testTag("watch_movie_mylist_screen")
    ) {
        Text(
            text = "My List",
            color = Color.White,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Black,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)
        )
        if (myList.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Rounded.Bookmark, contentDescription = null, tint = WatchColors.TextSecondary, modifier = Modifier.size(44.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("Your list is empty", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Tap + My List on any movie or series to save it here.", color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 112.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 110.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(myList, key = { it.itemId }) { saved ->
                    val item = saved.toMediaItem()
                    MoviePosterCard(item = item, onClick = { onOpenDetail(item) }, width = 120.dp)
                }
            }
        }
    }
}

@Composable
fun WatchMovieHistoryScreen(
    history: List<MovieHistoryEntity>,
    onOpenDetail: (WatchMediaItem) -> Unit,
    onDeleteItem: (Long) -> Unit,
    onClearAll: () -> Unit
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(WatchColors.Background)
            .statusBarsPadding()
            .testTag("watch_movie_history_screen")
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Viewing History",
                color = Color.White,
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Black
            )
            if (history.isNotEmpty()) {
                TextButton(onClick = onClearAll) {
                    Text("Clear all", color = WatchColors.AccentRedGlow)
                }
            }
        }
        if (history.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(32.dp)) {
                    Icon(Icons.Rounded.History, contentDescription = null, tint = WatchColors.TextSecondary, modifier = Modifier.size(44.dp))
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("No viewing history yet", color = Color.White, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Movies and episodes you watch appear here with resume progress.", color = WatchColors.TextSecondary, style = MaterialTheme.typography.bodySmall)
                }
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 110.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(history, key = { it.id }) { entry ->
                    val frac = WatchLanguageUtils.progressFraction(entry.positionMs, entry.durationMs)
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = WatchColors.SurfaceCard,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(0.8.dp, WatchColors.Outline, RoundedCornerShape(12.dp))
                            .clip(RoundedCornerShape(12.dp))
                            .clickable { onOpenDetail(entry.toMediaItem()) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(88.dp)
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(WatchColors.SurfaceElevated)
                            ) {
                                if (entry.posterUrl.isNotBlank()) {
                                    SubcomposeAsyncImage(
                                        model = ImageRequest.Builder(context).data(entry.posterUrl).crossfade(true).build(),
                                        contentDescription = entry.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    PosterFallback(entry.title)
                                }
                                if (frac > 0f) {
                                    LinearProgressIndicator(
                                        progress = { frac },
                                        color = WatchColors.AccentRed,
                                        trackColor = Color.White.copy(alpha = 0.25f),
                                        modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(3.dp)
                                    )
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text(entry.title, color = Color.White, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                val sub = buildString {
                                    if (entry.episodeNumber > 0) append("S${entry.seasonNumber}:E${entry.episodeNumber} \u00B7 ")
                                    append(WatchLanguageUtils.formatDuration(entry.positionMs))
                                    if (entry.durationMs > 0L) append(" / ${WatchLanguageUtils.formatDuration(entry.durationMs)}")
                                }
                                Text(sub, color = WatchColors.TextSecondary, fontSize = 11.sp)
                            }
                            IconButton(onClick = { onDeleteItem(entry.id) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = "Remove from history", tint = WatchColors.TextSecondary)
                            }
                        }
                    }
                }
            }
        }
    }
}
