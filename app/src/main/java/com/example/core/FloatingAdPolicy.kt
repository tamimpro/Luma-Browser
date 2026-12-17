package com.example.core

import java.util.Locale

/**
 * Pure, deterministic classification model for in-page floating, sticky, anchor, vignette,
 * corner, slide-in, and fake-close-button ad units.
 *
 * Mirrors the exact decision rules enforced at runtime in `floating_ad_guard.js` so every
 * ad-detection rule and false-positive guard (navigation, cookie consent, login, download,
 * media player, checkout) is verifiable via unit tests.
 */
data class FloatingElementSnapshot(
    val tagName: String,
    val idAndClass: String = "",
    val role: String = "",
    val position: String = "fixed", // "fixed", "sticky", "absolute", "static"
    val zIndex: Int = 0,
    val widthPx: Int = 320,
    val heightPx: Int = 90,
    val viewportWidthPx: Int = 390,
    val viewportHeightPx: Int = 844,
    val isDirectChildOfBodyOrHtml: Boolean = false,
    val isShadowHost: Boolean = false,
    val hasCloseCross: Boolean = false,
    val hasFakeCloseLink: Boolean = false,
    val hasAdDomainOrIframe: Boolean = false,
    val hasExternalLinksOnly: Boolean = false,
    val sameOriginLinkCount: Int = 0,
    val stackedSimilarCardCount: Int = 1,
    val hasInteractiveFormInput: Boolean = false,
    val hasMediaPlayerElement: Boolean = false,
    val hasRealDownloadLink: Boolean = false,
    val textSnippet: String = ""
)

enum class FloatingAdVerdict {
    ALLOW_PROTECTED,
    ALLOW_NORMAL,
    BLOCK_FLOATING_AD
}

object FloatingAdPolicy {

    private val protectedTags = setOf(
        "HTML", "BODY", "HEAD", "MAIN", "ARTICLE", "NAV", "HEADER", "FOOTER",
        "FORM", "VIDEO", "AUDIO", "SCRIPT", "STYLE"
    )

    private val protectedRoles = setOf(
        "navigation", "main", "banner", "contentinfo", "search", "menubar", "tablist", "toolbar"
    )

    private val protectedAttrRegex = Regex(
        """(?:cookie|consent|gdpr|ccpa|onetrust|quantcast|didomi|cookiebot|trustarc|usercentrics|fc-consent|cmpbox|navbar|bottom[-_]?nav|tab[-_]?bar|app[-_]?bar|site[-_]?header|main[-_]?header|site[-_]?nav|breadcrumb|checkout|shopping[-_]?cart|cart[-_]?bar|buy[-_]?bar|price[-_]?bar|vjs-|jw-|plyr|shaka-|video-?js|media-?player|artplayer|dplayer)""",
        RegexOption.IGNORE_CASE
    )

    private val consentTextRegex = Regex(
        """\b(cookie|cookies|gdpr|ccpa|privacy\s+preferences|privacy\s+choices|privacy\s+policy|consent|accept\s+all|reject\s+all|manage\s+preferences|cookie\s+settings|we\s+use\s+cookies)\b""",
        RegexOption.IGNORE_CASE
    )

    private val loginCheckoutTextRegex = Regex(
        """\b(sign\s+in|log\s+in|login|create\s+account|two-?factor|verification\s+code|continue\s+with\s+(?:google|apple)|add\s+to\s+cart|buy\s+now|proceed\s+to\s+checkout|checkout|place\s+order|view\s+cart|shopping\s+bag|pay\s+now)\b""",
        RegexOption.IGNORE_CASE
    )

    private val adAttrRegex = Regex(
        """(?:^|[-_\s])(inpage[-_]?push|ipush|push[-_]?notif(?:ication)?[-_]?ad|notif[-_]?ad|ad[-_]?notif|social[-_]?bar|sticky[-_]?ad|fixed[-_]?ad|bottom[-_]?ad|float(?:ing)?[-_]?ad|corner[-_]?ad|anchor[-_]?ad|ad[-_]?anchor|vignette[-_]?ad|google[-_]?vignette|adsbygoogle|pop[-_]?ad|popunder|slider[-_]?ad|slide[-_]?in[-_]?ad|gambling[-_]?ad|casino[-_]?ad|bet[-_]?banner|banner[-_]?ad|ad[-_]?banner|ad[-_]?card|ad[-_]?overlay|ad[-_]?popup|ad[-_]?modal|ad[-_]?slot|ad[-_]?wrapper|ad[-_]?container|ad[-_]?unit|ad[-_]?toast|ezmob[-_]?footer|adthrive[-_]?footer|mv[-_]?ad[-_]?footer|monetag|adsterra|propellerads|exoclick|mgid|taboola|outbrain|adskeeper|hilltopads|evadav|galaksion|rollerads|richads)(?:$|[-_\s\d])""",
        RegexOption.IGNORE_CASE
    )

    private val adCtaTextRegex = Regex(
        """\b(sponsored|advertisement|promoted|ad\s+by|ads\s+by|play\s+now|claim\s+(?:your\s+)?bonus|cash\s*out|free\s+spins?|deposit\s+bonus|welcome\s+bonus|withdraw\s+now|bet\s+now|spin\s*(?:&|and)\s*win|win\s+(?:real\s+)?cash|jackpot|1xbet|1win|melbet|mostbet|betwinner|linebet|pin-?up|parimatch|glory\s*casino|jeetbuzz|baji\s*999|babu\s*88|krikya|nagad\s*88|crickex|marvelbet|claim\s+prize|you\s+won|bonus\s+waiting|new\s+message|1\s+unread\s+message|tap\s+to\s+claim|install\s+now|update\s+required|virus\s+detected)\b""",
        RegexOption.IGNORE_CASE
    )

    fun isProtectedControl(el: FloatingElementSnapshot): Boolean {
        val tag = el.tagName.trim().uppercase(Locale.US)
        if (tag in protectedTags) return true
        if (el.role.trim().lowercase(Locale.US) in protectedRoles) return true
        if (el.hasMediaPlayerElement) return true
        if (el.hasInteractiveFormInput) return true
        if (el.hasRealDownloadLink && !adAttrRegex.containsMatchIn(el.idAndClass) && !el.hasAdDomainOrIframe) {
            return true
        }
        // Multi-link same-origin navigation bars (sticky header / bottom nav)
        if (el.sameOriginLinkCount >= 3 && !el.hasAdDomainOrIframe && !adAttrRegex.containsMatchIn(el.idAndClass)) {
            return true
        }
        if (protectedAttrRegex.containsMatchIn(el.idAndClass) && !el.hasAdDomainOrIframe) {
            return true
        }
        val text = el.textSnippet.trim()
        if (text.isNotEmpty() && text.length <= 900) {
            if (consentTextRegex.containsMatchIn(text)) return true
            if (loginCheckoutTextRegex.containsMatchIn(text) && !el.hasAdDomainOrIframe && !adAttrRegex.containsMatchIn(el.idAndClass)) {
                return true
            }
        }
        return false
    }

    fun evaluate(el: FloatingElementSnapshot): FloatingAdVerdict {
        if (isProtectedControl(el)) return FloatingAdVerdict.ALLOW_PROTECTED

        val pos = el.position.trim().lowercase(Locale.US)
        val isFloating = pos == "fixed" || pos == "sticky"
        val isHighZOverlay = (isFloating || pos == "absolute") && el.zIndex >= 50
        val isExtremeZFixed = isFloating && el.zIndex >= 9999
        val matchesAdAttr = adAttrRegex.containsMatchIn(el.idAndClass)
        val matchesAdText = adCtaTextRegex.containsMatchIn(el.textSnippet)
        val compactFloating = el.heightPx in 28..(el.viewportHeightPx * 65 / 100) &&
            el.widthPx >= 60

        // 1. Explicit ad unit / anchor / vignette / social-bar attribute or known ad iframe/domain
        if (el.hasAdDomainOrIframe && (isFloating || isHighZOverlay || compactFloating)) {
            return FloatingAdVerdict.BLOCK_FLOATING_AD
        }
        if (matchesAdAttr && (isFloating || isHighZOverlay || compactFloating)) {
            return FloatingAdVerdict.BLOCK_FLOATING_AD
        }

        // 2. Fake close cross (cross itself is an ad/external link)
        if (el.hasFakeCloseLink && (isFloating || isHighZOverlay)) {
            return FloatingAdVerdict.BLOCK_FLOATING_AD
        }

        // 3. Stacked floating ad cards (2-3 rising notification/toast ads at once with close cross)
        if (isFloating && el.hasCloseCross && el.stackedSimilarCardCount >= 2 && compactFloating && el.sameOriginLinkCount == 0) {
            return FloatingAdVerdict.BLOCK_FLOATING_AD
        }

        // 4. Floating/corner/slide-in card with close cross + ad CTA or external-only links or shadow-DOM ad host
        if ((isFloating || (pos == "absolute" && el.zIndex >= 999)) && compactFloating) {
            if (el.hasCloseCross && (el.hasExternalLinksOnly || matchesAdText)) {
                return FloatingAdVerdict.BLOCK_FLOATING_AD
            }
            if (el.isShadowHost && el.isDirectChildOfBodyOrHtml && el.sameOriginLinkCount == 0 && (el.hasCloseCross || isExtremeZFixed || matchesAdText || el.hasExternalLinksOnly)) {
                return FloatingAdVerdict.BLOCK_FLOATING_AD
            }
            if (isExtremeZFixed && el.isDirectChildOfBodyOrHtml && el.hasCloseCross && el.sameOriginLinkCount == 0) {
                return FloatingAdVerdict.BLOCK_FLOATING_AD
            }
        }

        return FloatingAdVerdict.ALLOW_NORMAL
    }
}
