package com.example.engine

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.core.SafeUtils

object ExternalSchemeHandler {

    fun openExternalUri(context: Context, uriString: String, onFallbackMessage: (String) -> Unit): Boolean {
        return SafeUtils.safeCall("ExternalScheme", false) {
            val trimmed = uriString.trim()
            val intent = if (trimmed.startsWith("intent:", ignoreCase = true)) {
                Intent.parseUri(trimmed, Intent.URI_INTENT_SCHEME).apply {
                    addCategory(Intent.CATEGORY_BROWSABLE)
                    component = null
                    selector = null
                }
            } else {
                Intent(Intent.ACTION_VIEW, Uri.parse(trimmed))
            }
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)

            if (intent.resolveActivity(context.packageManager) != null) {
                context.startActivity(intent)
                true
            } else {
                // If intent:// has a browser_fallback_url, offer to open or report cleanly.
                val fallbackUrl = intent.getStringExtra("browser_fallback_url")
                if (!fallbackUrl.isNullOrBlank()) {
                    val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse(fallbackUrl)).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                    if (webIntent.resolveActivity(context.packageManager) != null) {
                        context.startActivity(webIntent)
                        return@safeCall true
                    }
                }
                onFallbackMessage("No app installed to handle ${trimmed.substringBefore(':')}: link.")
                false
            }
        }
    }
}
