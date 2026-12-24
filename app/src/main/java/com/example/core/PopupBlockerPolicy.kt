package com.example.core

import java.net.URI
import java.util.Locale

enum class BlockedPopupReason(val label: String) {
    SCRIPT_OR_TIMER("Script popup"),
    OVERLAY_TRAP("Invisible overlay ad"),
    AD_DOMAIN("Ad or popunder domain"),
    EXTERNAL_APP("External app redirect"),
    IN_PAGE_AD("In-page ad banner")
}

data class BlockedPopupEntry(
    val id: String,
    val sourceHost: String,
    val targetUrl: String,
    val reason: BlockedPopupReason,
    val timestampMs: Long = System.currentTimeMillis()
)

data class ExternalAppBlockNotice(
    val id: String,
    val tabId: String,
    val sourceHost: String,
    val targetUri: String,
    val displayTarget: String,
    val timestampMs: Long = System.currentTimeMillis()
)

data class UserTapContext(
    val pageUrl: String,
    val href: String,
    val isVisibleLink: Boolean,
    val isOverlayTrap: Boolean,
    val isInteractiveButton: Boolean,
    val timestampMs: Long,
    val isDownloadTarget: Boolean = false,
    val isAuthOrPaymentTarget: Boolean = false,
    val targetBlank: Boolean = false,
    val isVideoPlayerTap: Boolean = false,
    val videoCurrentTimeSec: Double = -1.0,
    val isContinueOrDownloadButton: Boolean = false,
    val tapId: Long = 0L,
    val recoveredFromOverlay: Boolean = false
)

sealed interface PopupDecision {
    data object Allow : PopupDecision
    data class Block(val reason: BlockedPopupReason) : PopupDecision
}

sealed interface ExternalAppDecision {
    data object Allow : ExternalAppDecision
    data class Block(val displayTarget: String) : ExternalAppDecision
}

sealed interface SmartBypassAction {
    data object StayOnPage : SmartBypassAction
    data class NavigateToRememberedLink(
        val url: String,
        val isDownload: Boolean,
        val referrerUrl: String
    ) : SmartBypassAction
}

/**
 * Single source of truth for ad-network blocking, popunder/redirector detection,
 * smart popup bypass to remembered real links, and external app redirect blocking.
 * Shared with the built-in luma_helper WebExtension so network, cosmetic, and navigation
 * layers use the exact same domain and marker lists.
 */
object PopupBlockerPolicy {

    const val USER_TAP_VALID_WINDOW_MS = 1800L
    const val VIDEO_TAP_GUARD_WINDOW_MS = 2600L

    private val rememberedRedirectDomainsBySite =
        java.util.concurrent.ConcurrentHashMap<String, MutableSet<String>>()

    fun rememberRedirectDomainForSite(sourceUrlOrHost: String, redirectUrlOrHost: String): Boolean {
        val sourceHost = canonicalSiteHost(sourceUrlOrHost)
        val badHost = canonicalSiteHost(redirectUrlOrHost)
        if (sourceHost.isBlank() || badHost.isBlank()) return false
        if (sourceHost == badHost || isSameSite(sourceHost, badHost)) return false
        if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(badHost) || isTrustedAuthOrPaymentUrl(redirectUrlOrHost)) {
            return false
        }
        val set = rememberedRedirectDomainsBySite.computeIfAbsent(sourceHost) {
            java.util.concurrent.ConcurrentHashMap.newKeySet()
        }
        return set.add(badHost)
    }

    fun isRememberedRedirectDomain(sourceUrlOrHost: String, targetUrlOrHost: String): Boolean {
        val sourceHost = canonicalSiteHost(sourceUrlOrHost)
        val targetHost = canonicalSiteHost(targetUrlOrHost)
        if (sourceHost.isBlank() || targetHost.isBlank()) return false
        val remembered = rememberedRedirectDomainsBySite[sourceHost] ?: return false
        return remembered.any { bad ->
            targetHost == bad || targetHost.endsWith(".$bad")
        }
    }

    fun loadRememberedRedirectDomains(encodedPairs: Set<String>) {
        encodedPairs.forEach { entry ->
            val sep = entry.indexOf('|')
            if (sep > 0 && sep < entry.lastIndex) {
                val src = entry.substring(0, sep)
                val bad = entry.substring(sep + 1)
                rememberRedirectDomainForSite(src, bad)
            }
        }
    }

    fun exportRememberedRedirectDomains(): Set<String> {
        val out = linkedSetOf<String>()
        rememberedRedirectDomainsBySite.forEach { (src, badSet) ->
            badSet.forEach { bad -> out.add("$src|$bad") }
        }
        return out
    }

    internal fun clearRememberedRedirectDomainsForTesting() {
        rememberedRedirectDomainsBySite.clear()
    }

    /**
     * Known ad, in-page push notification, gambling affiliate, popunder, redirect-chain,
     * and fake download/play networks across the web.
     */
    val blockedAdAndPopunderDomains: Set<String> = linkedSetOf(
        // Major ad exchanges & ad click redirectors
        "doubleclick.net",
        "doubleclick.com",
        "googlesyndication.com",
        "googleadservices.com",
        "googletagservices.com",
        "googleads.com",
        "googleadapis.com",
        "2mdn.net",
        "adservice.google.com",
        "ads.youtube.com",
        "ad.youtube.com",
        "pagead2.googlesyndication.com",
        "tpc.googlesyndication.com",
        "googleads.g.doubleclick.net",
        "adnxs.com",
        "adroll.com",
        "criteo.com",
        "criteo.net",
        "pubmatic.com",
        "rubiconproject.com",
        "openx.net",
        "casalemedia.com",
        "smartadserver.com",
        "serving-sys.com",
        "yieldmo.com",
        "sharethrough.com",
        "triplelift.com",
        "spotxchange.com",
        "teads.tv",
        "undertone.com",
        "zedo.com",
        "bidvertiser.com",
        "infolinks.com",
        "chitika.com",
        "adblade.com",
        "mgid.com",
        "taboola.com",
        "outbrain.com",
        "revcontent.com",
        "adskeeper.co.uk",
        "adskeeper.com",
        // Sticky, anchor, vignette, corner, and floating publisher ad SDKs
        "amazon-adsystem.com",
        "media.net",
        "adsrvr.org",
        "adform.net",
        "gumgum.com",
        "seedtag.com",
        "kargo.com",
        "primis.tech",
        "anyclip.com",
        "ex.co",
        "vdo.ai",
        "brid.tv",
        "vi.ai",
        "carambo.la",
        "ezojs.com",
        "ezoic.net",
        "ezodn.com",
        "mediavine.com",
        "adthrive.com",
        "raptive.com",
        "pub.network",
        "snigelweb.com",
        "intergient.com",
        "setupad.com",
        "clickio.com",
        "adpushup.com",
        "publift.com",
        "nitropay.com",
        "yieldlove.com",
        "33across.com",
        "sovrn.com",
        "lijit.com",
        "a-mo.net",
        "vibrantmedia.com",
        "propellerads.net",
        "hilltopads.org",
        "clickaine.com",
        "highrevenuegate.com",
        "profitablegatetocontent.com",
        "effectivegatetocontent.com",
        "highcpmrevenuenetwork.com",
        "al5sm.com",
        "thubanoa.com",
        "upskittyan.com",
        "gloaphoo.net",
        "iclickcdn.com",
        "groleegni.net",
        "phengung.net",
        "in-page-push.com",
        "inpagepush.net",
        "push-sdk.com",
        "pushsdk.com",
        "pushimg.com",
        // Popunder, clickunder, in-page push, and fake notification ad networks
        "popads.net",
        "popcash.net",
        "popunder.net",
        "propellerads.com",
        "propellerclick.com",
        "monetag.com",
        "exoclick.com",
        "exosrv.com",
        "realsrv.com",
        "juicyads.com",
        "adsterra.com",
        "adsterratools.com",
        "highcpmrevenuegate.com",
        "effectivegatecpm.com",
        "profitablegatecpm.com",
        "topcreativeformat.com",
        "highperformanceformat.com",
        "profitableratecpm.com",
        "pl23456789.highcpmgate.com",
        "highcpmgate.com",
        "clickadu.com",
        "clickadilla.com",
        "hilltopads.net",
        "hilltopads.com",
        "adcash.com",
        "acscdn.com",
        "trafficjunky.net",
        "trafficstars.com",
        "plugrush.com",
        "ero-advertising.com",
        "admaven.com",
        "ad-maven.com",
        "pushground.com",
        "richpush.co",
        "richads.com",
        "galaksion.com",
        "evadav.com",
        "zeropark.com",
        "adspyglass.com",
        "adnium.com",
        "onclickalgo.com",
        "onclickmax.com",
        "onclickperformance.com",
        "onclickprediction.com",
        "onclicksuper.com",
        "oclasrv.com",
        "pushame.com",
        "dolohen.com",
        "inpagepush.com",
        "alwingulla.com",
        "pemsrv.com",
        "trwl1.com",
        "tsyndicate.com",
        "betteradsystem.com",
        "padstm.com",
        "dtscout.com",
        "a-ads.com",
        "trafficfactory.biz",
        "magsrv.com",
        "adxadserv.com",
        "adsco.re",
        "redirectvoluum.com",
        "voluumtrk.com",
        "bemobtracks.com",
        "binom.org",
        "trackvoluum.com",
        "clkrev.com",
        "clksite.com",
        "betgorebysson.club",
        "pushance.com",
        "notix.io",
        "propu.sh",
        "fpyf8.com",
        "d3al52d8cojds7.cloudfront.net",
        "pushnami.com",
        "webpushs.com",
        "pushwelcome.com",
        "pushub.net",
        "pushhouse.net",
        "push.house",
        "rollerads.com",
        "mybid.io",
        "kadam.net",
        "dao.ad",
        "daopush.com",
        "froggyads.com",
        "mondiad.com",
        "adright.com",
        "twinred.com",
        "trafficforce.com",
        "bidmag.net",
        "adzilla.com",
        "onclkds.com",
        "deloplen.com",
        "thaudray.com",
        "whos.amung.us",
        "syndication.realsrv.com",
        "syndication.exdynsrv.com",
        "exdynsrv.com",
        "cdn77.exosrv.com",
        "tzegilo.com",
        "glizauvo.net",
        "stoampaliy.net",
        "grookilteepsou.net",
        "vemtoutcheeg.com",
        "uiz.io",
        // Gambling & betting affiliate ad / popunder landing networks
        "1xbet.com",
        "1xbet-aff.com",
        "1xpartners.com",
        "1win.pro",
        "1win.xyz",
        "1win-partners.com",
        "melbet.com",
        "mostbet.com",
        "betwinner.com",
        "linebet.com",
        "pin-up.bet",
        "pin-up.casino",
        "parimatch.com",
        "glorycasino.com",
        "jeetbuzz.com",
        "baji999.live",
        "mcwcasino.com",
        "babu88.com",
        "krikya.com",
        "nagad88.com",
        "crickex.com",
        "marvelbet.com",
        "casinopartners.com",
        "gambling-affiliation.com",
        // Aggressive ad-wrapper shorteners & fake download redirectors
        "adf.ly",
        "sh.st",
        "shorte.st",
        "ouo.io",
        "ouo.press",
        "bc.vc",
        "exe.io",
        "shrinkme.io",
        "fc.lc",
        "za.gl",
        "cuty.io",
        "linkvertise.com",
        "loot-link.com",
        "work.ink",
        // Additional modern popunder, clickunder, and banner networks
        "ad-maven.net",
        "profitabledisplaynetwork.com",
        "highperformancecpmgate.com",
        "highrevenuecpmnetwork.com",
        "cpmstar.com",
        "exoclick.net",
        "tsyndicate.net",
        "popmyads.com",
        "popunderzone.com",
        "clickunder.net",
        "onclkds.net",
        "mbid.io",
        "adsterra.net",
        "undertone.net",
        "teads.com",
        "outbrain.org",
        "mgid.io",
        // Adult / cam / tube popup & creative ad networks
        "trafficjunky.com",
        "juicyads.net",
        "plugrush.net",
        "ero-advertising.net",
        "adxpansion.com",
        "traffichaus.com",
        "adultadworld.com",
        "popads.media",
        "chaturbate.com",
        "bongacams.com",
        "stripchat.com",
        "livejasmin.com",
        "cam4.com",
        "camsoda.com",
        "myfreecams.com",
        "flirt4free.com",
        "imlive.com",
        "xcams.com",
        "cams.com",
        "adultfriendfinder.com",
        "jerkmate.com",
        "nutaku.net",
        // Casino / sportsbook / slot affiliate ad & popup landing domains
        "bet365.com",
        "stake.com",
        "bc.game",
        "roobet.com",
        "betfair.com",
        "betway.com",
        "22bet.com",
        "megapari.com",
        "betano.com",
        "888casino.com",
        "888sport.com",
        "dafabet.com",
        "10cric.com",
        "melbet.org",
        "1xbet.mobi",
        "mostbet.org",
        "parimatch.in",
        "baji.live",
        "jeetwin.com",
        "babu88.live",
        "jili.games",
        "jilibet.com",
        "pgsoft.com",
        "slotomania.com",
        "betsson.com",
        "unibet.com",
        "williamhill.com",
        "bwin.com",
        // Adult click-redirector & below-video creative networks (1.1.28)
        "hot-india.com",
        "go.hot-india.com",
        "creative.hot-india.com",
        "lelylakybyhawu.com",
        "pxl-eu.lelylakybyhawu.com",
        // Session ad loaders, rotating adult redirectors, and common popunder networks (1.1.29)
        "dmsik.com",
        "go.dmsik.com",
        "faphouse4.com",
        "faphouse.com",
        "html-load.com",
        "stg.html-load.com",
        "0.stg.html-load.com",
        "cdn.html-load.com",
        "adtng.com",
        "twinrdsrv.com",
        "twinrdsyte.com",
        "xlirdr.com",
        "strpst.com",
        "rmhfrtnd.com",
        "mnaspm.com",
        "bngpt.com",
        "bidgear.com",
        // Rotating ad-delivery and CDN ad-serving variants (1.1.31)
        "agl002.online",
        "spix.agl002.online",
        "v-c.spix.agl002.online",
        "fygonotabozyju.com",
        "cdn.fygonotabozyju.com",
        // Measurement, verification, video ad serving & viewability domains (1.1.30)
        "innovid.com",
        "sizmek.com",
        "extremereach.com",
        "flashtalking.com",
        "c3metrics.com",
        "exactag.com",
        "weborama.com",
        "nielsen.com",
        "comscore.com",
        "kantar.com",
        "dynata.com",
        "doubleverify.com",
        "integralads.com",
        "moatads.com",
        "adsafeprotected.com"
    )

    private val trustedAuthAndPaymentDomains: Set<String> = setOf(
        "accounts.google.com",
        "myaccount.google.com",
        "login.microsoftonline.com",
        "login.live.com",
        "appleid.apple.com",
        "github.com",
        "gitlab.com",
        "auth0.com",
        "okta.com",
        "paypal.com",
        "stripe.com",
        "checkout.stripe.com",
        "js.stripe.com",
        "pay.google.com",
        "pay.apple.com",
        "razorpay.com",
        "api.razorpay.com",
        "braintreegateway.com",
        "adyen.com",
        "checkout.com",
        "checkout.shopify.com",
        "squareup.com",
        "square.site",
        "mollie.com",
        "paddle.com",
        "lemonsqueezy.com",
        "fastspring.com",
        "klarna.com",
        "affirm.com",
        "sslcommerz.com",
        "bkash.com",
        "nagad.com.bd",
        "bka.sh",
        // Captcha and anti-bot verification services (never block)
        "challenges.cloudflare.com",
        "hcaptcha.com",
        "js.hcaptcha.com",
        "newassets.hcaptcha.com",
        "recaptcha.net",
        "www.recaptcha.net",
        "arkoselabs.com",
        "funcaptcha.com"
    )

    /**
     * Legally required cookie/privacy consent management platforms (CMPs) that must NEVER be blocked.
     */
    val allowedConsentPlatformDomains: Set<String> = setOf(
        "fundingchoicesmessages.google.com",
        "cookielaw.org",
        "onetrust.com",
        "cookiebot.com",
        "didomi.io",
        "privacy-center.org",
        "consensu.org",
        "trustarc.com",
        "usercentrics.eu",
        "privacy-mgmt.com",
        "cmp.osano.com",
        "consentmanager.net"
    )

    val fakeDownloadOrPopunderPathMarkers: List<String> = listOf(
        "/afu.php",
        "/popunder",
        "/pop-under",
        "/pop_under",
        "/popunder.js",
        "/pop.js",
        "/clickunder",
        "/click-under",
        "/click_under",
        "/adclick",
        "/ad_redirect",
        "/offer/redirect",
        "/fake-player",
        "/fake_player",
        "/fakeplay",
        "/play-now-ad",
        "/download-now-ad",
        "/download-ad",
        "/dl-ad",
        "/inpage-push",
        "/inpage_push",
        "/inpage.js",
        "/ipp.js",
        "/push-ad",
        "/push_ad",
        "/social-bar",
        "/socialbar",
        "/anchor-ad",
        "/sticky-ad",
        "/floating-ad",
        "/corner-ad",
        "/slider-ad",
        "/vignette-ad",
        "/interstitial-ad",
        "/interstitial_ad",
        "/banner-ad",
        "/banner_ad",
        "/ad-banner",
        "/ad_banner",
        "/ad-overlay",
        "/ad_overlay",
        "/ad-slot",
        "/ad_slot",
        "/pause-ad",
        "/pause_ad",
        "/video-ad",
        "/video_ad",
        "/adframe",
        "/sw-check-permissions",
        "/ntfc.php",
        "/pfe/current/",
        "/400/",
        "/invoke.js",
        "/pagead/js/adsbygoogle",
        "/pagead/managed/js/adsense",
        "/tag/js/gpt.js",
        "/gpt/pubads_impl",
        "/apstag.js",
        "/adult-ad",
        "/adult_ad",
        "/cam-ad",
        "/cam_ad",
        "/casino-ad",
        "/casino_ad",
        "/betting-ad",
        "/bet-ad",
        "/slot-ad",
        "/gambling-ad",
        "/18plus",
        "/pop-ad",
        "/pop_ad",
        "/popunder/",
        "/clickunder/",
        "/do2/click",
        "/do1/click",
        "/do3/click",
        "/belowvid",
        "/bck-belowvid",
        "/html-load",
        "/loader.min.js",
        "/vast.xml",
        "/vmap.xml",
        "/preroll",
        "/midroll",
        "googleadservices.com/pagead",
        "/pagead/",
        "/api/stats/ads",
        "/youtubei/v1/player/ad_break",
        "/ptracking",
        "/pcs/activeview",
        "/get_midroll_info"
    )

    val popupAdQueryKeys: Set<String> = linkedSetOf(
        "zoneid",
        "popunder",
        "clickunder",
        "ad_domain",
        "creative_id",
        "campaign_id",
        "bannerid",
        "pubid",
        "subid",
        "realdomain"
    )

    val blockedVideoAdDomains: Set<String> = linkedSetOf(
        "imasdk.googleapis.com",
        "imasdk.google.com",
        "pubads.g.doubleclick.net",
        "pubads.doubleclick.net",
        "securepubads.g.doubleclick.net",
        "video-ad-stats.googlesyndication.com",
        "fwmrm.net",
        "springserve.com",
        "spotxchange.com",
        "spotx.tv",
        "innovid.com",
        "flashtalking.com",
        "tremorhub.com",
        "connatix.com",
        "aniview.com",
        "vidazoo.com",
        "vidoomy.com",
        "cedexis.com",
        "lkqd.net",
        "adap.tv",
        "liveintent.com",
        "vast.exoclick.com",
        "v.exoclick.com",
        "ads.exosrv.com",
        "syndication.exosrv.com",
        "adserver.juicyads.com",
        "ads.trafficjunky.net",
        "ads.stickyadstv.com",
        "s.adtng.com",
        "a.adtng.com",
        "pt.adtng.com",
        "a.magsrv.com",
        "s.magsrv.com",
        "s.pemsrv.com",
        "a.realsrv.com",
        "syndication.realsrv.com",
        "a.exdynsrv.com",
        "syndication.exdynsrv.com",
        "syndication.exoclick.com",
        "a.tsyndicate.com",
        "s.tsyndicate.com",
        "ads.tsyndicate.com",
        "vast.tsyndicate.com",
        "cdn.html-load.com",
        "go.dmsik.com",
        "faphouse4.com",
        "agl002.online",
        "spix.agl002.online",
        "v-c.spix.agl002.online",
        "fygonotabozyju.com",
        "cdn.fygonotabozyju.com",
        "ads.youtube.com",
        "ad.youtube.com",
        "doubleclick.com",
        "googletagservices.com",
        "googleads.com",
        "googleadapis.com",
        "2mdn.net",
        "sizmek.com",
        "extremereach.com",
        "c3metrics.com",
        "exactag.com",
        "weborama.com",
        "nielsen.com",
        "comscore.com",
        "kantar.com",
        "dynata.com",
        "doubleverify.com",
        "integralads.com",
        "moatads.com",
        "adsafeprotected.com"
    )

    private val videoAdTagPathRegex = Regex(
        """(/(?:ima3\.js|vast(?:\.xml|\.php|/|$)|vmap(?:\.xml|/|$)|vpaid|preroll|midroll|postroll|adtag|gampad/ads|get_midroll_info|pagead/|api/stats/ads|youtubei/v1/player/ad_break|ptracking|pcs/activeview)|[?&](?:vast|vmap|ad_tag|adtag|correlator|gdfp_req|adformat|oad|ad_break)=)""",
        RegexOption.IGNORE_CASE
    )

    private val mediaPassthroughRegex = Regex(
        """(\.(?:m3u8|mpd|ts|m4s|m4a|m4v|mp4|webm|mkv|aac|mp3|ogg|opus|vtt|srt|fmp4|cmfv|cmfa)(?:\?|#|$)|/(?:videoplayback\b|hls/|dash/|manifest|chunklist|seg[-_]?\d|segment[-_/]|chunk[-_/])|(?:^|[?&])(?:range|bytestart|byteend)=)""",
        RegexOption.IGNORE_CASE
    )

    private val realDownloadFileExtRegex = Regex(
        """\.(?:apk|apks|xapk|zip|rar|7z|tar|gz|tgz|bz2|xz|pdf|epub|doc|docx|xls|xlsx|ppt|pptx|csv|iso|img|dmg|exe|msi|deb|rpm|mp4|mkv|webm|mp3|flac|wav|m4a|png|jpg|jpeg|webp|gif|svg)(?:\?|#|$)""",
        RegexOption.IGNORE_CASE
    )

    // Generalized rotating adult/popunder click-tracker patterns (e.g. random host + /do2/click, /click?c=, pxl-* subdomains)
    private val rotatingClickRedirectHostRegex = Regex(
        """^pxl(?:-[a-z0-9]{1,8})+\.[a-z0-9-]+\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val rotatingClickPathRegex = Regex(
        """/(?:do\d*|clk\d*|trk\d*|redir\d*)/click(?:\?|/|$)|/click\?(?:[^#]*&)?c=[a-z0-9_%-]{6,}""",
        RegexOption.IGNORE_CASE
    )

    private val belowVideoAdAttributionRegex = Regex(
        """(?:^|[?&])(?:campaign=belowvid(?:eo)?|source=bck-belowvid|realdomain=(?:creative\.)?[^&]*(?:hot-india|exoclick|juicyads|trafficjunky|adsterra|monetag|propeller|popads|popcash|stripchat|chaturbate|bongacams|lelylakybyhawu|faphouse|dmsik|html-load)[^&]*|target=(?:www\.|go\.|creative\.)?(?:hot-india|lelylakybyhawu|chaturbate|stripchat|bongacams|faphouse[0-9a-z-]*|dmsik)\.[a-z]{2,}[^&]*)(?:&|$)""",
        RegexOption.IGNORE_CASE
    )

    private val adultAdSubdomainTokenRegex = Regex(
        """(?:^|\.)(?:go|creative|ads?|pop|clk|trk|pxl(?:-[a-z0-9]+)?)\.(?:hot-india|lelylakybyhawu|dmsik)\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val hotIndiaBrandHostRegex = Regex(
        """(?:^|\.)hot-india\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val faphouseRotatingHostRegex = Regex(
        """(?:^|\.)faphouse[0-9a-z-]*\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val htmlLoadSessionHostRegex = Regex(
        """(?:^|\.)(?:[0-9a-z-]+\.)*html-load\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val dmsikAdHostRegex = Regex(
        """(?:^|\.)dmsik\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val aglRotatingAdHostRegex = Regex(
        """(?:^|\.)(?:[a-z0-9-]+\.)*agl\d{2,4}\.(?:online|site|xyz|top|click|fun|live|shop|info|icu|pro)$""",
        RegexOption.IGNORE_CASE
    )

    private val fygonotabozyjuAdHostRegex = Regex(
        """(?:^|\.)(?:[a-z0-9-]+\.)*fygonotabozyju\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val goSafeFirstPartyHostRegex = Regex(
        """(?:^|\.)(?:google|youtube|microsoft|github|gitlab|apple|mozilla|cloudflare|amazon|paypal|stripe)\.[a-z]{2,}$""",
        RegexOption.IGNORE_CASE
    )

    private val goTrackerAdQueryRegex = Regex(
        """(?:^|[?&])(?:userid|memberid|utm_source|utm_medium|utm_campaign|click_?id|subid|zoneid|aff_?id|creative_?id|campaign_?id)=""",
        RegexOption.IGNORE_CASE
    )

    fun isRotatingAdultOrClickTrackerUrl(urlOrHost: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (host.isNotBlank()) {
            if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(host) ||
                GoogleDomainPolicy.isYoutubeHost(host) ||
                isAllowedConsentPlatformHost(host) ||
                trustedAuthAndPaymentDomains.any { hostMatches(host, it) }
            ) {
                return false
            }
            if (adultAdSubdomainTokenRegex.containsMatchIn(host) ||
                hotIndiaBrandHostRegex.containsMatchIn(host) ||
                faphouseRotatingHostRegex.containsMatchIn(host) ||
                htmlLoadSessionHostRegex.containsMatchIn(host) ||
                dmsikAdHostRegex.containsMatchIn(host) ||
                aglRotatingAdHostRegex.containsMatchIn(host) ||
                fygonotabozyjuAdHostRegex.containsMatchIn(host)
            ) {
                return true
            }
            if (rotatingClickRedirectHostRegex.containsMatchIn(host)) {
                return true
            }
        }
        val lower = urlOrHost.lowercase(Locale.US)
        if (rotatingClickPathRegex.containsMatchIn(lower)) return true
        val queryPart = lower.substringAfter('?', "")
        if (queryPart.isNotEmpty() && host.startsWith("go.") && !goSafeFirstPartyHostRegex.containsMatchIn(host) && goTrackerAdQueryRegex.containsMatchIn(queryPart)) {
            return true
        }
        if (queryPart.isNotEmpty() && belowVideoAdAttributionRegex.containsMatchIn(queryPart)) {
            return true
        }
        if (queryPart.contains("belowvid") && (queryPart.contains("realdomain=") || queryPart.contains("source=bck-") || queryPart.contains("target="))) {
            return true
        }
        return false
    }

    private fun hostMatches(host: String, domain: String): Boolean {
        return host == domain || host.endsWith(".$domain")
    }

    fun canonicalSiteHost(urlOrHost: String): String {
        val normalized = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (normalized.isBlank()) return ""
        return normalized.removePrefix("www.").removePrefix("m.")
    }

    fun isSitePopupAllowed(sourceUrlOrHost: String, allowedSites: Set<String>): Boolean {
        if (allowedSites.isEmpty()) return false
        val canonical = canonicalSiteHost(sourceUrlOrHost)
        if (canonical.isBlank()) return false
        return allowedSites.any { entry ->
            val clean = canonicalSiteHost(entry)
            clean.isNotBlank() && (canonical == clean || canonical.endsWith(".$clean"))
        }
    }

    fun isRealDownloadFileUrl(url: String): Boolean {
        if (!UrlUtils.isHttpOrHttps(url)) return false
        if (isBlockedAdOrPopupDomain(url)) return false
        return realDownloadFileExtRegex.containsMatchIn(url)
    }

    /**
     * Identifies video ad network tags (IMA SDK, VAST, VMAP, preroll/midroll ad tags)
     * while strictly protecting googlevideo, YouTube, real media segments, manifests,
     * Range requests, and real downloadable files.
     */
    fun isBlockedVideoAdTagUrl(url: String): Boolean {
        if (!UrlUtils.isHttpOrHttps(url)) return false
        val host = GoogleDomainPolicy.normalizeHost(url)
        if (host.isBlank()) return false
        if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(host)) return false
        if (GoogleDomainPolicy.isYoutubeAdHost(host) || blockedVideoAdDomains.any { hostMatches(host, it) }) {
            return true
        }
        if (videoAdTagPathRegex.containsMatchIn(url)) return true
        if (GoogleDomainPolicy.isYoutubeHost(host) || host == "googlevideo.com" || host.endsWith(".googlevideo.com")) {
            return false
        }
        // Never block real media segments, manifests, or byte-range streaming URLs
        if (mediaPassthroughRegex.containsMatchIn(url)) {
            return false
        }
        return false
    }

    fun isAllowedConsentPlatformHost(urlOrHost: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (host.isBlank()) return false
        return allowedConsentPlatformDomains.any { hostMatches(host, it) }
    }

    fun isBlockedAdOrPopupDomain(urlOrHost: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(urlOrHost)
        if (host.isBlank()) return false
        if (GoogleDomainPolicy.isGoogleServiceAllowlistedHost(host)) return false
        if (isAllowedConsentPlatformHost(host)) return false
        if (trustedAuthAndPaymentDomains.any { hostMatches(host, it) }) return false
        if (host.startsWith("adservice.google.")) return true
        if (blockedAdAndPopunderDomains.any { hostMatches(host, it) }) return true
        if (isRotatingAdultOrClickTrackerUrl(urlOrHost)) return true

        val lowerUrl = urlOrHost.lowercase(Locale.US)
        if (fakeDownloadOrPopunderPathMarkers.any { lowerUrl.contains(it) }) {
            return true
        }
        val queryPart = lowerUrl.substringAfter('?', "")
        if (queryPart.isNotEmpty()) {
            val matchedAdKeys = popupAdQueryKeys.count { key ->
                queryPart.contains("$key=")
            }
            if (matchedAdKeys >= 2) return true
        }
        return false
    }

    fun isTrustedAuthOrPaymentUrl(url: String): Boolean {
        val host = GoogleDomainPolicy.normalizeHost(url)
        if (host.isBlank()) return false
        if (trustedAuthAndPaymentDomains.any { hostMatches(host, it) }) return true
        val lower = url.lowercase(Locale.US)
        return lower.contains("/oauth") ||
            lower.contains("/signin") ||
            lower.contains("/login") ||
            lower.contains("/checkout") ||
            lower.contains("/payment") ||
            lower.contains("/captcha")
    }

    fun isSameSite(urlA: String, urlB: String): Boolean {
        val hostA = canonicalSiteHost(urlA)
        val hostB = canonicalSiteHost(urlB)
        if (hostA.isBlank() || hostB.isBlank()) return false
        if (hostA == hostB) return true
        val rootA = registrableSuffix(hostA)
        val rootB = registrableSuffix(hostB)
        return rootA.isNotBlank() && rootA == rootB
    }

    private fun registrableSuffix(host: String): String {
        val parts = host.split('.').filter { it.isNotBlank() }
        if (parts.size <= 2) return host
        val secondLast = parts[parts.size - 2]
        val last = parts.last()
        val isMultiPartTld = last.length == 2 && secondLast in setOf("co", "com", "org", "net", "gov", "edu", "ac")
        return if (isMultiPartTld && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            parts.takeLast(2).joinToString(".")
        }
    }

    fun isPlayStoreWebUrl(url: String): Boolean {
        val lower = url.trim().lowercase(Locale.US)
        return lower.startsWith("https://play.google.com/store/apps") ||
            lower.startsWith("http://play.google.com/store/apps")
    }

    fun isExternalOrStoreTarget(url: String): Boolean {
        return UrlUtils.isExternalScheme(url) || isPlayStoreWebUrl(url)
    }

    fun describeExternalTarget(uriString: String): String {
        val trimmed = uriString.trim()
        val lower = trimmed.lowercase(Locale.US)
        return when {
            lower.startsWith("market:") || isPlayStoreWebUrl(trimmed) -> "Google Play Store"
            lower.startsWith("intent:") -> {
                val pkg = Regex("""package=([a-zA-Z0-9._]+)""").find(trimmed)?.groupValues?.getOrNull(1)
                if (!pkg.isNullOrBlank()) "External app ($pkg)" else "External app (intent://)"
            }
            else -> {
                val scheme = trimmed.substringBefore(':').lowercase(Locale.US)
                if (scheme.isNotBlank()) "External app ($scheme://)" else "External app"
            }
        }
    }

    /**
     * Evaluates whether a new window / popup request (window.open or target=_blank)
     * should be allowed or blocked.
     */
    fun evaluateNewWindow(
        sourcePageUrl: String,
        targetUrl: String,
        hasUserGesture: Boolean,
        blockPopupsEnabled: Boolean,
        allowedSites: Set<String>,
        lastTap: UserTapContext?,
        nowMs: Long = System.currentTimeMillis(),
        tapAlreadyHonored: Boolean = false
    ): PopupDecision {
        val effectiveTarget = RedirectResolver.unwrapKnownRedirectUrl(targetUrl) ?: targetUrl

        // Known ad and popunder domains are always blocked as popups regardless of user gesture,
        // unless the user explicitly allowlisted this site's popups.
        val siteAllowed = isSitePopupAllowed(sourcePageUrl, allowedSites)
        if ((isBlockedAdOrPopupDomain(targetUrl) || isBlockedAdOrPopupDomain(effectiveTarget)) && !siteAllowed) {
            return PopupDecision.Block(BlockedPopupReason.AD_DOMAIN)
        }

        // Previously learned redirect-ad domains for this site stay blocked as popups too.
        if (!siteAllowed &&
            !isSameSite(sourcePageUrl, effectiveTarget) &&
            isRememberedRedirectDomain(sourcePageUrl, effectiveTarget)
        ) {
            return PopupDecision.Block(BlockedPopupReason.AD_DOMAIN)
        }

        if (!blockPopupsEnabled || siteAllowed) {
            return PopupDecision.Allow
        }

        // Script-triggered or timer-triggered popup without user gesture.
        if (!hasUserGesture) {
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        val freshTap = lastTap?.takeIf { (nowMs - it.timestampMs) in 0..USER_TAP_VALID_WINDOW_MS }

        // Invisible overlay trap detected at tap target.
        // If we recovered a genuine, clean, non-ad visible link directly underneath the overlay
        // AND the requested target literally matches that recovered href AND this tap has not been
        // honored yet, allow the user's real link once while blocking any ad popups.
        if (freshTap != null && freshTap.isOverlayTrap) {
            val recoveredHrefClean = freshTap.href.isNotBlank() &&
                !isBlockedAdOrPopupDomain(freshTap.href) &&
                !isRememberedRedirectDomain(sourcePageUrl, effectiveTarget)
            val targetMatchesRecovered = recoveredHrefClean &&
                (hrefMatchesTarget(freshTap.href, effectiveTarget) || hrefMatchesTarget(freshTap.href, targetUrl))
            if (freshTap.recoveredFromOverlay && freshTap.isVisibleLink && targetMatchesRecovered) {
                return if (tapAlreadyHonored) {
                    PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
                } else {
                    PopupDecision.Allow
                }
            }
            return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
        }

        // Genuine tap on a visible <a href="..."> link (including redirect wrappers like google.com/url).
        if (freshTap != null && freshTap.isVisibleLink && !freshTap.isOverlayTrap) {
            if (hrefMatchesTarget(freshTap.href, effectiveTarget) || hrefMatchesTarget(freshTap.href, targetUrl)) {
                return if (tapAlreadyHonored) {
                    PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
                } else {
                    PopupDecision.Allow
                }
            }
            // User tapped a visible link to one URL, but script hijacked window.open to a different domain.
            val unwrappedHref = RedirectResolver.unwrapKnownRedirectUrl(freshTap.href) ?: freshTap.href
            if (unwrappedHref.isNotBlank() &&
                !isSameSite(unwrappedHref, effectiveTarget) &&
                !isTrustedAuthOrPaymentUrl(effectiveTarget)
            ) {
                return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
            }
            return if (tapAlreadyHonored) {
                PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
            } else {
                PopupDecision.Allow
            }
        }

        // User tapped a visible interactive button (e.g. "Sign in with Google", payment checkout, same-site tool,
        // or an explicit Download / Continue intermediate-chain button on file-sharing pages).
        if (freshTap != null && freshTap.isInteractiveButton && !freshTap.isOverlayTrap) {
            if (freshTap.isAuthOrPaymentTarget ||
                isTrustedAuthOrPaymentUrl(effectiveTarget) ||
                isSameSite(sourcePageUrl, effectiveTarget)
            ) {
                return PopupDecision.Allow
            }
            if (freshTap.isDownloadTarget || freshTap.isContinueOrDownloadButton) {
                if (freshTap.href.isNotBlank()) {
                    val matchesButtonHref = !isBlockedAdOrPopupDomain(freshTap.href) &&
                        !isRememberedRedirectDomain(sourcePageUrl, effectiveTarget) &&
                        (hrefMatchesTarget(freshTap.href, effectiveTarget) || hrefMatchesTarget(freshTap.href, targetUrl))
                    return when {
                        matchesButtonHref && !tapAlreadyHonored -> PopupDecision.Allow
                        tapAlreadyHonored -> PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
                        else -> PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
                    }
                }
                return if (!tapAlreadyHonored &&
                    !isBlockedAdOrPopupDomain(effectiveTarget) &&
                    !isRememberedRedirectDomain(sourcePageUrl, effectiveTarget)
                ) {
                    PopupDecision.Allow
                } else {
                    PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
                }
            }
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        // If the content script did not report a tap yet (e.g. fast cold load before script attach),
        // still allow trusted auth/payment popups or same-site user-gesture opens, but block cross-site blind opens.
        if (freshTap == null) {
            if (isTrustedAuthOrPaymentUrl(effectiveTarget) || isSameSite(sourcePageUrl, effectiveTarget)) {
                return PopupDecision.Allow
            }
            return PopupDecision.Block(BlockedPopupReason.SCRIPT_OR_TIMER)
        }

        // User tapped non-link page background / empty div and script fired window.open.
        return PopupDecision.Block(BlockedPopupReason.OVERLAY_TRAP)
    }

    /**
     * Evaluates whether an in-tab redirect or sub-navigation should be blocked as an ad/popunder hijack.
     * Never breaks legitimate 301/302/303/307/308 redirect chains (such as google.com/url or shortlinks)
     * to non-ad destinations, and never blocks real file downloads.
     */
    fun shouldBlockSameTabAdRedirect(
        currentPageUrl: String,
        targetUrl: String,
        isDirectNavigation: Boolean,
        isRedirect: Boolean,
        blockPopupsEnabled: Boolean,
        allowedSites: Set<String>,
        lastTap: UserTapContext? = null,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (!blockPopupsEnabled) return false
        if (isDirectNavigation) return false
        if (isSitePopupAllowed(currentPageUrl, allowedSites)) return false

        val effectiveTarget = RedirectResolver.unwrapKnownRedirectUrl(targetUrl) ?: targetUrl

        // Always block known ad/popunder/redirector domains unless user intentionally stayed on that same site.
        if (isBlockedAdOrPopupDomain(targetUrl) || isBlockedAdOrPopupDomain(effectiveTarget)) {
            if (!isRedirect && isSameSite(currentPageUrl, effectiveTarget)) return false
            return true
        }

        // Block domains previously learned as same-tab redirect ads for this site.
        if (!isSameSite(currentPageUrl, effectiveTarget) && isRememberedRedirectDomain(currentPageUrl, effectiveTarget)) {
            return true
        }

        // Protect genuine auth/payment flows.
        if (isTrustedAuthOrPaymentUrl(effectiveTarget)) return false

        // Never kill a real 301/302/303/307/308 redirect chain leaving a known redirect wrapper
        // (such as google.com/url) to a clean non-ad destination.
        if (isRedirect && RedirectResolver.isKnownRedirectWrapperUrl(currentPageUrl)) {
            return false
        }

        // Never block a real download file URL on a non-ad host.
        if (isRealDownloadFileUrl(effectiveTarget)) {
            return false
        }

        val freshTap = lastTap?.takeIf {
            val windowMs = if (it.isVideoPlayerTap) VIDEO_TAP_GUARD_WINDOW_MS else USER_TAP_VALID_WINDOW_MS
            (nowMs - it.timestampMs) in 0..windowMs &&
                (it.pageUrl.isBlank() || isSameSite(it.pageUrl, currentPageUrl) ||
                    RedirectResolver.isKnownRedirectWrapperUrl(currentPageUrl))
        } ?: return false

        if (freshTap.isAuthOrPaymentTarget) return false

        val staysOnCurrentSite = isSameSite(currentPageUrl, effectiveTarget)
        val matchesRememberedLink = freshTap.isVisibleLink &&
            freshTap.href.isNotBlank() &&
            !isBlockedAdOrPopupDomain(freshTap.href) &&
            (hrefMatchesTarget(freshTap.href, effectiveTarget) || hrefMatchesTarget(freshTap.href, targetUrl))

        // Genuine episode/next/article/search-result link whose visible href matches target navigates normally.
        if (matchesRememberedLink) return false

        // Tapping Play or the video player area must NEVER hijack the current tab to an unrelated domain.
        if (freshTap.isVideoPlayerTap && !staysOnCurrentSite) {
            return true
        }

        // Tapping an invisible overlay trap must NEVER navigate the current tab to another domain.
        if (freshTap.isOverlayTrap && !staysOnCurrentSite) {
            return true
        }

        // Legitimate HTTP 301/302/303/307/308 redirect chains from a real non-overlay visible link
        // (for example search results, publisher link shorteners, or CDN download hops) must be
        // allowed to complete to non-ad destinations so tabs never get stranded on a dead 302 page.
        return false
    }

    /**
     * Smart popup bypass: after blocking an ad popup or hijack redirect, checks whether the user
     * had actually tapped a real non-ad link or download button underneath so we can navigate the
     * current tab straight to the intended destination on the first tap.
     *
     * Also recovers in the current tab if a blocked popup URL was itself a redirect wrapper
     * pointing to the user's intended non-ad destination.
     */
    fun resolveSmartBypass(
        sourcePageUrl: String,
        blockedTargetUrl: String,
        lastTap: UserTapContext?,
        nowMs: Long = System.currentTimeMillis(),
        tapAlreadyHonored: Boolean = false
    ): SmartBypassAction {
        if (tapAlreadyHonored) {
            return SmartBypassAction.StayOnPage
        }
        val freshTap = lastTap?.takeIf {
            (nowMs - it.timestampMs) in 0..USER_TAP_VALID_WINDOW_MS
        }

        if (freshTap != null) {
            if (freshTap.pageUrl.isNotBlank() &&
                sourcePageUrl.isNotBlank() &&
                !isSameSite(freshTap.pageUrl, sourcePageUrl) &&
                !RedirectResolver.isKnownRedirectWrapperUrl(sourcePageUrl)
            ) {
                return SmartBypassAction.StayOnPage
            }

            if (freshTap.isAuthOrPaymentTarget) {
                return SmartBypassAction.StayOnPage
            }

            val rawHref = freshTap.href.trim()
            val rememberedHref = RedirectResolver.unwrapKnownRedirectUrl(rawHref) ?: rawHref
            if (rememberedHref.isNotBlank() &&
                UrlUtils.isHttpOrHttps(rememberedHref) &&
                !isBlockedAdOrPopupDomain(rememberedHref) &&
                !isRememberedRedirectDomain(sourcePageUrl, rememberedHref) &&
                (freshTap.isVisibleLink || freshTap.isDownloadTarget || freshTap.isContinueOrDownloadButton)
            ) {
                val sameAsBlocked = rememberedHref.equals(blockedTargetUrl.trim(), ignoreCase = true)
                val isWrapperRecovery = RedirectResolver.isKnownRedirectWrapperUrl(blockedTargetUrl) ||
                    RedirectResolver.isKnownRedirectWrapperUrl(rawHref)
                if (!sameAsBlocked || isWrapperRecovery) {
                    if (freshTap.isDownloadTarget || !urlsEqualIgnoringFragment(rememberedHref, sourcePageUrl)) {
                        return SmartBypassAction.NavigateToRememberedLink(
                            url = rememberedHref,
                            isDownload = freshTap.isDownloadTarget,
                            referrerUrl = sourcePageUrl.ifBlank { freshTap.pageUrl }
                        )
                    }
                }
            }
        }

        // If a blocked popup target was a redirect wrapper pointing to a clean non-ad URL,
        // recover by navigating the current tab directly to the unwrapped destination.
        val unwrappedBlocked = RedirectResolver.unwrapKnownRedirectUrl(blockedTargetUrl)
        if (!unwrappedBlocked.isNullOrBlank() &&
            !isBlockedAdOrPopupDomain(unwrappedBlocked) &&
            !isRememberedRedirectDomain(sourcePageUrl, unwrappedBlocked) &&
            !urlsEqualIgnoringFragment(unwrappedBlocked, sourcePageUrl)
        ) {
            return SmartBypassAction.NavigateToRememberedLink(
                url = unwrappedBlocked,
                isDownload = isRealDownloadFileUrl(unwrappedBlocked),
                referrerUrl = sourcePageUrl
            )
        }

        return SmartBypassAction.StayOnPage
    }

    /**
     * Evaluates whether an external app intent (market://, intent://, Play Store, custom scheme)
     * should be allowed or blocked with an "Allow once" notice.
     */
    fun evaluateExternalAppNavigation(
        sourcePageUrl: String,
        targetUri: String,
        hasUserGesture: Boolean,
        isRedirect: Boolean,
        isDirectNavigation: Boolean,
        lastTap: UserTapContext?,
        nowMs: Long = System.currentTimeMillis()
    ): ExternalAppDecision {
        if (isDirectNavigation) {
            return ExternalAppDecision.Allow
        }
        val display = describeExternalTarget(targetUri)

        // Play Store web URLs opened while already on Google Search or Play Store are normal web navigation.
        if (isPlayStoreWebUrl(targetUri)) {
            val sourceHost = GoogleDomainPolicy.normalizeHost(sourcePageUrl)
            if (sourceHost == "play.google.com" || GoogleDomainPolicy.isGoogleServiceAllowlistedHost(sourceHost)) {
                return ExternalAppDecision.Allow
            }
        }

        // Redirect chains or non-gesture jumps to market://, intent://, or Play Store are blocked.
        if (!hasUserGesture || isRedirect) {
            return ExternalAppDecision.Block(display)
        }

        val freshTap = lastTap?.takeIf { (nowMs - it.timestampMs) in 0..USER_TAP_VALID_WINDOW_MS }
        if (freshTap == null || freshTap.isOverlayTrap || !freshTap.isVisibleLink) {
            return ExternalAppDecision.Block(display)
        }

        // Allow only when the user physically tapped a visible link whose href clearly leads to that app/scheme.
        val tappedHref = freshTap.href.trim()
        if (tappedHref.isBlank()) {
            return ExternalAppDecision.Block(display)
        }
        val targetLower = targetUri.trim().lowercase(Locale.US)
        val hrefLower = tappedHref.lowercase(Locale.US)
        val targetScheme = targetLower.substringBefore(':')
        val hrefScheme = hrefLower.substringBefore(':')

        val clearlyMatches = when {
            isPlayStoreWebUrl(targetUri) -> isPlayStoreWebUrl(tappedHref)
            targetScheme == "market" || targetScheme == "intent" ->
                hrefLower == targetLower || hrefScheme == targetScheme || isPlayStoreWebUrl(tappedHref)
            else ->
                hrefLower == targetLower || (targetScheme.isNotBlank() && hrefScheme == targetScheme)
        }
        return if (clearlyMatches) {
            ExternalAppDecision.Allow
        } else {
            ExternalAppDecision.Block(display)
        }
    }

    private fun urlsEqualIgnoringFragment(a: String, b: String): Boolean {
        val cleanA = a.substringBefore('#').trimEnd('/')
        val cleanB = b.substringBefore('#').trimEnd('/')
        return cleanA.isNotBlank() && cleanA.equals(cleanB, ignoreCase = true)
    }

    private fun hrefMatchesTarget(href: String, targetUrl: String): Boolean {
        val cleanHref = href.trim()
        val cleanTarget = targetUrl.trim()
        if (cleanHref.isBlank() || cleanTarget.isBlank()) return false
        val unwrappedHref = RedirectResolver.unwrapKnownRedirectUrl(cleanHref) ?: cleanHref
        val unwrappedTarget = RedirectResolver.unwrapKnownRedirectUrl(cleanTarget) ?: cleanTarget
        if (cleanHref.equals(cleanTarget, ignoreCase = true) ||
            unwrappedHref.equals(unwrappedTarget, ignoreCase = true)
        ) {
            return true
        }
        return try {
            val hUri = URI(unwrappedHref)
            val tUri = URI(unwrappedTarget)
            val hHost = hUri.host?.lowercase(Locale.US).orEmpty()
            val tHost = tUri.host?.lowercase(Locale.US).orEmpty()
            hHost.isNotBlank() && (hHost == tHost || isSameSite(hHost, tHost))
        } catch (_: Throwable) {
            false
        }
    }
}
