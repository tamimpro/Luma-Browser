package com.example.core

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale

data class TranslatorLanguage(
    val code: String,
    val displayName: String,
    val isPinned: Boolean = false
)

data class TranslateNodePayload(
    val id: Int,
    val text: String
)

data class TranslateBatchResult(
    val items: List<TranslateNodePayload>,
    val detectedSourceLang: String
)

data class WebTranslatorState(
    val isVisible: Boolean = false,
    val isTranslating: Boolean = false,
    val isShowingTranslated: Boolean = false,
    val targetLangCode: String = "en",
    val detectedSourceLangCode: String = "",
    val progressFraction: Float = 0f,
    val errorMessage: String? = null,
    val requestId: Int = 0
)

/**
 * Built-in Google Translate HTTPS client running from Kotlin (bypasses webpage CSP/CORS).
 * Translates visible DOM node batches in-place without navigating away or reloading the page.
 */
object WebPageTranslator {

    private const val ENDPOINT_BASE = "https://translate.googleapis.com/translate_a/single"
    private const val BATCH_DELIMITER = "\n[[LUMA_TR_SPLIT]]\n"
    private const val SPLIT_TOKEN_REGEX = """\s*\[\[\s*LUMA_TR_SPLIT\s*\]\]\s*"""

    val SUPPORTED_LANGUAGES: List<TranslatorLanguage> = listOf(
        TranslatorLanguage("en", "English", isPinned = true),
        TranslatorLanguage("bn", "Bengali", isPinned = true),
        TranslatorLanguage("hi", "Hindi"),
        TranslatorLanguage("ar", "Arabic"),
        TranslatorLanguage("es", "Spanish"),
        TranslatorLanguage("fr", "French"),
        TranslatorLanguage("de", "German"),
        TranslatorLanguage("pt", "Portuguese"),
        TranslatorLanguage("ru", "Russian"),
        TranslatorLanguage("ja", "Japanese"),
        TranslatorLanguage("ko", "Korean"),
        TranslatorLanguage("zh-CN", "Chinese (Simplified)"),
        TranslatorLanguage("zh-TW", "Chinese (Traditional)"),
        TranslatorLanguage("ur", "Urdu"),
        TranslatorLanguage("tr", "Turkish"),
        TranslatorLanguage("id", "Indonesian"),
        TranslatorLanguage("it", "Italian"),
        TranslatorLanguage("th", "Thai"),
        TranslatorLanguage("vi", "Vietnamese"),
        TranslatorLanguage("ms", "Malay"),
        TranslatorLanguage("nl", "Dutch"),
        TranslatorLanguage("pl", "Polish"),
        TranslatorLanguage("fa", "Persian"),
        TranslatorLanguage("ta", "Tamil"),
        TranslatorLanguage("te", "Telugu")
    )

    fun languageDisplayName(code: String): String {
        val clean = code.trim()
        if (clean.isBlank() || clean.equals("auto", ignoreCase = true)) return "Auto-detect"
        val exact = SUPPORTED_LANGUAGES.firstOrNull { it.code.equals(clean, ignoreCase = true) }
        if (exact != null) return exact.displayName
        val base = clean.substringBefore('-').lowercase(Locale.US)
        val byBase = SUPPORTED_LANGUAGES.firstOrNull { it.code.substringBefore('-').equals(base, ignoreCase = true) }
        return byBase?.displayName ?: clean.uppercase(Locale.US)
    }

    internal fun buildRequestUrl(queryText: String, targetLang: String, sourceLang: String = "auto"): String {
        val encodedText = URLEncoder.encode(queryText, Charsets.UTF_8.name())
        val encodedTarget = URLEncoder.encode(targetLang.ifBlank { "en" }, Charsets.UTF_8.name())
        val encodedSource = URLEncoder.encode(sourceLang.ifBlank { "auto" }, Charsets.UTF_8.name())
        return "$ENDPOINT_BASE?client=gtx&sl=$encodedSource&tl=$encodedTarget&dt=t&q=$encodedText"
    }

    internal fun parseGoogleTranslateResponse(rawJson: String): Pair<String, String> {
        val root = JSONArray(rawJson)
        val sentences = root.optJSONArray(0)
        val sb = StringBuilder()
        if (sentences != null) {
            for (i in 0 until sentences.length()) {
                val seg = sentences.optJSONArray(i) ?: continue
                val piece = seg.optString(0, "")
                if (piece.isNotEmpty()) sb.append(piece)
            }
        }
        val detected = root.optString(2, "").trim()
        return sb.toString() to detected
    }

    internal fun splitBatchResponse(combinedTranslated: String, expectedCount: Int): List<String>? {
        val parts = combinedTranslated.split(Regex(SPLIT_TOKEN_REGEX))
        if (parts.size != expectedCount) return null
        return parts.map { it.trim() }
    }

    suspend fun translateBatch(
        nodes: List<TranslateNodePayload>,
        targetLang: String,
        sourceLang: String = "auto"
    ): Result<TranslateBatchResult> = withContext(Dispatchers.IO) {
        if (nodes.isEmpty()) {
            return@withContext Result.success(TranslateBatchResult(emptyList(), ""))
        }
        runCatching {
            val combinedInput = nodes.joinToString(BATCH_DELIMITER) { it.text }
            val (translatedCombined, detected) = fetchTranslation(combinedInput, targetLang, sourceLang)
            val split = splitBatchResponse(translatedCombined, nodes.size)
            if (split != null) {
                val mapped = nodes.mapIndexed { idx, node ->
                    TranslateNodePayload(id = node.id, text = split[idx].ifBlank { node.text })
                }
                TranslateBatchResult(items = mapped, detectedSourceLang = detected)
            } else {
                // Safe per-node fallback if Google Translate merged/altered a delimiter.
                var lastDetected = detected
                val mapped = nodes.map { node ->
                    val (oneText, oneDetected) = fetchTranslation(node.text, targetLang, sourceLang)
                    if (lastDetected.isBlank() && oneDetected.isNotBlank()) lastDetected = oneDetected
                    TranslateNodePayload(id = node.id, text = oneText.ifBlank { node.text })
                }
                TranslateBatchResult(items = mapped, detectedSourceLang = lastDetected)
            }
        }
    }

    private fun fetchTranslation(
        text: String,
        targetLang: String,
        sourceLang: String
    ): Pair<String, String> {
        val urlStr = buildRequestUrl(text, targetLang, sourceLang)
        val conn = URL(urlStr).openConnection() as HttpURLConnection
        conn.connectTimeout = 10_000
        conn.readTimeout = 15_000
        conn.instanceFollowRedirects = true
        conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Android) AppleWebKit/537.36 Chrome/120.0")
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw IllegalStateException("Translation service returned HTTP $code")
            }
            val body = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return parseGoogleTranslateResponse(body)
        } finally {
            conn.disconnect()
        }
    }
}
