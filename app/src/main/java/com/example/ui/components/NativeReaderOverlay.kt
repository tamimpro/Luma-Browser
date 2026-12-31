package com.example.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.TextFields
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.core.ReaderAppearancePrefs
import com.example.core.ReaderArticle
import com.example.core.ReaderBlock
import com.example.core.ReaderFontFamily
import com.example.core.ReaderLineSpacing
import com.example.core.ReaderTheme

@Composable
fun NativeReaderOverlay(
    article: ReaderArticle,
    prefs: ReaderAppearancePrefs,
    onUpdatePrefs: (ReaderAppearancePrefs) -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier
) {
    var showAppearance by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val bgColor = Color(prefs.theme.bgArgb)
    val textColor = Color(prefs.theme.textArgb)
    val secondaryColor = Color(prefs.theme.secondaryArgb)
    val cardColor = Color(prefs.theme.cardArgb)
    val accentColor = MaterialTheme.colorScheme.primary
    val composeFont = remember(prefs.fontFamily) {
        when (prefs.fontFamily) {
            ReaderFontFamily.SERIF -> FontFamily.Serif
            ReaderFontFamily.SANS -> FontFamily.SansSerif
            ReaderFontFamily.MONO -> FontFamily.Monospace
        }
    }

    val readProgress by remember {
        derivedStateOf {
            val total = listState.layoutInfo.totalItemsCount.coerceAtLeast(1)
            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
            ((lastVisible + 1).toFloat() / total.toFloat()).coerceIn(0f, 1f)
        }
    }

    BackHandler {
        if (showAppearance) {
            showAppearance = false
        } else {
            onClose()
        }
    }

    Surface(
        color = bgColor,
        modifier = modifier
            .fillMaxSize()
            .testTag("native_reader_overlay")
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            // Top bar with reading progress
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.testTag("reader_close_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Exit Reading Mode",
                        tint = textColor
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = article.siteName.ifBlank { "Reading Mode" },
                        color = textColor,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "${article.readingMinutes} min read \u00B7 ${article.wordCount} words",
                        color = secondaryColor,
                        style = MaterialTheme.typography.labelSmall,
                        maxLines = 1
                    )
                }
                IconButton(
                    onClick = { showAppearance = !showAppearance },
                    modifier = Modifier.testTag("reader_appearance_button")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.TextFields,
                        contentDescription = "Appearance settings",
                        tint = if (showAppearance) accentColor else textColor
                    )
                }
            }

            LinearProgressIndicator(
                progress = { readProgress },
                color = accentColor,
                trackColor = secondaryColor.copy(alpha = 0.2f),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(2.5.dp)
            )

            AnimatedVisibility(
                visible = showAppearance,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Surface(
                    color = cardColor,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("reader_appearance_panel")
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Theme swatches
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            ReaderTheme.entries.forEach { t ->
                                val selected = prefs.theme == t
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable { onUpdatePrefs(prefs.copy(theme = t)) }
                                        .padding(vertical = 6.dp)
                                        .testTag("reader_theme_${t.name.lowercase()}")
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(34.dp)
                                            .clip(CircleShape)
                                            .background(Color(t.bgArgb))
                                            .border(
                                                width = if (selected) 2.5.dp else 1.dp,
                                                color = if (selected) accentColor else secondaryColor.copy(alpha = 0.45f),
                                                shape = CircleShape
                                            )
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = t.label,
                                        color = if (selected) accentColor else textColor,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
                                    )
                                }
                            }
                        }

                        // Font family + size
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ReaderFontFamily.entries.forEach { family ->
                                    FilterChip(
                                        selected = prefs.fontFamily == family,
                                        onClick = { onUpdatePrefs(prefs.copy(fontFamily = family)) },
                                        label = { Text(family.label, maxLines = 1) },
                                        modifier = Modifier.heightIn(min = 48.dp)
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = {
                                        val next = (prefs.fontSizeSp - 1.5f).coerceAtLeast(14f)
                                        onUpdatePrefs(prefs.copy(fontSizeSp = next))
                                    },
                                    modifier = Modifier.testTag("reader_font_smaller")
                                ) {
                                    Icon(Icons.Rounded.Remove, contentDescription = "Decrease font size", tint = textColor)
                                }
                                Text(
                                    text = "${prefs.fontSizeSp.toInt()}",
                                    color = textColor,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold
                                )
                                IconButton(
                                    onClick = {
                                        val next = (prefs.fontSizeSp + 1.5f).coerceAtMost(26f)
                                        onUpdatePrefs(prefs.copy(fontSizeSp = next))
                                    },
                                    modifier = Modifier.testTag("reader_font_larger")
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = "Increase font size", tint = textColor)
                                }
                            }
                        }

                        // Line spacing presets
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ReaderLineSpacing.entries.forEach { spacing ->
                                FilterChip(
                                    selected = prefs.lineSpacing == spacing,
                                    onClick = { onUpdatePrefs(prefs.copy(lineSpacing = spacing)) },
                                    label = { Text("${spacing.label} spacing", maxLines = 1) },
                                    modifier = Modifier.heightIn(min = 48.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Editorial article body
            Box(
                modifier = Modifier
                    .fillMaxSize(),
                contentAlignment = Alignment.TopCenter
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(horizontal = 22.dp, vertical = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 680.dp)
                ) {
                    item(key = "reader_header") {
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            Text(
                                text = article.title,
                                color = textColor,
                                fontFamily = composeFont,
                                fontSize = (prefs.fontSizeSp + 8f).sp,
                                lineHeight = (prefs.fontSizeSp + 14f).sp,
                                fontWeight = FontWeight.Bold
                            )
                            val metaLine = buildList {
                                if (article.author.isNotBlank()) add(article.author)
                                if (article.publishedAt.isNotBlank()) add(article.publishedAt.take(16))
                                if (article.siteName.isNotBlank()) add(article.siteName)
                            }.joinToString(" \u00B7 ")
                            if (metaLine.isNotBlank()) {
                                Text(
                                    text = metaLine,
                                    color = secondaryColor,
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            HorizontalDivider(color = secondaryColor.copy(alpha = 0.25f))
                        }
                    }

                    if (article.heroImageUrl.isNotBlank()) {
                        item(key = "reader_hero") {
                            AsyncImage(
                                model = article.heroImageUrl,
                                contentDescription = article.title,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(16f / 9f)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(cardColor)
                            )
                        }
                    }

                    items(
                        items = article.blocks.withIndex().toList(),
                        key = { (idx, _) -> "rb_$idx" }
                    ) { (_, block) ->
                        when (block) {
                            is ReaderBlock.Heading -> {
                                val boost = when (block.level) {
                                    1 -> 7f
                                    2 -> 4f
                                    3 -> 2f
                                    else -> 1f
                                }
                                Text(
                                    text = block.text,
                                    color = textColor,
                                    fontFamily = composeFont,
                                    fontSize = (prefs.fontSizeSp + boost).sp,
                                    lineHeight = ((prefs.fontSizeSp + boost) * 1.3f).sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(top = 8.dp)
                                )
                            }
                            is ReaderBlock.Paragraph -> {
                                Text(
                                    text = block.text,
                                    color = textColor,
                                    fontFamily = composeFont,
                                    fontSize = prefs.fontSizeSp.sp,
                                    lineHeight = (prefs.fontSizeSp * prefs.lineSpacing.multiplier).sp
                                )
                            }
                            is ReaderBlock.ListItem -> {
                                Row(
                                    modifier = Modifier.padding(start = 6.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    Text(
                                        text = "\u2022",
                                        color = accentColor,
                                        fontSize = prefs.fontSizeSp.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = block.text,
                                        color = textColor,
                                        fontFamily = composeFont,
                                        fontSize = prefs.fontSizeSp.sp,
                                        lineHeight = (prefs.fontSizeSp * prefs.lineSpacing.multiplier).sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            is ReaderBlock.Quote -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(cardColor)
                                        .border(BorderStroke(0.dp, Color.Transparent))
                                        .padding(14.dp),
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(3.dp)
                                            .heightIn(min = 28.dp)
                                            .background(accentColor, RoundedCornerShape(2.dp))
                                    )
                                    Text(
                                        text = block.text,
                                        color = textColor.copy(alpha = 0.9f),
                                        fontFamily = composeFont,
                                        fontStyle = FontStyle.Italic,
                                        fontSize = (prefs.fontSizeSp - 0.5f).sp,
                                        lineHeight = (prefs.fontSizeSp * prefs.lineSpacing.multiplier).sp,
                                        modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                            is ReaderBlock.Code -> {
                                Surface(
                                    color = cardColor,
                                    shape = RoundedCornerShape(10.dp),
                                    border = BorderStroke(1.dp, secondaryColor.copy(alpha = 0.25f)),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .horizontalScroll(rememberScrollState())
                                            .padding(14.dp)
                                    ) {
                                        Text(
                                            text = block.text,
                                            color = textColor,
                                            fontFamily = FontFamily.Monospace,
                                            fontSize = (prefs.fontSizeSp - 3f).coerceAtLeast(12f).sp,
                                            lineHeight = ((prefs.fontSizeSp - 2f).coerceAtLeast(13f) * 1.45f).sp
                                        )
                                    }
                                }
                            }
                            is ReaderBlock.Image -> {
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    AsyncImage(
                                        model = block.url,
                                        contentDescription = block.caption.ifBlank { article.title },
                                        contentScale = ContentScale.FillWidth,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(cardColor)
                                    )
                                    if (block.caption.isNotBlank()) {
                                        Text(
                                            text = block.caption,
                                            color = secondaryColor,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontStyle = FontStyle.Italic
                                        )
                                    }
                                }
                            }
                        }
                    }

                    item(key = "reader_footer_spacer") {
                        Spacer(modifier = Modifier.height(64.dp))
                    }
                }
            }
        }
    }
}
