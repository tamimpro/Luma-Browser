package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.SubcomposeAsyncImage
import coil.request.ImageRequest
import com.example.core.UrlUtils
import kotlin.math.abs

private val monogramPalette = listOf(
    Color(0xFF7C9BFF),
    Color(0xFF5EEAD4),
    Color(0xFFFFB74D),
    Color(0xFFFF7A90),
    Color(0xFFB388FF),
    Color(0xFF64B5F6),
    Color(0xFF81C784),
    Color(0xFF4DD0E1)
)

@Composable
fun SiteFavicon(
    url: String,
    title: String,
    faviconUrlOverride: String = "",
    size: Dp = 24.dp,
    cornerRadius: Dp = 6.dp,
    modifier: Modifier = Modifier
) {
    val resolvedFavicon = remember(url, faviconUrlOverride) {
        faviconUrlOverride.ifBlank { UrlUtils.buildFaviconUrl(url) }
    }
    val host = remember(url) { UrlUtils.extractHost(url) }
    val letter = remember(title, host) {
        (title.trim().firstOrNull() ?: host.firstOrNull() ?: '?')
            .uppercaseChar()
            .toString()
    }
    val badgeColor = remember(host, title) {
        val seed = (host.ifBlank { title }).hashCode()
        monogramPalette[abs(seed) % monogramPalette.size]
    }

    val shape = RoundedCornerShape(cornerRadius)
    Box(
        modifier = modifier
            .size(size)
            .clip(shape),
        contentAlignment = Alignment.Center
    ) {
        if (resolvedFavicon.isBlank()) {
            MonogramBadge(letter = letter, tint = badgeColor, size = size)
        } else {
            val context = LocalContext.current
            SubcomposeAsyncImage(
                model = remember(resolvedFavicon, context) {
                    ImageRequest.Builder(context)
                        .data(resolvedFavicon)
                        .crossfade(true)
                        .build()
                },
                contentDescription = title,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
                loading = {
                    MonogramBadge(letter = letter, tint = badgeColor, size = size)
                },
                error = {
                    MonogramBadge(letter = letter, tint = badgeColor, size = size)
                }
            )
        }
    }
}

@Composable
private fun MonogramBadge(
    letter: String,
    tint: Color,
    size: Dp
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(tint.copy(alpha = 0.2f)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = letter,
            style = if (size <= 20.dp) {
                MaterialTheme.typography.labelSmall
            } else {
                MaterialTheme.typography.titleMedium
            },
            fontWeight = FontWeight.Bold,
            color = tint
        )
    }
}
