package com.example.core

import org.json.JSONObject

sealed interface ReaderBlock {
    data class Heading(val level: Int, val text: String) : ReaderBlock
    data class Paragraph(val text: String) : ReaderBlock
    data class ListItem(val text: String) : ReaderBlock
    data class Quote(val text: String) : ReaderBlock
    data class Code(val text: String) : ReaderBlock
    data class Image(val url: String, val caption: String) : ReaderBlock
}

data class ReaderArticle(
    val url: String,
    val title: String,
    val siteName: String,
    val author: String,
    val publishedAt: String,
    val heroImageUrl: String,
    val wordCount: Int,
    val readingMinutes: Int,
    val blocks: List<ReaderBlock>
)

enum class ReaderTheme(val label: String, val bgArgb: Long, val textArgb: Long, val secondaryArgb: Long, val cardArgb: Long) {
    LIGHT("Light", 0xFFFAF9F6L, 0xFF1A1C1EL, 0xFF5A6068L, 0xFFEFEDE7L),
    SEPIA("Sepia", 0xFFF4ECD8L, 0xFF3E3021L, 0xFF725E47L, 0xFFE9DFC6L),
    DARK("Dark", 0xFF12151CL, 0xFFE8ECF4L, 0xFF9EA8B8L, 0xFF1B202BL),
    AMOLED("AMOLED", 0xFF000000L, 0xFFE6EAF2L, 0xFF949EB0L, 0xFF101218L)
}

enum class ReaderFontFamily(val label: String) {
    SERIF("Serif"),
    SANS("Sans"),
    MONO("Mono")
}

enum class ReaderLineSpacing(val label: String, val multiplier: Float) {
    COMPACT("Tight", 1.38f),
    NORMAL("Normal", 1.62f),
    RELAXED("Airy", 1.85f)
}

data class ReaderAppearancePrefs(
    val theme: ReaderTheme = ReaderTheme.DARK,
    val fontFamily: ReaderFontFamily = ReaderFontFamily.SERIF,
    val fontSizeSp: Float = 18f,
    val lineSpacing: ReaderLineSpacing = ReaderLineSpacing.NORMAL
)

object ReaderArticleParser {

    fun parse(articleObj: JSONObject?): ReaderArticle? {
        if (articleObj == null) return null
        val title = articleObj.optString("title", "").trim()
        val blocksArr = articleObj.optJSONArray("blocks") ?: return null
        val parsedBlocks = mutableListOf<ReaderBlock>()
        for (i in 0 until blocksArr.length()) {
            val b = blocksArr.optJSONObject(i) ?: continue
            when (b.optString("type", "").lowercase()) {
                "heading" -> {
                    val text = b.optString("text", "").trim()
                    if (text.isNotEmpty()) {
                        parsedBlocks.add(ReaderBlock.Heading(b.optInt("level", 2).coerceIn(1, 4), text))
                    }
                }
                "paragraph" -> {
                    val text = b.optString("text", "").trim()
                    if (text.isNotEmpty()) parsedBlocks.add(ReaderBlock.Paragraph(text))
                }
                "listitem" -> {
                    val text = b.optString("text", "").trim()
                    if (text.isNotEmpty()) parsedBlocks.add(ReaderBlock.ListItem(text))
                }
                "quote" -> {
                    val text = b.optString("text", "").trim()
                    if (text.isNotEmpty()) parsedBlocks.add(ReaderBlock.Quote(text))
                }
                "code" -> {
                    val text = b.optString("text", "")
                    if (text.isNotBlank()) parsedBlocks.add(ReaderBlock.Code(text))
                }
                "image" -> {
                    val url = b.optString("url", "").trim()
                    if (url.startsWith("https://") || url.startsWith("http://")) {
                        parsedBlocks.add(ReaderBlock.Image(url, b.optString("caption", "").trim()))
                    }
                }
            }
        }
        if (parsedBlocks.isEmpty()) return null
        val wordCount = articleObj.optInt("wordCount", 0).coerceAtLeast(0)
        return ReaderArticle(
            url = articleObj.optString("url", "").trim(),
            title = title.ifBlank { "Reader View" },
            siteName = articleObj.optString("siteName", "").trim(),
            author = articleObj.optString("author", "").trim(),
            publishedAt = articleObj.optString("publishedAt", "").trim(),
            heroImageUrl = articleObj.optString("heroImageUrl", "").trim(),
            wordCount = wordCount,
            readingMinutes = articleObj.optInt("readingMinutes", (wordCount / 220).coerceAtLeast(1)).coerceAtLeast(1),
            blocks = parsedBlocks
        )
    }
}
