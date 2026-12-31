// Dedicated floating, sticky, anchor, vignette, corner, slide-in, and Shadow DOM ad remover
// for LumaBrowser. Runs at document_start on non-YouTube pages (all frames).
// Keeps real site navigation, cookie consent (CMP), login, download, media player, and checkout
// controls untouched, and pauses during fullscreen video playback.

(function () {
  "use strict";

  const STYLE_ID = "luma-floating-ad-css";
  const HIDDEN_ATTR = "data-luma-floating-ad-hidden";
  const SHADOW_OBSERVED = new WeakSet();
  const REPORTED_KEYS = new Set();

  let enabled = true;
  let hostFullscreenActive = false;
  let isScrollingNow = false;
  let rememberedAdDomains = [];
  let adDomains = [
    "doubleclick.net", "doubleclick.com", "googlesyndication.com", "googleadservices.com",
    "googletagservices.com", "googleads.com", "googleadapis.com", "2mdn.net", "adservice.google.com",
    "ads.youtube.com", "ad.youtube.com", "adform.net", "innovid.com", "sizmek.com",
    "extremereach.com", "flashtalking.com", "c3metrics.com", "exactag.com", "weborama.com",
    "nielsen.com", "comscore.com", "kantar.com", "dynata.com", "doubleverify.com",
    "integralads.com", "moatads.com", "adsafeprotected.com",
    "amazon-adsystem.com", "media.net", "criteo.com", "criteo.net", "gumgum.com", "seedtag.com",
    "kargo.com", "primis.tech", "anyclip.com", "ex.co", "vdo.ai", "brid.tv", "ezojs.com",
    "ezoic.net", "ezodn.com", "mediavine.com", "adthrive.com", "raptive.com", "pub.network",
    "setupad.com", "clickio.com", "adpushup.com", "publift.com", "nitropay.com", "sovrn.com",
    "33across.com", "popads.net", "popcash.net", "propellerads.com", "propellerads.net",
    "monetag.com", "exoclick.com", "exosrv.com", "realsrv.com", "juicyads.com", "adsterra.com",
    "adsterratools.com", "highcpmrevenuegate.com", "highrevenuegate.com", "effectivegatecpm.com",
    "profitablegatecpm.com", "topcreativeformat.com", "highperformanceformat.com", "highcpmgate.com",
    "clickadu.com", "clickadilla.com", "clickaine.com", "hilltopads.net", "hilltopads.com",
    "hilltopads.org", "adcash.com", "acscdn.com", "admaven.com", "ad-maven.com", "pushground.com",
    "richpush.co", "richads.com", "galaksion.com", "evadav.com", "pushame.com", "dolohen.com",
    "inpagepush.com", "in-page-push.com", "inpagepush.net", "push-sdk.com", "pushsdk.com",
    "pushimg.com", "alwingulla.com", "al5sm.com", "thubanoa.com", "upskittyan.com", "gloaphoo.net",
    "iclickcdn.com", "groleegni.net", "phengung.net", "pemsrv.com", "magsrv.com", "adxadserv.com",
    "pushance.com", "notix.io", "propu.sh", "pushnami.com", "webpushs.com", "pushwelcome.com",
    "pushub.net", "pushhouse.net", "push.house", "rollerads.com", "mybid.io", "kadam.net",
    "dao.ad", "daopush.com", "froggyads.com", "mondiad.com", "exdynsrv.com", "tzegilo.com",
    "glizauvo.net", "stoampaliy.net", "grookilteepsou.net", "vemtoutcheeg.com", "mgid.com",
    "taboola.com", "outbrain.com", "revcontent.com", "adskeeper.com", "adskeeper.co.uk",
    "trafficjunky.com", "juicyads.net", "plugrush.net", "ero-advertising.net", "adxpansion.com",
    "traffichaus.com", "adultadworld.com", "popads.media", "chaturbate.com", "bongacams.com",
    "stripchat.com", "livejasmin.com", "cam4.com", "camsoda.com", "myfreecams.com",
    "flirt4free.com", "imlive.com", "xcams.com", "cams.com", "adultfriendfinder.com",
    "jerkmate.com", "nutaku.net", "bet365.com", "stake.com", "bc.game", "roobet.com",
    "betfair.com", "betway.com", "22bet.com", "megapari.com", "betano.com",
    "888casino.com", "888sport.com", "dafabet.com", "10cric.com", "melbet.org",
    "1xbet.mobi", "mostbet.org", "parimatch.in", "baji.live", "jeetwin.com",
    "babu88.live", "jili.games", "jilibet.com", "pgsoft.com", "slotomania.com",
    "betsson.com", "unibet.com", "williamhill.com", "bwin.com",
    "hot-india.com", "go.hot-india.com", "creative.hot-india.com",
    "lelylakybyhawu.com", "pxl-eu.lelylakybyhawu.com",
    "dmsik.com", "go.dmsik.com", "faphouse4.com", "faphouse.com",
    "html-load.com", "stg.html-load.com", "0.stg.html-load.com", "cdn.html-load.com",
    "adtng.com", "twinrdsrv.com", "twinrdsyte.com", "xlirdr.com", "strpst.com",
    "rmhfrtnd.com", "mnaspm.com", "bngpt.com", "bidgear.com", "onclkds.com",
    "onclickmax.com", "onclickperformance.com", "onclickprediction.com",
    "onclicksuper.com", "oclasrv.com", "adnium.com", "zeropark.com",
    "trafficforce.com", "deloplen.com", "thaudray.com", "uiz.io",
    "agl002.online", "spix.agl002.online", "v-c.spix.agl002.online",
    "fygonotabozyju.com", "cdn.fygonotabozyju.com",
    "xhspot.com", "xhping.com", "xhad.com", "ts-srv.com", "trafficstars.com", "trafficstars.net",
    "xhamsterlive.com", "xhamsterlive.org"
  ];
  let pathMarkers = [
    "/inpage-push", "/inpage_push", "/inpage.js", "/ipp.js", "/push-ad", "/push_ad",
    "/social-bar", "/socialbar", "/anchor-ad", "/sticky-ad", "/floating-ad", "/corner-ad",
    "/slider-ad", "/vignette-ad", "/popunder", "/clickunder", "/afu.php", "/ntfc.php",
    "/invoke.js", "/pagead/js/adsbygoogle", "/tag/js/gpt.js", "/apstag.js",
    "/adult-ad", "/adult_ad", "/cam-ad", "/cam_ad", "/casino-ad", "/casino_ad",
    "/betting-ad", "/bet-ad", "/slot-ad", "/gambling-ad", "/18plus",
    "/pop-ad", "/pop_ad", "/popunder/", "/clickunder/",
    "/do2/click", "/do1/click", "/do3/click", "/belowvid", "/bck-belowvid",
    "/html-load", "/loader.min.js", "/vast.xml", "/vmap.xml", "/preroll", "/midroll",
    "googleadservices.com/pagead", "/pagead/", "/api/stats/ads",
    "/youtubei/v1/player/ad_break", "/ptracking", "/pcs/activeview", "/get_midroll_info"
  ];
  const ROTATING_PXL_HOST_RE = /^pxl(?:-[a-z0-9]{1,8})+\.[a-z0-9-]+\.[a-z]{2,}$/i;
  const HOT_INDIA_HOST_RE = /(?:^|\.)hot-india\.[a-z]{2,}$/i;
  const FAPHOUSE_HOST_RE = /(?:^|\.)faphouse[0-9a-z-]*\.[a-z]{2,}$/i;
  const HTML_LOAD_HOST_RE = /(?:^|\.)(?:[0-9a-z-]+\.)*html-load\.[a-z]{2,}$/i;
  const DMSIK_HOST_RE = /(?:^|\.)dmsik\.[a-z]{2,}$/i;
  const AGL_AD_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*agl\d{2,4}\.(?:online|site|xyz|top|click|fun|live|shop|info|icu|pro)$/i;
  const FYGONOTABOZYJU_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*fygonotabozyju\.[a-z]{2,}$/i;
  const GO_SAFE_FIRST_PARTY_RE = /(?:^|\.)(?:google|youtube|microsoft|github|gitlab|apple|mozilla|cloudflare|amazon|paypal|stripe)\.[a-z]{2,}$/i;
  const GO_TRACKER_QUERY_RE = /(?:^|[?&])(?:userid|memberid|utm_source|utm_medium|utm_campaign|click_?id|subid|zoneid|aff_?id|creative_?id|campaign_?id)=/i;
  const ROTATING_CLICK_PATH_RE = /\/(?:do\d*|clk\d*|trk\d*|redir\d*)\/click(?:\?|\/|$)|\/click\?(?:[^#]*&)?c=[a-z0-9_%-]{6,}/i;
  const BELOWVID_QUERY_RE = /(?:^|[?&])(?:campaign=belowvid(?:eo)?|source=bck-belowvid|realdomain=(?:creative\.)?[^&]*(?:hot-india|exoclick|juicyads|trafficjunky|adsterra|monetag|propeller|popads|popcash|stripchat|chaturbate|bongacams|lelylakybyhawu|faphouse|dmsik|html-load)[^&]*|target=(?:www\.|go\.|creative\.)?(?:hot-india|lelylakybyhawu|chaturbate|stripchat|bongacams|faphouse[0-9a-z-]*|dmsik)\.[a-z]{2,}[^&]*)(?:&|$)/i;

  const PROTECTED_TAGS = new Set([
    "HTML", "BODY", "HEAD", "MAIN", "ARTICLE", "NAV", "HEADER", "FOOTER",
    "FORM", "VIDEO", "AUDIO", "SCRIPT", "STYLE", "LINK", "META", "NOSCRIPT"
  ]);

  const PROTECTED_ROLES = new Set([
    "navigation", "main", "banner", "contentinfo", "search", "menubar", "tablist", "toolbar"
  ]);

  const PROTECTED_ATTR_RE = /(?:cookie|consent|gdpr|ccpa|onetrust|quantcast|didomi|cookiebot|trustarc|usercentrics|fc-consent|cmpbox|osano|age[-_]?gate|age[-_]?verification|age[-_]?disclaimer|navbar|bottom[-_]?nav|tab[-_]?bar|app[-_]?bar|site[-_]?header|main[-_]?header|site[-_]?nav|primary[-_]?nav|user[-_]?menu|dropdown[-_]?menu|breadcrumb|checkout|shopping[-_]?cart|cart[-_]?bar|buy[-_]?bar|price[-_]?bar|vjs-|jw-|plyr|shaka-|video-?js|media-?player|artplayer|dplayer|fluid_video|fluid_controls|fp_controls|fp_progress|kt-player|kt-control|xplayer|xh[-_]?player|player[-_]?container|timebar|time[-_]?bar|seekbar|seek[-_]?bar|scrubber|timeline|progress[-_]?bar|control[-_]?bar|controlbar|player[-_]?controls|intercom|zendesk|crisp-client|hubspot-messages|drift-widget|tawk-|livechat)/i;
  const PLAYER_PROTECTED_ANCESTOR_SEL = ".video-js,.vjs-control-bar,.jwplayer,.jw-controlbar,.plyr,.plyr__controls,.shaka-controls-container,.fluid_video_wrapper,.fp_controls,.kt-player,.xplayer,.xplayer-controls,.xplayer-settings,.dplayer,.artplayer-app,[class*='xplayer'],[class*='timebar'],[class*='time-bar'],[class*='seekbar'],[class*='seek-bar'],[class*='scrubber'],[class*='player-controls'],[class*='control-bar'],[class*='controlbar']";

  const CONSENT_TEXT_RE = /\b(cookie|cookies|gdpr|ccpa|privacy\s+preferences|privacy\s+choices|privacy\s+policy|consent|accept\s+all|reject\s+all|manage\s+preferences|cookie\s+settings|we\s+use\s+cookies)\b/i;

  const LOGIN_CHECKOUT_TEXT_RE = /\b(sign\s+in|log\s+in|login|create\s+account|two-?factor|verification\s+code|continue\s+with\s+(?:google|apple)|add\s+to\s+cart|buy\s+now|proceed\s+to\s+checkout|checkout|place\s+order|view\s+cart|shopping\s+bag|pay\s+now)\b/i;

  const AD_ATTR_RE = /(?:^|[-_\s])(inpage[-_]?push|ipush|push[-_]?notif(?:ication)?[-_]?ad|notif[-_]?ad|ad[-_]?notif|social[-_]?bar|sticky[-_]?ad|fixed[-_]?ad|bottom[-_]?ad|float(?:ing)?[-_]?ad|corner[-_]?ad|anchor[-_]?ad|ad[-_]?anchor|vignette[-_]?ad|google[-_]?vignette|adsbygoogle|pop[-_]?ad|popunder|slider[-_]?ad|slide[-_]?in[-_]?ad|adult[-_]?ad|cam[-_]?ad|slot[-_]?ad|sportsbook[-_]?ad|gambling[-_]?ad|casino[-_]?ad|below[-_]?vid(?:eo)?|bck[-_]?belowvid|bet[-_]?banner|banner[-_]?ad|ad[-_]?banner|ad[-_]?card|ad[-_]?overlay|ad[-_]?popup|ad[-_]?modal|ad[-_]?slot|ad[-_]?wrapper|ad[-_]?container|ad[-_]?unit|ad[-_]?toast|ezmob[-_]?footer|adthrive[-_]?footer|mv[-_]?ad[-_]?footer|primis[-_]?sticky|connatix[-_]?sticky|vdo[-_]?ai|monetag|adsterra|propellerads|exoclick|trafficjunky|juicyads|mgid|taboola|outbrain|adskeeper|hilltopads|evadav|galaksion|rollerads|richads|hot[-_]?india)(?:$|[-_\s\d])/i;

  const AD_CTA_TEXT_RE = /\b(sponsored|advertisement|promoted|ad\s+by|ads\s+by|play\s+now|claim\s+(?:your\s+)?bonus|cash\s*out|free\s+spins?|deposit\s+bonus|welcome\s+bonus|withdraw\s+now|bet\s+now|spin\s*(?:&|and)\s*win|win\s+(?:real\s+)?cash|jackpot|1xbet|1win|melbet|mostbet|betwinner|linebet|pin-?up|parimatch|glory\s*casino|jeetbuzz|baji\s*999|babu\s*88|krikya|nagad\s*88|crickex|marvelbet|bet365|stake\.com|bc\.game|roobet|22bet|megapari|betano|dafabet|10cric|jili\s*bet|live\s+cams?|sex\s+chat|adult\s+dating|hot\s+singles|meet\s+singles|18\+\s+only|chaturbate|stripchat|bongacams|livejasmin|camsoda|jerkmate|claim\s+prize|you\s+won|bonus\s+waiting|new\s+message|1\s+unread\s+message|tap\s+to\s+claim|install\s+now|update\s+required|virus\s+detected)\b/i;

  const CLOSE_CROSS_TEXT_RE = /^(?:[×✕✖╳✘✗xX]|close|dismiss|skip|hide)$/;
  const CLOSE_ATTR_RE = /(?:^|[-_\s])(close|dismiss|cancel|remove|exit|cross|btn[-_]?x|x[-_]?btn)(?:$|[-_\s\d])/i;
  const REAL_DOWNLOAD_EXT_RE = /\.(apk|apks|xapk|zip|rar|7z|tar|gz|tgz|bz2|xz|pdf|epub|doc|docx|xls|xlsx|ppt|pptx|csv|iso|img|dmg|exe|msi|deb|rpm|mp4|mkv|webm|mp3|flac|wav|m4a)(\?|#|$)/i;
  const CMP_DOMAINS = [
    "fundingchoicesmessages.google.com", "cookielaw.org", "onetrust.com", "cookiebot.com",
    "didomi.io", "privacy-center.org", "consensu.org", "trustarc.com", "usercentrics.eu",
    "privacy-mgmt.com", "cmp.osano.com", "consentmanager.net"
  ];

  // Preemptive zero-flicker stylesheet for known floating/sticky/anchor/vignette/social-bar/in-page-push ads.
  const PREEMPTIVE_AD_CSS = [
    `[${HIDDEN_ATTR}="1"]`,
    "ins.adsbygoogle[data-anchor-status]",
    "ins.adsbygoogle.adsbygoogle-noablate",
    ".adsbygoogle-noablate",
    "#google_vignette",
    ".google-auto-placed",
    "[id^='google_ads_iframe_']",
    "[id*='google_ads_iframe'][style*='fixed']",
    "[data-anchor-status='displayed']",
    "[data-anchor-status='ready-to-display']",
    "amp-sticky-ad",
    ".ezmob-footer",
    ".ezoic-ad-footer",
    ".adthrive-footer",
    ".adthrive-sticky-outstream",
    ".mv-ad-footer",
    ".mediavine-sticky",
    ".primis-sticky",
    ".connatix-sticky",
    ".vdo-ai-floating",
    ".raptive-footer",
    "[class*='inpage-push']",
    "[class*='inpage_push']",
    "[id*='inpage-push']",
    "[id*='inpage_push']",
    "[class*='social-bar']",
    "[id*='social-bar']",
    "[class*='socialbar']",
    "[id*='socialbar']",
    "[class*='sticky-ad']",
    "[id*='sticky-ad']",
    "[class*='sticky_ad']",
    "[id*='sticky_ad']",
    "[class*='floating-ad']",
    "[id*='floating-ad']",
    "[class*='floating_ad']",
    "[id*='floating_ad']",
    "[class*='anchor-ad']",
    "[id*='anchor-ad']",
    "[class*='ad-anchor']",
    "[id*='ad-anchor']",
    "[class*='corner-ad']",
    "[id*='corner-ad']",
    "[class*='bottom-ad']",
    "[id*='bottom-ad']",
    "[class*='vignette-ad']",
    "[id*='vignette-ad']",
    "[class*='slider-ad']",
    "[id*='slider-ad']",
    "[class*='slide-in-ad']",
    "[id*='slide-in-ad']",
    "[class*='interstitial-ad']",
    "[id*='interstitial-ad']",
    "[class*='popunder']",
    "[id*='popunder']",
    "ins.adsbygoogle",
    "[data-ad-slot]",
    "[data-ad-client]",
    "[id^='div-gpt-ad']",
    ".vjs-pause-ad",
    ".jw-pause-ad",
    "[class*='pause-ad']",
    "[class*='pause_ad']",
    "[id*='taboola-']",
    "[class*='trc_related_container']",
    ".OUTBRAIN",
    "[class*='mgid-widget']",
    "[id*='M_ScriptRoot']",
    "[class*='casino-ad']",
    "[id*='casino-ad']",
    "[class*='adult-ad']",
    "[id*='adult-ad']",
    "[class*='gambling-ad']",
    "[id*='gambling-ad']",
    "[class*='bet-banner']",
    "[id*='bet-banner']",
    "iframe[src*='trafficjunky']",
    "iframe[src*='juicyads']",
    "iframe[src*='exoclick']",
    "iframe[src*='chaturbate']",
    "iframe[src*='stripchat']",
    "iframe[src*='bongacams']",
    "iframe[src*='hot-india']",
    "iframe[src*='lelylakybyhawu']",
    "iframe[src*='belowvid']",
    "iframe[src*='/do2/click']",
    "a[href*='hot-india.com']",
    "a[href*='lelylakybyhawu.com']",
    "a[href*='campaign=belowvid']",
    "a[href*='BCK-BELOWVID']",
    "a[href*='/do2/click']",
    "script[src*='hot-india']",
    "script[src*='lelylakybyhawu']",
    "img[src*='hot-india']",
    "img[src*='belowvid']",
    "iframe[src*='dmsik.com']",
    "iframe[src*='faphouse']",
    "iframe[src*='html-load.com']",
    "script[src*='html-load.com']",
    "script[src*='dmsik.com']",
    "a[href*='go.dmsik.com']",
    "a[href*='faphouse']",
    "img[src*='faphouse']",
    "iframe[src*='agl002.online']",
    "script[src*='agl002.online']",
    "a[href*='agl002.online']",
    "img[src*='agl002.online']",
    "iframe[src*='fygonotabozyju']",
    "script[src*='fygonotabozyju']",
    "a[href*='fygonotabozyju']",
    "img[src*='fygonotabozyju']",
    "iframe[src*='trafficstars']",
    "iframe[src*='tsyndicate']",
    "iframe[src*='strpst']",
    "iframe[src*='rmhfrtnd']",
    "iframe[src*='xhspot']",
    "iframe[src*='xhamsterlive']",
    "a[href*='xhamsterlive']",
    ".player-ads-overlay",
    ".xplayer-ads",
    ".ts-native-spot",
    ".underplayer-ad",
    ".below-video-ad",
    "[data-spot]"
  ].join(",\n") + ` {
    display: none !important;
    visibility: hidden !important;
    opacity: 0 !important;
    height: 0 !important;
    min-height: 0 !important;
    max-height: 0 !important;
    width: 0 !important;
    margin: 0 !important;
    padding: 0 !important;
    border: 0 !important;
    overflow: hidden !important;
    pointer-events: none !important;
    transform: none !important;
    transition: none !important;
    animation: none !important;
  }`;

  const CANDIDATE_SELECTOR = [
    "iframe",
    "ins",
    "amp-sticky-ad",
    "[data-anchor-status]",
    "[id*='ad']",
    "[class*='ad']",
    "[class*='push']",
    "[id*='push']",
    "[class*='social']",
    "[class*='sticky']",
    "[class*='float']",
    "[class*='corner']",
    "[class*='toast']",
    "[class*='notif']",
    "[class*='banner']",
    "[class*='vignette']",
    "[style*='position: fixed']",
    "[style*='position:fixed']",
    "[style*='z-index']"
  ].join(",");

  let rootObserver = null;
  const pendingCandidates = new Set();
  let flushScheduled = false;
  let scrollSettleTimer = null;
  let removedFloatingCount = 0;

  function isVideoActivelyPlaying() {
    try {
      const vids = document.getElementsByTagName("video");
      for (let i = 0; i < vids.length && i < 6; i++) {
        const v = vids[i];
        if (v && !v.paused && !v.ended && v.readyState >= 2) return true;
      }
    } catch (_) {}
    return false;
  }

  function isFullscreenPaused() {
    if (hostFullscreenActive || isScrollingNow || isVideoActivelyPlaying()) return true;
    try {
      if (document.fullscreenElement || document.webkitFullscreenElement || document.mozFullScreenElement) {
        return true;
      }
    } catch (_) {}
    return false;
  }

  function extractHost(url) {
    try {
      if (!url || typeof url !== "string") return "";
      return new URL(url, location.href).hostname.toLowerCase().replace(/\.$/, "");
    } catch (_) {
      return "";
    }
  }

  function canonicalHost(host) {
    return (host || "").toLowerCase().replace(/^(www\.|m\.)/, "");
  }

  function registrableRoot(host) {
    const h = canonicalHost(host);
    const parts = h.split(".").filter(Boolean);
    if (parts.length <= 2) return h;
    const secondLast = parts[parts.length - 2];
    const last = parts[parts.length - 1];
    if (last.length === 2 && (secondLast === "co" || secondLast === "com" || secondLast === "org" || secondLast === "net" || secondLast === "gov" || secondLast === "edu" || secondLast === "ac")) {
      return parts.slice(-3).join(".");
    }
    return parts.slice(-2).join(".");
  }

  function isSameSite(hostA, hostB) {
    if (!hostA || !hostB) return false;
    const ca = canonicalHost(hostA);
    const cb = canonicalHost(hostB);
    if (ca === cb) return true;
    return registrableRoot(ca) === registrableRoot(cb);
  }

  function hostMatchesList(host, list) {
    if (!host) return false;
    for (let i = 0; i < list.length; i++) {
      const d = list[i];
      if (host === d || host.endsWith("." + d)) return true;
    }
    return false;
  }

  function isKnownAdUrl(url) {
    if (!url || typeof url !== "string") return false;
    const host = extractHost(url);
    if (host && hostMatchesList(host, CMP_DOMAINS)) return false;
    if (host && (host.startsWith("adservice.google.") || HOT_INDIA_HOST_RE.test(host) || ROTATING_PXL_HOST_RE.test(host) || FAPHOUSE_HOST_RE.test(host) || HTML_LOAD_HOST_RE.test(host) || DMSIK_HOST_RE.test(host) || AGL_AD_HOST_RE.test(host) || FYGONOTABOZYJU_HOST_RE.test(host) || hostMatchesList(host, adDomains) || hostMatchesList(host, rememberedAdDomains))) {
      return true;
    }
    const lower = url.toLowerCase();
    if (ROTATING_CLICK_PATH_RE.test(lower)) return true;
    const qPos = lower.indexOf("?");
    if (qPos !== -1) {
      const q = lower.slice(qPos + 1);
      if (host && host.startsWith("go.") && !GO_SAFE_FIRST_PARTY_RE.test(host) && GO_TRACKER_QUERY_RE.test(q)) {
        return true;
      }
      if (BELOWVID_QUERY_RE.test(q)) return true;
      if (q.indexOf("belowvid") !== -1 && (q.indexOf("realdomain=") !== -1 || q.indexOf("source=bck-") !== -1 || q.indexOf("target=") !== -1)) {
        return true;
      }
    }
    for (let i = 0; i < pathMarkers.length; i++) {
      if (lower.indexOf(pathMarkers[i]) !== -1) return true;
    }
    return false;
  }

  function injectStyleIntoRoot(root) {
    if (!enabled || !root) return;
    try {
      if (root === document) {
        if (document.getElementById(STYLE_ID)) return;
        const style = document.createElement("style");
        style.id = STYLE_ID;
        style.textContent = PREEMPTIVE_AD_CSS;
        const target = document.head || document.documentElement;
        if (target) target.appendChild(style);
      } else if (root instanceof ShadowRoot) {
        if (root.querySelector("style[data-luma-floating-css='1']")) return;
        const style = document.createElement("style");
        style.setAttribute("data-luma-floating-css", "1");
        style.textContent = PREEMPTIVE_AD_CSS;
        root.appendChild(style);
      }
    } catch (_) {}
  }

  function removePreemptiveStyles() {
    try {
      const el = document.getElementById(STYLE_ID);
      if (el && el.parentNode) el.parentNode.removeChild(el);
    } catch (_) {}
  }

  function getAttrSignature(el) {
    if (!el || el.nodeType !== 1) return "";
    const id = typeof el.id === "string" ? el.id : "";
    const cls = typeof el.className === "string"
      ? el.className
      : (el.getAttribute ? (el.getAttribute("class") || "") : "");
    const dataAd = (el.getAttribute && (
      el.getAttribute("data-ad-slot") ||
      el.getAttribute("data-ad-client") ||
      el.getAttribute("data-anchor-status") ||
      el.getAttribute("data-google-query-id") ||
      el.getAttribute("data-zone") ||
      el.getAttribute("data-testid") ||
      ""
    )) || "";
    const aria = (el.getAttribute && el.getAttribute("aria-label")) || "";
    return (id + " " + cls + " " + dataAd + " " + aria).trim();
  }

  function countLinksAndCheckAdDomain(el) {
    const pageHost = location.hostname || "";
    let sameOriginLinks = 0;
    let externalLinks = 0;
    let hasAdDomain = false;
    let hasRealDownload = false;

    const inspectAnchor = (a) => {
      if (!a || !a.getAttribute) return;
      const href = a.getAttribute("href") || "";
      if (!href || href === "#" || href.startsWith("javascript:")) return;
      if (isKnownAdUrl(href)) {
        hasAdDomain = true;
        externalLinks++;
        return;
      }
      if (a.hasAttribute("download") || REAL_DOWNLOAD_EXT_RE.test(href)) {
        hasRealDownload = true;
      }
      const h = extractHost(href);
      if (!h || isSameSite(h, pageHost)) {
        sameOriginLinks++;
      } else {
        externalLinks++;
      }
    };

    try {
      if (el.tagName === "A") inspectAnchor(el);
      const anchors = el.querySelectorAll ? el.querySelectorAll("a[href]") : [];
      const limit = Math.min(anchors.length, 24);
      for (let i = 0; i < limit; i++) inspectAnchor(anchors[i]);

      if (el.tagName === "IFRAME") {
        const src = el.getAttribute("src") || el.getAttribute("data-src") || "";
        if (isKnownAdUrl(src) || /google_ads_iframe|aswift_/i.test(el.id || el.name || "")) {
          hasAdDomain = true;
        }
      }
      const iframes = el.querySelectorAll ? el.querySelectorAll("iframe") : [];
      const iframeLimit = Math.min(iframes.length, 8);
      for (let i = 0; i < iframeLimit; i++) {
        const f = iframes[i];
        const src = f.getAttribute("src") || f.getAttribute("data-src") || "";
        if (isKnownAdUrl(src) || /google_ads_iframe|aswift_/i.test(f.id || f.name || "")) {
          hasAdDomain = true;
          break;
        }
      }
      if (!hasAdDomain && el.querySelector) {
        const adIns = el.querySelector("ins.adsbygoogle, [data-ad-slot], [data-ad-client], [data-google-query-id], [data-anchor-status]");
        if (adIns) hasAdDomain = true;
      }
    } catch (_) {}

    return {
      sameOriginLinks,
      externalLinks,
      hasExternalLinksOnly: externalLinks > 0 && sameOriginLinks === 0,
      hasAdDomain,
      hasRealDownload
    };
  }

  function detectCloseControls(el) {
    let hasCloseCross = false;
    let hasFakeCloseLink = false;
    const pageHost = location.hostname || "";

    const inspectRoot = (root) => {
      if (!root || !root.querySelectorAll) return;
      const nodes = root.querySelectorAll("button, a, span, div, i, svg, [role='button'], [aria-label], [title]");
      const limit = Math.min(nodes.length, 48);
      for (let i = 0; i < limit; i++) {
        const n = nodes[i];
        if (n === el) continue;
        const txt = (n.textContent || "").trim();
        const aria = (n.getAttribute && (n.getAttribute("aria-label") || n.getAttribute("title") || "")) || "";
        const sig = ((typeof n.id === "string" ? n.id : "") + " " + (typeof n.className === "string" ? n.className : "") + " " + aria).trim();
        const isSmallTextClose = txt.length > 0 && txt.length <= 7 && CLOSE_CROSS_TEXT_RE.test(txt);
        const isAttrClose = CLOSE_ATTR_RE.test(sig);
        if (!isSmallTextClose && !isAttrClose) continue;

        let rectOk = true;
        try {
          const r = n.getBoundingClientRect();
          if (r.width > 96 || r.height > 72 || (r.width === 0 && r.height === 0)) {
            rectOk = false;
          }
        } catch (_) {}
        if (!rectOk) continue;

        hasCloseCross = true;
        const anchor = n.tagName === "A" ? n : (n.closest ? n.closest("a[href]") : null);
        if (anchor) {
          const href = anchor.getAttribute("href") || "";
          const h = extractHost(href);
          if (isKnownAdUrl(href) || (h && !isSameSite(h, pageHost))) {
            hasFakeCloseLink = true;
          }
        }
      }
    };

    try {
      inspectRoot(el);
      if (el.shadowRoot) inspectRoot(el.shadowRoot);
    } catch (_) {}

    return { hasCloseCross, hasFakeCloseLink };
  }

  function isProtectedUiElement(el, linkInfo, attrSig) {
    if (!el || el.nodeType !== 1) return true;
    const tag = el.tagName ? el.tagName.toUpperCase() : "";
    if (PROTECTED_TAGS.has(tag)) return true;

    const role = ((el.getAttribute && el.getAttribute("role")) || "").trim().toLowerCase();
    if (PROTECTED_ROLES.has(role)) return true;

    try {
      if (el.querySelector) {
        if (el.querySelector("video, audio")) return true;
        if (el.querySelector("input:not([type='hidden']), textarea, select")) return true;
      }
    } catch (_) {}

    const matchesAdAttr = AD_ATTR_RE.test(attrSig);

    // Protect real non-ad download bars/buttons
    if (linkInfo.hasRealDownload && !matchesAdAttr && !linkInfo.hasAdDomain) {
      return true;
    }

    // Protect multi-link same-origin navigation bars (sticky headers / bottom tab bars)
    if (linkInfo.sameOriginLinks >= 3 && !linkInfo.hasAdDomain && !matchesAdAttr) {
      return true;
    }

    // Protect known CMP consent roots, navigation bars, checkout bars, media players, timebars, chat widgets
    if (PROTECTED_ATTR_RE.test(attrSig) && !linkInfo.hasAdDomain) {
      return true;
    }
    try {
      if (el.closest && el.closest(PLAYER_PROTECTED_ANCESTOR_SEL) && !linkInfo.hasAdDomain) {
        const isExplicitAdOverlay = AD_ATTR_RE.test(attrSig);
        if (!isExplicitAdOverlay) return true;
      }
    } catch (_) {}

    const text = (el.textContent || "").trim().slice(0, 900);
    if (text.length > 0) {
      if (CONSENT_TEXT_RE.test(text)) return true;
      if (LOGIN_CHECKOUT_TEXT_RE.test(text) && !linkInfo.hasAdDomain && !matchesAdAttr) {
        return true;
      }
    }

    return false;
  }

  function parseZIndex(cs) {
    if (!cs || !cs.zIndex || cs.zIndex === "auto") return 0;
    const v = parseInt(cs.zIndex, 10);
    return Number.isFinite(v) ? v : 0;
  }

  function countStackedSimilarFixedCards(el, rect) {
    let count = 1;
    try {
      const parent = el.parentElement;
      const peers = parent ? parent.children : [];
      const limit = Math.min(peers.length, 40);
      for (let i = 0; i < limit; i++) {
        const peer = peers[i];
        if (!peer || peer === el || peer.nodeType !== 1) continue;
        if (peer.getAttribute(HIDDEN_ATTR) === "1") continue;
        const pcs = getComputedStyle(peer);
        if (pcs.display === "none" || pcs.visibility === "hidden") continue;
        if (pcs.position !== "fixed") continue;
        const pr = peer.getBoundingClientRect();
        if (pr.width < 60 || pr.height < 28) continue;
        const widthDiff = Math.abs(pr.width - rect.width);
        const heightDiff = Math.abs(pr.height - rect.height);
        if (widthDiff <= 70 && heightDiff <= 70) {
          count++;
        }
      }
    } catch (_) {}
    return count;
  }

  function isEmptyClosedShadowOrOpaqueAdHost(el, cs, rect, vh, attrSig) {
    if (!el || el.nodeType !== 1) return false;
    const parent = el.parentElement;
    if (parent !== document.body && parent !== document.documentElement) return false;
    if (cs.position !== "fixed") return false;
    const z = parseZIndex(cs);
    if (z < 9999) return false;
    if (el.childElementCount !== 0) return false;
    if (((el.textContent || "").trim()).length !== 0) return false;
    if (PROTECTED_ATTR_RE.test(attrSig)) return false;

    const isCompactFloating = rect.width >= 60 && rect.height >= 28 && rect.height <= vh * 0.65;
    if (!isCompactFloating) return false;

    const isCustomTag = el.tagName.indexOf("-") !== -1;
    const hasAdHint = AD_ATTR_RE.test(attrSig);
    const hasObfuscatedOrBlankAttrs = !attrSig || /^[a-z0-9_-]{6,24}$/i.test(attrSig);
    const stacked = countStackedSimilarFixedCards(el, rect) >= 2;

    return isCustomTag || hasAdHint || stacked || (hasObfuscatedOrBlankAttrs && z >= 2147483000);
  }

  function collapseAdElement(el, reason, isAnchorOrVignette) {
    if (!el || el.nodeType !== 1) return;
    if (el.getAttribute(HIDDEN_ATTR) === "1") return;

    try {
      el.setAttribute(HIDDEN_ATTR, "1");
      el.style.setProperty("display", "none", "important");
      el.style.setProperty("visibility", "hidden", "important");
      el.style.setProperty("opacity", "0", "important");
      el.style.setProperty("height", "0px", "important");
      el.style.setProperty("min-height", "0px", "important");
      el.style.setProperty("max-height", "0px", "important");
      el.style.setProperty("width", "0px", "important");
      el.style.setProperty("margin", "0px", "important");
      el.style.setProperty("padding", "0px", "important");
      el.style.setProperty("border", "0px", "important");
      el.style.setProperty("pointer-events", "none", "important");
      el.style.setProperty("transform", "none", "important");
      el.style.setProperty("transition", "none", "important");
      el.style.setProperty("animation", "none", "important");
      el.style.setProperty("background", "none", "important");
      el.style.setProperty("background-color", "transparent", "important");
      el.style.setProperty("backdrop-filter", "none", "important");
      el.style.setProperty("box-shadow", "none", "important");
      el.style.setProperty("overflow", "hidden", "important");
      removedFloatingCount++;

      // Collapse empty non-protected wrapper ancestors (up to 4 levels) so no black rectangle or gap sits behind.
      let ancestor = el.parentElement;
      for (let depth = 0; depth < 4 && ancestor; depth++) {
        const tag = ancestor.tagName ? ancestor.tagName.toUpperCase() : "";
        if (PROTECTED_TAGS.has(tag)) break;
        const ancSig = getAttrSignature(ancestor);
        if (PROTECTED_ATTR_RE.test(ancSig)) break;
        let visibleChildCount = 0;
        const kids = ancestor.children;
        for (let i = 0; i < kids.length; i++) {
          const k = kids[i];
          if (k.getAttribute(HIDDEN_ATTR) === "1") continue;
          const kcs = getComputedStyle(k);
          if (kcs.display !== "none" && kcs.visibility !== "hidden") {
            visibleChildCount++;
            break;
          }
        }
        const ancText = (ancestor.textContent || "").trim();
        if (visibleChildCount === 0 && (ancText.length === 0 || AD_ATTR_RE.test(ancSig))) {
          const acs = getComputedStyle(ancestor);
          if (acs.position === "fixed" || acs.position === "sticky" || AD_ATTR_RE.test(ancSig) || ancText.length === 0) {
            ancestor.setAttribute(HIDDEN_ATTR, "1");
            ancestor.style.setProperty("display", "none", "important");
            ancestor.style.setProperty("height", "0px", "important");
            ancestor.style.setProperty("min-height", "0px", "important");
            ancestor.style.setProperty("max-height", "0px", "important");
            ancestor.style.setProperty("margin", "0px", "important");
            ancestor.style.setProperty("padding", "0px", "important");
            ancestor.style.setProperty("background", "none", "important");
            ancestor.style.setProperty("background-color", "transparent", "important");
            ancestor.style.setProperty("backdrop-filter", "none", "important");
            ancestor.style.setProperty("box-shadow", "none", "important");
            ancestor.style.setProperty("pointer-events", "none", "important");
            ancestor = ancestor.parentElement;
            continue;
          }
        }
        break;
      }

      removeOrphanedDarkAdBackdrops();
      reclaimAdBodySpacingAndScroll();
      if (isAnchorOrVignette && document.documentElement) {
        // Trigger a single smooth layout/repaint flush only after removing a floating ad so no black hole remains.
        void document.documentElement.scrollTop;
      }

      reportBlockedAd(reason);
    } catch (_) {}
  }

  function removeOrphanedDarkAdBackdrops() {
    if (removedFloatingCount <= 0 || hasOpenLegitimateDialog()) return;
    try {
      const vw = window.innerWidth || 390;
      const vh = window.innerHeight || 844;
      const bodyKids = document.body ? document.body.children : [];
      for (let i = 0; i < bodyKids.length && i < 60; i++) {
        const el = bodyKids[i];
        if (!el || el.nodeType !== 1 || el.getAttribute(HIDDEN_ATTR) === "1") continue;
        const tag = el.tagName ? el.tagName.toUpperCase() : "";
        if (PROTECTED_TAGS.has(tag)) continue;
        const sig = getAttrSignature(el);
        if (PROTECTED_ATTR_RE.test(sig)) continue;
        const cs = getComputedStyle(el);
        if (cs.position !== "fixed" || cs.display === "none" || cs.visibility === "hidden") continue;
        const rect = el.getBoundingClientRect();
        if (rect.width < vw * 0.7 && rect.height < vh * 0.35) continue;
        if (el.querySelector && el.querySelector("video, audio, form, input:not([type='hidden']), main, article")) continue;
        const text = (el.textContent || "").trim();
        if (text.length > 0 && (CONSENT_TEXT_RE.test(text) || LOGIN_CHECKOUT_TEXT_RE.test(text))) continue;
        const bg = (cs.backgroundColor || "").replace(/\s+/g, "");
        const hasDarkOverlay = /^rgba\(0,0,0,0?\.[1-9]/.test(bg) || bg === "rgb(0,0,0)" || (cs.backdropFilter && cs.backdropFilter !== "none");
        if (hasDarkOverlay && text.length === 0 && (AD_ATTR_RE.test(sig) || parseZIndex(cs) >= 999)) {
          el.setAttribute(HIDDEN_ATTR, "1");
          el.style.setProperty("display", "none", "important");
          el.style.setProperty("background", "none", "important");
          el.style.setProperty("backdrop-filter", "none", "important");
          el.style.setProperty("pointer-events", "none", "important");
        }
      }
    } catch (_) {}
  }

  function hasOpenLegitimateDialog() {
    try {
      const dialogs = document.querySelectorAll("dialog[open], [role='dialog'], [role='alertdialog']");
      for (let i = 0; i < dialogs.length; i++) {
        const d = dialogs[i];
        if (d.getAttribute(HIDDEN_ATTR) === "1") continue;
        const cs = getComputedStyle(d);
        if (cs.display === "none" || cs.visibility === "hidden" || parseFloat(cs.opacity || "1") < 0.05) continue;
        const sig = getAttrSignature(d);
        const text = (d.textContent || "").trim().slice(0, 600);
        if (PROTECTED_ATTR_RE.test(sig) || CONSENT_TEXT_RE.test(text) || LOGIN_CHECKOUT_TEXT_RE.test(text) || d.querySelector("input:not([type='hidden'])")) {
          return true;
        }
      }
    } catch (_) {}
    return false;
  }

  function reclaimAdBodySpacingAndScroll() {
    if (removedFloatingCount <= 0) return;
    try {
      const roots = [document.body, document.documentElement];
      for (let i = 0; i < roots.length; i++) {
        const root = roots[i];
        if (!root || !root.style) continue;
        const inlinePadBottom = parseFloat(root.style.paddingBottom || "0");
        if (inlinePadBottom >= 40 && inlinePadBottom <= 260) {
          root.style.removeProperty("padding-bottom");
        }
        const inlinePadTop = parseFloat(root.style.paddingTop || "0");
        if (inlinePadTop >= 40 && inlinePadTop <= 200) {
          root.style.removeProperty("padding-top");
        }
        if (root.style.overflow === "hidden" || root.style.overflowY === "hidden") {
          if (!hasOpenLegitimateDialog()) {
            root.style.removeProperty("overflow");
            root.style.removeProperty("overflow-y");
          }
        }
      }
    } catch (_) {}
  }

  function reportBlockedAd(reason) {
    try {
      const key = (location.hostname || "") + "|" + reason;
      if (REPORTED_KEYS.has(key)) return;
      REPORTED_KEYS.add(key);
      if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
        browser.runtime.sendMessage({
          type: "ad_blocked",
          pageUrl: location.href,
          blockedUrl: "cosmetic://floating/" + reason,
          kind: "cosmetic"
        }).catch(() => {});
      }
    } catch (_) {}
  }

  function evaluateElement(el) {
    if (!enabled || !el || el.nodeType !== 1) return;
    if (el.getAttribute(HIDDEN_ATTR) === "1") return;
    if (el.id === STYLE_ID) return;

    const tag = el.tagName ? el.tagName.toUpperCase() : "";
    if (PROTECTED_TAGS.has(tag)) return;

    // Inspect open shadow roots first so their internal floating ads also get preemptive CSS and evaluation.
    if (el.shadowRoot) {
      attachShadowRootGuard(el.shadowRoot);
    }

    let cs;
    let rect;
    try {
      cs = getComputedStyle(el);
      if (cs.display === "none" || cs.visibility === "hidden") return;
      rect = el.getBoundingClientRect();
    } catch (_) {
      return;
    }

    const vw = window.innerWidth || document.documentElement.clientWidth || 390;
    const vh = window.innerHeight || document.documentElement.clientHeight || 844;
    if (rect.width <= 0 && rect.height <= 0) return;

    const attrSig = getAttrSignature(el);
    const linkInfo = countLinksAndCheckAdDomain(el);
    if (isProtectedUiElement(el, linkInfo, attrSig)) return;

    const pos = cs.position || "static";
    const isFloating = pos === "fixed" || pos === "sticky";
    const zIndex = parseZIndex(cs);
    const isHighZOverlay = (isFloating || pos === "absolute") && zIndex >= 50;
    const isExtremeZFixed = isFloating && zIndex >= 9999;
    const isDirectChildOfBodyOrHtml = el.parentElement === document.body || el.parentElement === document.documentElement;
    const compactFloating = rect.height >= 28 && rect.height <= vh * 0.65 && rect.width >= 60;
    const isVignetteSized = pos === "fixed" && zIndex >= 999 && rect.width >= vw * 0.7 && rect.height >= vh * 0.7;
    const matchesAdAttr = AD_ATTR_RE.test(attrSig);
    const textSnippet = (el.textContent || "").trim().slice(0, 600);
    const matchesAdText = textSnippet.length > 0 && AD_CTA_TEXT_RE.test(textSnippet);
    const hasOpenShadow = !!el.shadowRoot;

    // Rule 1: Explicit ad unit / anchor / vignette / social-bar attribute or known ad iframe/domain
    if (linkInfo.hasAdDomain && (isFloating || isHighZOverlay || compactFloating || isVignetteSized)) {
      collapseAdElement(el, "ad_domain_floating", isFloating || isVignetteSized);
      return;
    }
    if (matchesAdAttr && (isFloating || isHighZOverlay || compactFloating || isVignetteSized)) {
      collapseAdElement(el, "ad_attr_floating", isFloating || isVignetteSized);
      return;
    }

    // Rule 2: Closed Shadow DOM / opaque direct-body fixed floating ad host
    if (isEmptyClosedShadowOrOpaqueAdHost(el, cs, rect, vh, attrSig)) {
      collapseAdElement(el, "shadow_host_floating", true);
      return;
    }

    // Rule 2B: Invisible full-page tap/click overlay trap covering >= 40% viewport
    if ((pos === "fixed" || pos === "absolute") && rect.width >= vw * 0.4 && rect.height >= vh * 0.4) {
      const opacityVal = parseFloat(cs.opacity || "1");
      const bgNorm = (cs.backgroundColor || "").replace(/\s+/g, "");
      const transparentTrap = (!isNaN(opacityVal) && opacityVal < 0.08) || bgNorm === "transparent" || bgNorm === "rgba(0,0,0,0)";
      const hasVisibleContent = textSnippet.length > 0 || !!(el.querySelector && el.querySelector("img, video, svg, picture, canvas, button, input, form"));
      if (transparentTrap && !hasVisibleContent && (zIndex >= 50 || isDirectChildOfBodyOrHtml || linkInfo.hasAdDomain)) {
        collapseAdElement(el, "invisible_tap_overlay", true);
        return;
      }
    }

    // Rule 2C: Standard IAB inline banner ad slots (300x250, 320x50, 320x100, 728x90, 970x250, 160x600, 300x600, 336x280, 468x60)
    const isIabBannerSize =
      (rect.width >= 290 && rect.width <= 345 && rect.height >= 45 && rect.height <= 290) ||
      (rect.width >= 460 && rect.width <= 985 && rect.height >= 55 && rect.height <= 265) ||
      (rect.width >= 150 && rect.width <= 315 && rect.height >= 580 && rect.height <= 625);
    if (isIabBannerSize && (linkInfo.hasAdDomain || matchesAdAttr)) {
      collapseAdElement(el, "iab_banner_slot", false);
      return;
    }

    // Only run close-cross & stacked-card heuristics on floating or high-z overlay elements
    if (!isFloating && !(pos === "absolute" && zIndex >= 50)) return;

    const closeInfo = detectCloseControls(el);

    // Rule 3: Fake close cross (cross itself is an ad or external link)
    if (closeInfo.hasFakeCloseLink && (isFloating || isHighZOverlay)) {
      collapseAdElement(el, "fake_close_cross", isFloating);
      return;
    }

    // Rule 4: Vignette / fullscreen fixed overlay with ad text or fake close cross
    if (isVignetteSized && (matchesAdText || closeInfo.hasFakeCloseLink)) {
      collapseAdElement(el, "vignette_overlay", true);
      return;
    }

    if (!compactFloating) return;

    // Rule 5: Stacked floating ad cards (2-3 rising notification/toast ads at once with close cross)
    if (pos === "fixed" && closeInfo.hasCloseCross && linkInfo.sameOriginLinks === 0) {
      const stackedCount = countStackedSimilarFixedCards(el, rect);
      if (stackedCount >= 2) {
        collapseAdElement(el, "stacked_floating_cards", true);
        return;
      }
    }

    // Rule 6: Single floating/corner/slide-in card with close cross + ad CTA or external-only links
    if ((isFloating || (pos === "absolute" && zIndex >= 999)) && closeInfo.hasCloseCross && (linkInfo.hasExternalLinksOnly || matchesAdText)) {
      collapseAdElement(el, "floating_card_cta", isFloating);
      return;
    }

    // Rule 7: Open Shadow DOM host directly under body/html acting as floating ad container
    if (hasOpenShadow && isDirectChildOfBodyOrHtml && linkInfo.sameOriginLinks === 0 && (closeInfo.hasCloseCross || isExtremeZFixed || matchesAdText || linkInfo.hasExternalLinksOnly)) {
      collapseAdElement(el, "open_shadow_floating", true);
      return;
    }

    // Rule 8: Direct-body extreme z-index fixed popup card with close cross and zero same-origin links
    if (isExtremeZFixed && isDirectChildOfBodyOrHtml && closeInfo.hasCloseCross && linkInfo.sameOriginLinks === 0) {
      collapseAdElement(el, "extreme_z_floating_card", true);
    }
  }

  function scanRootTargeted(root) {
    if (!enabled || !root || isScrollingNow || isFullscreenPaused()) return;
    try {
      const visited = new Set();
      const check = (node) => {
        if (!node || node.nodeType !== 1 || visited.has(node)) return;
        visited.add(node);
        evaluateElement(node);
      };

      // 1. Always inspect ALL direct children of <html> and <body> (tail-injected ads included!)
      if (root === document) {
        const docKids = document.documentElement ? document.documentElement.children : [];
        for (let i = 0; i < docKids.length; i++) {
          const child = docKids[i];
          if (child !== document.head && child !== document.body) check(child);
        }
        const bodyKids = document.body ? document.body.children : [];
        for (let i = 0; i < bodyKids.length; i++) {
          const bChild = bodyKids[i];
          check(bChild);
          // Inspect one level deeper inside direct-body wrappers that hold stacked floating cards
          if (bChild.getAttribute(HIDDEN_ATTR) !== "1" && bChild.children && bChild.children.length > 0 && bChild.children.length <= 16) {
            for (let j = 0; j < bChild.children.length; j++) {
              check(bChild.children[j]);
            }
          }
        }
      } else if (root instanceof ShadowRoot) {
        const sKids = root.children || [];
        for (let i = 0; i < sKids.length; i++) {
          check(sKids[i]);
        }
      }

      // 2. Targeted selector scan capped conservatively to protect scroll/frame smoothness.
      if (root.querySelectorAll) {
        const matches = root.querySelectorAll(CANDIDATE_SELECTOR);
        const limit = Math.min(matches.length, 240);
        for (let i = 0; i < limit; i++) {
          check(matches[i]);
        }
      }
    } catch (_) {}
  }

  let flushTimer = null;
  let flushRafId = null;
  function flushPendingCandidates() {
    flushScheduled = false;
    flushTimer = null;
    flushRafId = null;
    if (!enabled || isFullscreenPaused()) {
      pendingCandidates.clear();
      return;
    }
    if (isScrollingNow) {
      return;
    }
    const batch = Array.from(pendingCandidates);
    pendingCandidates.clear();
    const startTs = Date.now();
    let processed = 0;
    const maxPerSlice = 14;
    for (let i = 0; i < batch.length && processed < maxPerSlice; i++) {
      if (processed > 0 && Date.now() - startTs >= 4) break;
      const node = batch[i];
      if (!node || !node.isConnected) continue;
      evaluateElement(node);
      processed++;
      if (node.getAttribute && node.getAttribute(HIDDEN_ATTR) !== "1" && node.children && node.children.length > 0 && node.children.length <= 6) {
        for (let j = 0; j < node.children.length && processed < maxPerSlice; j++) {
          evaluateElement(node.children[j]);
          processed++;
        }
      }
    }
    if (processed < batch.length) {
      for (let i = processed; i < Math.min(batch.length, 160); i++) {
        pendingCandidates.add(batch[i]);
      }
      scheduleFlush();
    }
  }

  function scheduleFlush() {
    if (flushScheduled || !enabled || isScrollingNow || isFullscreenPaused()) return;
    flushScheduled = true;
    flushTimer = setTimeout(() => {
      flushTimer = null;
      if (typeof requestAnimationFrame === "function") {
        flushRafId = requestAnimationFrame(flushPendingCandidates);
      } else {
        flushPendingCandidates();
      }
    }, 140);
  }

  function queueCandidate(node) {
    if (!enabled || !node || node.nodeType !== 1) return;
    if (node.id === STYLE_ID) return;
    if (pendingCandidates.size < 160) {
      pendingCandidates.add(node);
    }
    scheduleFlush();
  }

  function isLikelyAdMutationTarget(el) {
    if (!el || el.nodeType !== 1) return false;
    const tag = el.tagName ? el.tagName.toUpperCase() : "";
    if (tag === "IFRAME" || tag === "INS" || tag === "AMP-STICKY-AD") return true;
    if (el.hasAttribute && el.hasAttribute("data-anchor-status")) return true;
    if (el.parentElement === document.body || el.parentElement === document.documentElement) return true;
    return AD_ATTR_RE.test(getAttrSignature(el));
  }

  function handleMutations(mutations) {
    if (!enabled || isFullscreenPaused()) return;
    for (let i = 0; i < mutations.length; i++) {
      const m = mutations[i];
      if (m.type === "childList" && m.addedNodes) {
        for (let j = 0; j < m.addedNodes.length; j++) {
          const n = m.addedNodes[j];
          if (n && n.nodeType === 1) {
            queueCandidate(n);
            if (n.shadowRoot) attachShadowRootGuard(n.shadowRoot);
          }
        }
      } else if (m.type === "attributes" && m.target && m.target.nodeType === 1) {
        // Re-enforce collapse if a hostile ad script tries to overwrite inline style/class
        if (m.target.getAttribute(HIDDEN_ATTR) === "1") {
          m.target.style.setProperty("display", "none", "important");
          m.target.style.setProperty("visibility", "hidden", "important");
          m.target.style.setProperty("background", "none", "important");
          m.target.style.setProperty("pointer-events", "none", "important");
        } else if (isLikelyAdMutationTarget(m.target)) {
          queueCandidate(m.target);
        }
      }
    }
  }

  function attachShadowRootGuard(shadowRoot) {
    if (!enabled || !shadowRoot || SHADOW_OBSERVED.has(shadowRoot)) return;
    SHADOW_OBSERVED.add(shadowRoot);
    injectStyleIntoRoot(shadowRoot);
    try {
      const obs = new MutationObserver(handleMutations);
      obs.observe(shadowRoot, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ["style", "class", "hidden", "data-anchor-status"]
      });
    } catch (_) {}
    scanRootTargeted(shadowRoot);
  }

  function startObserver() {
    if (rootObserver || !enabled) return;
    const target = document.documentElement;
    if (!target) return;
    try {
      rootObserver = new MutationObserver(handleMutations);
      rootObserver.observe(target, {
        childList: true,
        subtree: true,
        attributes: true,
        attributeFilter: ["style", "class", "hidden", "data-anchor-status"]
      });
    } catch (_) {}
  }

  function stopObserver() {
    if (rootObserver) {
      try { rootObserver.disconnect(); } catch (_) {}
      rootObserver = null;
    }
    pendingCandidates.clear();
  }

  // 1. Inject preemptive CSS immediately at document_start before any floating ad can paint.
  injectStyleIntoRoot(document);
  startObserver();

  // 2. Sync per-site ad-block config and shared domain/path lists from background.js.
  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
      browser.runtime.sendMessage({
        type: "get_adblock_config",
        pageUrl: location.href
      }).then((cfg) => {
        if (!cfg) return;
        if (cfg.enabled === false) {
          enabled = false;
          stopObserver();
          removePreemptiveStyles();
          return;
        }
        if (Array.isArray(cfg.adDomains) && cfg.adDomains.length > 0) {
          adDomains = cfg.adDomains;
        }
        if (Array.isArray(cfg.pathMarkers) && cfg.pathMarkers.length > 0) {
          pathMarkers = cfg.pathMarkers;
        }
        if (Array.isArray(cfg.rememberedAdDomains) && cfg.rememberedAdDomains.length > 0) {
          rememberedAdDomains = cfg.rememberedAdDomains.map((d) => canonicalHost(String(d)));
        }
        injectStyleIntoRoot(document);
        scanRootTargeted(document);
      }).catch(() => {});
    }
  } catch (_) {}

  const lifecycleTimers = new Set();
  function scheduleLifecycleTimer(fn, delayMs) {
    const id = setTimeout(() => {
      lifecycleTimers.delete(id);
      if (enabled && !isFullscreenPaused()) fn();
    }, delayMs);
    lifecycleTimers.add(id);
    return id;
  }

  function cleanupFloatingGuard() {
    stopObserver();
    lifecycleTimers.forEach((id) => clearTimeout(id));
    lifecycleTimers.clear();
    if (flushTimer !== null) {
      clearTimeout(flushTimer);
      flushTimer = null;
      flushScheduled = false;
    }
    if (scrollSettleTimer !== null) {
      clearTimeout(scrollSettleTimer);
      scrollSettleTimer = null;
    }
    if (flushRafId !== null && typeof cancelAnimationFrame === "function") {
      cancelAnimationFrame(flushRafId);
      flushRafId = null;
      flushScheduled = false;
    }
  }

  // 3. Respect host fullscreen state and live remembered ad domain updates.
  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((msg) => {
        if (!msg) return;
        if (msg.action === "fullscreen_state") {
          hostFullscreenActive = !!msg.active;
          if (!hostFullscreenActive && enabled) {
            scheduleLifecycleTimer(() => scanRootTargeted(document), 180);
          }
        } else if (msg.action === "update_remembered_ad_domains" && Array.isArray(msg.entries)) {
          const pageCanon = canonicalHost(location.hostname || "");
          const list = [];
          for (let i = 0; i < msg.entries.length; i++) {
            const e = String(msg.entries[i] || "");
            const sep = e.indexOf("|");
            if (sep <= 0 || sep >= e.length - 1) continue;
            const site = canonicalHost(e.slice(0, sep));
            const adH = canonicalHost(e.slice(sep + 1));
            if (pageCanon && (pageCanon === site || pageCanon.endsWith("." + site))) {
              list.push(adH);
            }
          }
          rememberedAdDomains = list;
          if (enabled && !isFullscreenPaused()) {
            scheduleLifecycleTimer(() => scanRootTargeted(document), 80);
          }
        }
      });
    }
  } catch (_) {}

  // 4. Bounded post-load sweeps catch timer-delayed and lazy-injected floating ads (no infinite polling).
  const runBoundedPostLoadSweeps = () => {
    if (!enabled) return;
    injectStyleIntoRoot(document);
    startObserver();
    if (!isFullscreenPaused()) scanRootTargeted(document);
    scheduleLifecycleTimer(() => scanRootTargeted(document), 600);
    scheduleLifecycleTimer(() => scanRootTargeted(document), 1800);
    scheduleLifecycleTimer(() => scanRootTargeted(document), 4200);
  };

  if (document.readyState === "loading") {
    document.addEventListener("DOMContentLoaded", runBoundedPostLoadSweeps, { once: true });
  } else {
    runBoundedPostLoadSweeps();
  }
  window.addEventListener("load", () => {
    if (enabled && !isFullscreenPaused()) scanRootTargeted(document);
  }, { once: true });

  // 5. Passive post-scroll settle sweep catches scroll-triggered sticky/slide-in ads without scrolling jank.
  let lastScrollFullScanAt = 0;
  window.addEventListener("scroll", () => {
    if (!enabled || hostFullscreenActive) return;
    isScrollingNow = true;
    if (flushTimer !== null) {
      clearTimeout(flushTimer);
      flushTimer = null;
      flushScheduled = false;
    }
    if (flushRafId !== null && typeof cancelAnimationFrame === "function") {
      cancelAnimationFrame(flushRafId);
      flushRafId = null;
      flushScheduled = false;
    }
    if (scrollSettleTimer) clearTimeout(scrollSettleTimer);
    scrollSettleTimer = setTimeout(() => {
      scrollSettleTimer = null;
      isScrollingNow = false;
      if (pendingCandidates.size > 0) {
        scheduleFlush();
      } else if (Date.now() - lastScrollFullScanAt >= 2000) {
        lastScrollFullScanAt = Date.now();
        scanRootTargeted(document);
      }
    }, 320);
  }, { passive: true });

  window.addEventListener("pagehide", cleanupFloatingGuard, { passive: true });
  window.addEventListener("beforeunload", cleanupFloatingGuard, { passive: true });
})();
