// Built-in background script for LumaBrowser privacy settings, network-level ad blocking,
// media passthrough protection, and tap/video/scroll bridging.
// Uses the shared PopupBlockerPolicy lists pushed from Kotlin.
// Runs in isolated extension context; never exposed to web pages.

const DEFAULT_AD_DOMAINS = [
  "doubleclick.net", "doubleclick.com", "googlesyndication.com", "googleadservices.com",
  "googletagservices.com", "googleads.com", "googleadapis.com", "2mdn.net", "adservice.google.com",
  "ads.youtube.com", "ad.youtube.com",
  "pagead2.googlesyndication.com", "tpc.googlesyndication.com", "googleads.g.doubleclick.net",
  "static.doubleclick.net", "stats.g.doubleclick.net", "pagead.l.doubleclick.net",
  "cm.g.doubleclick.net", "googleads4.g.doubleclick.net", "ade.googlesyndication.com",
  "amazon-adsystem.com", "media.net", "adsrvr.org", "adform.net", "criteo.com", "criteo.net",
  "innovid.com", "sizmek.com", "extremereach.com", "flashtalking.com", "c3metrics.com",
  "exactag.com", "weborama.com", "nielsen.com", "comscore.com", "kantar.com", "dynata.com",
  "doubleverify.com", "integralads.com", "moatads.com", "adsafeprotected.com",
  "gumgum.com", "seedtag.com", "kargo.com", "primis.tech", "anyclip.com", "ex.co", "vdo.ai",
  "brid.tv", "vi.ai", "carambo.la", "ezojs.com", "ezoic.net", "ezodn.com", "mediavine.com",
  "adthrive.com", "raptive.com", "pub.network", "snigelweb.com", "intergient.com", "setupad.com",
  "clickio.com", "adpushup.com", "publift.com", "nitropay.com", "yieldlove.com", "33across.com",
  "sovrn.com", "lijit.com", "a-mo.net", "vibrantmedia.com", "adnxs.com", "pubmatic.com",
  "rubiconproject.com", "openx.net", "casalemedia.com", "smartadserver.com", "yieldmo.com",
  "sharethrough.com", "triplelift.com", "teads.tv", "undertone.com", "infolinks.com",
  "popads.net", "popcash.net", "popunder.net", "propellerads.com", "propellerads.net",
  "propellerclick.com", "monetag.com", "exoclick.com", "exosrv.com", "realsrv.com",
  "juicyads.com", "adsterra.com", "adsterratools.com", "highcpmrevenuegate.com",
  "highrevenuegate.com", "effectivegatecpm.com", "effectivegatetocontent.com",
  "profitablegatecpm.com", "profitablegatetocontent.com", "highcpmrevenuenetwork.com",
  "topcreativeformat.com", "highperformanceformat.com", "profitableratecpm.com",
  "highcpmgate.com", "clickadu.com", "clickadilla.com", "clickaine.com",
  "hilltopads.net", "hilltopads.com", "hilltopads.org", "adcash.com", "acscdn.com",
  "admaven.com", "ad-maven.com", "pushground.com", "richpush.co", "richads.com",
  "galaksion.com", "evadav.com", "pushame.com", "dolohen.com", "inpagepush.com",
  "in-page-push.com", "inpagepush.net", "push-sdk.com", "pushsdk.com", "pushimg.com",
  "alwingulla.com", "al5sm.com", "thubanoa.com", "upskittyan.com", "gloaphoo.net",
  "iclickcdn.com", "groleegni.net", "phengung.net", "pemsrv.com", "trwl1.com",
  "tsyndicate.com", "magsrv.com", "adxadserv.com", "adsco.re", "pushance.com",
  "notix.io", "propu.sh", "fpyf8.com", "pushnami.com", "webpushs.com", "pushwelcome.com",
  "pushub.net", "pushhouse.net", "push.house", "rollerads.com", "mybid.io", "kadam.net",
  "dao.ad", "daopush.com", "froggyads.com", "mondiad.com", "exdynsrv.com", "tzegilo.com",
  "glizauvo.net", "stoampaliy.net", "grookilteepsou.net", "vemtoutcheeg.com", "mgid.com",
  "taboola.com", "outbrain.com", "revcontent.com", "adskeeper.com", "adskeeper.co.uk",
  "1xbet.com", "1win.pro", "1win.xyz", "melbet.com", "mostbet.com", "betwinner.com",
  "linebet.com", "pin-up.bet", "pin-up.casino", "parimatch.com", "glorycasino.com",
  "jeetbuzz.com", "baji999.live", "mcwcasino.com", "babu88.com", "krikya.com",
  "nagad88.com", "crickex.com", "marvelbet.com",
  "adroll.com", "bidswitch.net", "indexww.com", "contextweb.com", "turn.com",
  "rlcdn.com", "quantserve.com", "revjet.com", "outbrainimg.com", "taboolasyndication.com",
  "adblade.com", "adcolony.com", "unityads.unity3d.com", "vungle.com", "applovin.com",
  "chartboost.com", "inmobi.com", "smaato.net", "mobfox.com", "tapjoy.com",
  "mopub.com", "admob.com", "ads.yahoo.com", "adtech.de", "adtechus.com",
  "advertising.com", "zemanta.com", "dianomi.com", "nativo.com", "plista.com",
  "ligatus.com", "adtrue.com", "yllix.com", "bidvertiser.com", "a-ads.com",
  "coinzilla.com", "bitmedia.io", "trafficstars.com", "trafficfactory.biz",
  "adspyglass.com", "plugrush.com", "ero-advertising.com", "dtscout.com",
  "onclickalgo.com", "onclasrv.com", "acint.net", "ad-delivery.net",
  "clksite.com", "clkrev.com", "go2cloud.org", "offerimage.com",
  "ad-maven.net", "profitabledisplaynetwork.com", "highperformancecpmgate.com",
  "highrevenuecpmnetwork.com", "cpmstar.com", "exoclick.net", "tsyndicate.net",
  "popmyads.com", "popunderzone.com", "clickunder.net", "onclkds.net",
  "mbid.io", "adsterra.net", "undertone.net", "teads.com", "outbrain.org", "mgid.io",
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
  "rmhfrtnd.com", "mnaspm.com", "bngpt.com", "bidgear.com",
  "agl002.online", "spix.agl002.online", "v-c.spix.agl002.online",
  "fygonotabozyju.com", "cdn.fygonotabozyju.com",
  "xhspot.com", "xhping.com", "xhad.com", "ts-srv.com", "tsvideo.com", "tsimages.com",
  "trafficstars.net", "xhamsterlive.com", "xhamsterlive.org", "xhamsterlive.net"
];

const DEFAULT_PATH_MARKERS = [
  "/afu.php", "/popunder", "/pop-under", "/pop_under", "/clickunder", "/click-under", "/click_under",
  "/adclick", "/ad_redirect", "/offer/redirect", "/fake-player", "/fake_player", "/fakeplay",
  "/play-now-ad", "/download-now-ad", "/download-ad", "/dl-ad",
  "/inpage-push", "/inpage_push", "/inpage.js", "/ipp.js", "/push-ad", "/push_ad",
  "/social-bar", "/socialbar", "/anchor-ad", "/sticky-ad", "/floating-ad",
  "/corner-ad", "/slider-ad", "/vignette-ad", "/interstitial-ad", "/interstitial_ad",
  "/banner-ad", "/banner_ad", "/ad-banner", "/ad_banner", "/ad-overlay", "/ad_overlay",
  "/ad-slot", "/ad_slot", "/pause-ad", "/pause_ad", "/video-ad", "/video_ad",
  "/sw-check-permissions", "/ntfc.php", "/pfe/current/", "/invoke.js",
  "/popunder.js", "/pop.js", "/adframe", "/pagead/js/adsbygoogle",
  "/pagead/managed/js/adsense", "/tag/js/gpt.js", "/gpt/pubads_impl", "/apstag.js",
  "/adult-ad", "/adult_ad", "/cam-ad", "/cam_ad", "/casino-ad", "/casino_ad",
  "/betting-ad", "/bet-ad", "/slot-ad", "/gambling-ad", "/18plus",
  "/pop-ad", "/pop_ad", "/popunder/", "/clickunder/",
  "/do2/click", "/do1/click", "/do3/click", "/belowvid", "/bck-belowvid",
  "/html-load", "/loader.min.js", "/vast.xml", "/vmap.xml", "/preroll", "/midroll",
  "googleadservices.com/pagead", "/pagead/", "/api/stats/ads",
  "/youtubei/v1/player/ad_break", "/ptracking", "/pcs/activeview", "/get_midroll_info"
];

const DEFAULT_QUERY_KEYS = [
  "zoneid", "popunder", "clickunder", "ad_domain",
  "creative_id", "campaign_id", "bannerid", "pubid", "subid", "realdomain"
];

const ROTATING_PXL_HOST_RE = /^pxl(?:-[a-z0-9]{1,8})+\.[a-z0-9-]+\.[a-z]{2,}$/i;
const HOT_INDIA_HOST_RE = /(?:^|\.)hot-india\.[a-z]{2,}$/i;
const FAPHOUSE_HOST_RE = /(?:^|\.)faphouse[0-9a-z-]*\.[a-z]{2,}$/i;
const HTML_LOAD_HOST_RE = /(?:^|\.)(?:[0-9a-z-]+\.)*html-load\.[a-z]{2,}$/i;
const DMSIK_HOST_RE = /(?:^|\.)dmsik\.[a-z]{2,}$/i;
const AGL_AD_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*agl\d{2,4}\.(?:online|site|xyz|top|click|fun|live|shop|info|icu|pro)$/i;
const FYGONOTABOZYJU_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*fygonotabozyju\.[a-z]{2,}$/i;
const XHAMSTER_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*(?:xhamster[0-9a-z-]*|xhopen[0-9a-z-]*)\.[a-z]{2,}$/i;
const XHAMSTER_CDN_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*xhcdn\.[a-z]{2,}$/i;
const XHAMSTER_AD_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*(?:xhspot|xhping|xhad|ts-srv|tsvideo|tsimages|xhamsterlive|trafficstars)\.[a-z]{2,}$/i;
const XHAMSTER_AD_PATH_RE = /(\/a\/advert|\/adverts\/|\/api\/front\/ads|\/x-ads|\/x-spot|\/spots\/|\/ts_popunder|\/vast(?:\.xml|\.php|\/|$)|\/vmap(?:\.xml|\/|$)|\/preroll|\/midroll|\/popunder|\/clickunder|[?&](?:vast|vmap|ad_tag|ts_popunder)=)/i;
const GO_SAFE_FIRST_PARTY_RE = /(?:^|\.)(?:google|youtube|microsoft|github|gitlab|apple|mozilla|cloudflare|amazon|paypal|stripe)\.[a-z]{2,}$/i;
const GO_TRACKER_QUERY_RE = /(?:^|[?&])(?:userid|memberid|utm_source|utm_medium|utm_campaign|click_?id|subid|zoneid|aff_?id|creative_?id|campaign_?id)=/i;
const ROTATING_CLICK_PATH_RE = /\/(?:do\d*|clk\d*|trk\d*|redir\d*)\/click(?:\?|\/|$)|\/click\?(?:[^#]*&)?c=[a-z0-9_%-]{6,}/i;
const BELOWVID_ATTR_QUERY_RE = /(?:^|[?&])(?:campaign=belowvid(?:eo)?|source=bck-belowvid|realdomain=(?:creative\.)?[^&]*(?:hot-india|exoclick|juicyads|trafficjunky|adsterra|monetag|propeller|popads|popcash|stripchat|chaturbate|bongacams|lelylakybyhawu|faphouse|dmsik|html-load)[^&]*|target=(?:www\.|go\.|creative\.)?(?:hot-india|lelylakybyhawu|chaturbate|stripchat|bongacams|faphouse[0-9a-z-]*|dmsik)\.[a-z]{2,}[^&]*)(?:&|$)/i;

const DEFAULT_VIDEO_AD_DOMAINS = [
  "imasdk.googleapis.com", "imasdk.google.com", "pubads.g.doubleclick.net",
  "pubads.doubleclick.net", "securepubads.g.doubleclick.net",
  "video-ad-stats.googlesyndication.com", "ad.doubleclick.net", "s0.2mdn.net",
  "fwmrm.net", "v.fwmrm.net", "freewheel.tv", "springserve.com", "vid.springserve.com",
  "spotxchange.com", "spotx.tv", "innovid.com", "flashtalking.com", "tremorhub.com",
  "tremorvideo.com", "telaria.com", "stickyadstv.com", "ads.stickyadstv.com",
  "connatix.com", "aniview.com", "vidazoo.com", "vidoomy.com", "lkqd.net", "adap.tv",
  "yumenetworks.com", "brightroll.com", "btrll.com", "vast.exoclick.com", "v.exoclick.com",
  "ads.exosrv.com", "syndication.exosrv.com", "syndication.exoclick.com",
  "syndication.realsrv.com", "a.realsrv.com", "a.exdynsrv.com", "syndication.exdynsrv.com",
  "adserver.juicyads.com", "ads.trafficjunky.net", "s.adtng.com", "a.adtng.com", "pt.adtng.com",
  "a.magsrv.com", "s.magsrv.com", "s.pemsrv.com",
  "a.tsyndicate.com", "s.tsyndicate.com", "ads.tsyndicate.com", "vast.tsyndicate.com",
  "cdn.html-load.com", "go.dmsik.com", "faphouse4.com",
  "agl002.online", "spix.agl002.online", "v-c.spix.agl002.online",
  "fygonotabozyju.com", "cdn.fygonotabozyju.com",
  "ads.youtube.com", "ad.youtube.com", "doubleclick.com", "googletagservices.com",
  "googleads.com", "googleadapis.com", "2mdn.net", "sizmek.com", "extremereach.com",
  "c3metrics.com", "exactag.com", "weborama.com", "nielsen.com", "comscore.com",
  "kantar.com", "dynata.com", "doubleverify.com", "integralads.com", "moatads.com",
  "adsafeprotected.com",
  "ad.vdo.ai", "hbopenbid.pubmatic.com",
  "prebid.adnxs.com", "fastlane.rubiconproject.com",
  "xhspot.com", "xhping.com", "xhad.com", "ts-srv.com", "trafficstars.com", "trafficstars.net"
];

const YOUTUBE_ROOTS = ["youtube.com", "youtu.be", "youtube-nocookie.com", "googlevideo.com", "ytimg.com"];
const YOUTUBE_AD_HOST_RE = /(?:^|\.)(?:ads|ad)\.youtube\.com$/i;
const YOUTUBE_AD_PATH_RE = /(\/pagead\/|\/api\/stats\/ads|\/api\/stats\/atr|\/ad_data_204|\/youtubei\/v1\/player\/ad_break|\/youtubei\/v1\/ad_|\/adunit|\/ptracking|\/pcs\/activeview|\/get_midroll_info|[?&](?:adformat|oad|ad_type|ad_break)=)/i;
const YOUTUBE_SHORTS_CONTENT_PATH_RE = /^\/(?:shorts(?:\/|$)|youtubei\/v1\/reel\/|youtubei\/v1\/comment\/)/i;
const YOUTUBE_MUSIC_PLAYER_API_RE = /^(?:\/youtubei\/v1\/(?:next|browse|player|guide|get_queue|updated_metadata|feedback)(?:$|[/?#])|\/youtubei\/v1\/(?:music|comment|like|playlist|account)\/)/i;
const GOOGLE_ALLOWLIST = new Set(["www.google.com", "accounts.google.com", "www.gstatic.com"]);
const PROTECTED_AUTH_PAY_CAPTCHA_DOMAINS = new Set([
  "accounts.google.com", "myaccount.google.com", "login.microsoftonline.com", "login.live.com",
  "appleid.apple.com", "github.com", "gitlab.com", "auth0.com", "okta.com",
  "paypal.com", "stripe.com", "checkout.stripe.com", "js.stripe.com", "pay.google.com",
  "pay.apple.com", "razorpay.com", "api.razorpay.com", "braintreegateway.com", "adyen.com",
  "checkout.com", "checkout.shopify.com", "squareup.com", "square.site", "mollie.com",
  "paddle.com", "lemonsqueezy.com", "fastspring.com", "klarna.com", "affirm.com",
  "sslcommerz.com", "bkash.com", "nagad.com.bd", "bka.sh",
  "challenges.cloudflare.com", "hcaptcha.com", "js.hcaptcha.com", "newassets.hcaptcha.com",
  "recaptcha.net", "www.recaptcha.net", "ssl.gstatic.com", "fonts.gstatic.com",
  "arkoselabs.com", "funcaptcha.com"
]);
// Legally required cookie/privacy consent platforms must never be blocked at network level.
const CONSENT_CMP_DOMAINS = new Set([
  "fundingchoicesmessages.google.com", "cookielaw.org", "onetrust.com", "cookiebot.com",
  "didomi.io", "privacy-center.org", "consensu.org", "trustarc.com", "usercentrics.eu",
  "privacy-mgmt.com", "cmp.osano.com", "consentmanager.net"
]);

// Media manifests, streaming segments, subtitles, and range-fetches must NEVER be blocked or stalled.
const MEDIA_EXT_RE = /\.(m3u8|mpd|ts|m4s|m4a|m4v|mp4|webm|mkv|aac|mp3|ogg|opus|vtt|srt|fmp4|cmfv|cmfa)(\?|#|$)/i;
const MEDIA_PATH_RE = /(\/videoplayback\b|\/hls\/|\/dash\/|\/manifest|\/chunklist|\/seg[-_]?\d|\/segment[-_/]|\/chunk[-_/])/i;
const MEDIA_RANGE_QUERY_RE = /(?:^|[?&])(range|bytestart|byteend)=/i;

// Real downloadable files on non-ad hosts must never be blocked.
const DOWNLOAD_FILE_EXT_RE = /\.(apk|apks|xapk|zip|rar|7z|tar|gz|tgz|bz2|xz|pdf|epub|doc|docx|xls|xlsx|ppt|pptx|csv|iso|img|dmg|exe|msi|deb|rpm)(\?|#|$)/i;

// Video ad tag patterns (IMA SDK, VAST/VMAP/VPAID, preroll/midroll/pause-ad).
let backgroundPlayEnabled = true;
let crossfadeEnabled = true;
let crossfadeSeconds = 5;
let ytmNativeMiniActive = false;
const standaloneAppHosts = new Set();
const VIDEO_AD_TAG_RE = /(\/(?:ima3\.js|vast(?:\.xml|\.php|\/|_tag|$)|vmap(?:\.xml|\/|$)|vpaid|preroll|midroll|postroll|pause[-_]?ad|adtag|gampad\/ads|get_midroll_info)|[?&](?:vast|vmap|ad_tag|adtag|correlator|gdfp_req)=)/i;

let adDomainSet = new Set(DEFAULT_AD_DOMAINS);
let videoAdDomainSet = new Set(DEFAULT_VIDEO_AD_DOMAINS);
let pathMarkers = DEFAULT_PATH_MARKERS.slice();
let queryKeys = DEFAULT_QUERY_KEYS.slice();
let adBlockGlobalEnabled = true;
let disabledSiteHosts = new Set();
let rememberedAdDomainsBySite = new Map();
let darkModeEnabled = true;
let forceDarkDisabledHosts = new Set();
let learnedDarkFallbackHosts = new Set();
let siteDarkModes = {};
let dynamicDarkBootScript = null;
let bootScriptSeq = 0;
let nativePort = null;
const recentHeaderPostByHost = new Map();
let filterDomainSet = new Set();
let filterExceptionDomainSet = new Set();
let cosmeticGlobalSelectors = [];
let cosmeticByHost = {};
let scriptletByHost = {};

function syncDynamicDarkBootHint() {
  try {
    if (!browser.contentScripts || !browser.contentScripts.register) return;
    const mySeq = ++bootScriptSeq;
    const prev = dynamicDarkBootScript;
    dynamicDarkBootScript = null;
    if (prev && typeof prev.unregister === "function") {
      try { prev.unregister(); } catch (_) {}
    }
    if (!darkModeEnabled) return;
    browser.contentScripts.register({
      matches: ["http://*/*", "https://*/*"],
      allFrames: true,
      runAt: "document_start",
      js: [{
        code: "window.__lumaFirstPaintDarkHint = true;"
      }]
    }).then((reg) => {
      if (mySeq !== bootScriptSeq || !darkModeEnabled) {
        try { reg.unregister(); } catch (_) {}
        return;
      }
      dynamicDarkBootScript = reg;
    }).catch(() => {});
  } catch (_) {}
}

function extractHost(url) {
  try {
    if (!url || typeof url !== "string") return "";
    return new URL(url).hostname.toLowerCase().replace(/\.$/, "");
  } catch (_) {
    return "";
  }
}

function canonicalHost(host) {
  if (!host) return "";
  return host.toLowerCase().replace(/^(www\.|m\.)/, "");
}

const TWO_LABEL_PUBLIC_SUFFIXES = new Set([
  "co.uk", "org.uk", "gov.uk", "ac.uk",
  "com.bd", "org.bd", "net.bd", "gov.bd", "edu.bd",
  "com.au", "net.au", "org.au", "co.in", "co.jp", "co.nz",
  "com.br", "com.tr", "com.sg", "com.my", "com.pk"
]);

function registrableSiteKey(host) {
  if (!host) return "";
  const labels = host.toLowerCase().replace(/\.$/, "").split(".").filter(Boolean);
  if (labels.length <= 2) return labels.join(".");
  const lastTwo = labels[labels.length - 2] + "." + labels[labels.length - 1];
  if (TWO_LABEL_PUBLIC_SUFFIXES.has(lastTwo) && labels.length >= 3) {
    return labels[labels.length - 3] + "." + lastTwo;
  }
  return lastTwo;
}

function isSameSiteOrFirstParty(pageHost, reqHost) {
  if (!pageHost || !reqHost) return false;
  if (canonicalHost(pageHost) === canonicalHost(reqHost)) return true;
  const pageSite = registrableSiteKey(pageHost);
  const reqSite = registrableSiteKey(reqHost);
  return !!pageSite && pageSite === reqSite;
}

function isCspReportEndpoint(urlLower) {
  return urlLower.indexOf("/csp-report") !== -1 ||
    urlLower.indexOf("/csp_report") !== -1 ||
    urlLower.indexOf("/report-uri") !== -1 ||
    urlLower.indexOf("/report-to") !== -1 ||
    urlLower.indexOf("csp-endpoint") !== -1;
}

function hostMatchesSet(host, domainSet) {
  if (!host) return false;
  if (domainSet.has(host)) return true;
  let idx = host.indexOf(".");
  while (idx !== -1) {
    const suffix = host.slice(idx + 1);
    if (domainSet.has(suffix)) return true;
    idx = host.indexOf(".", idx + 1);
  }
  return false;
}

function isYoutubeAdHost(host) {
  return !!host && YOUTUBE_AD_HOST_RE.test(host);
}

function isYoutubeHost(host) {
  if (!host || isYoutubeAdHost(host)) return false;
  for (let i = 0; i < YOUTUBE_ROOTS.length; i++) {
    const r = YOUTUBE_ROOTS[i];
    if (host === r || host.endsWith("." + r)) return true;
  }
  return false;
}

function isMediaOrManifestRequest(details, reqHost) {
  if (!details || !details.url) return false;
  if (reqHost && (reqHost === "googlevideo.com" || reqHost.endsWith(".googlevideo.com"))) {
    return true;
  }
  // If request explicitly targets a known video-ad network, do NOT treat as protected media.
  if (reqHost && hostMatchesSet(reqHost, videoAdDomainSet)) {
    return false;
  }
  if (details.type === "media") return true;
  const url = details.url;
  if (MEDIA_EXT_RE.test(url)) return true;
  if (MEDIA_PATH_RE.test(url)) return true;
  if (MEDIA_RANGE_QUERY_RE.test(url)) return true;
  return false;
}

function isRealDownloadFileRequest(details, reqHost) {
  if (!details || !details.url) return false;
  if (reqHost && (hostMatchesSet(reqHost, adDomainSet) || hostMatchesSet(reqHost, videoAdDomainSet))) {
    return false;
  }
  return DOWNLOAD_FILE_EXT_RE.test(details.url);
}

function isAdBlockDisabledForPage(pageHost) {
  if (!adBlockGlobalEnabled) return true;
  if (!pageHost) return false;
  if (GOOGLE_ALLOWLIST.has(pageHost)) return true;
  const canon = canonicalHost(pageHost);
  if (disabledSiteHosts.has(canon) || disabledSiteHosts.has(pageHost)) return true;
  let idx = canon.indexOf(".");
  while (idx !== -1) {
    const suffix = canon.slice(idx + 1);
    if (disabledSiteHosts.has(suffix)) return true;
    idx = canon.indexOf(".", idx + 1);
  }
  return false;
}

function isBlockedVideoAdRequest(url, host) {
  if (!host || GOOGLE_ALLOWLIST.has(host)) return false;
  if (isYoutubeAdHost(host) || hostMatchesSet(host, videoAdDomainSet)) return true;
  if (VIDEO_AD_TAG_RE.test(url) || YOUTUBE_AD_PATH_RE.test(url)) return true;
  return false;
}

let rememberedAdDomainSetsBySite = new Map();
let lastCosmeticBroadcastSig = "";
let darkConfigVersion = 0;
let lastDarkVersionByTab = new Map();

function isBlockedAdRequestUrl(url, preHost, preLower) {
  const host = preHost !== undefined ? preHost : extractHost(url);
  if (!host) return false;
  if (
    GOOGLE_ALLOWLIST.has(host) ||
    hostMatchesSet(host, CONSENT_CMP_DOMAINS) ||
    hostMatchesSet(host, PROTECTED_AUTH_PAY_CAPTCHA_DOMAINS)
  ) {
    return false;
  }
  if (hostMatchesSet(host, filterExceptionDomainSet)) return false;
  if (isYoutubeAdHost(host) || host.startsWith("adservice.google.")) return true;
  if (hostMatchesSet(host, adDomainSet) || hostMatchesSet(host, filterDomainSet)) return true;
  if (HOT_INDIA_HOST_RE.test(host) || ROTATING_PXL_HOST_RE.test(host) || FAPHOUSE_HOST_RE.test(host) || HTML_LOAD_HOST_RE.test(host) || DMSIK_HOST_RE.test(host) || AGL_AD_HOST_RE.test(host) || FYGONOTABOZYJU_HOST_RE.test(host)) return true;
  if (isBlockedVideoAdRequest(url, host)) return true;
  if (isYoutubeHost(host)) return false;

  const lower = preLower !== undefined ? preLower : url.toLowerCase();
  if (ROTATING_CLICK_PATH_RE.test(lower)) return true;
  for (let i = 0; i < pathMarkers.length; i++) {
    if (lower.indexOf(pathMarkers[i]) !== -1) return true;
  }
  const qIdx = lower.indexOf("?");
  if (qIdx !== -1) {
    const query = lower.slice(qIdx + 1);
    if (host.startsWith("go.") && !GO_SAFE_FIRST_PARTY_RE.test(host) && GO_TRACKER_QUERY_RE.test(query)) {
      return true;
    }
    if (BELOWVID_ATTR_QUERY_RE.test(query)) return true;
    if (query.indexOf("belowvid") !== -1 && (query.indexOf("realdomain=") !== -1 || query.indexOf("source=bck-") !== -1 || query.indexOf("target=") !== -1)) {
      return true;
    }
    let matches = 0;
    for (let i = 0; i < queryKeys.length; i++) {
      if (query.indexOf(queryKeys[i] + "=") !== -1) {
        matches++;
        if (matches >= 2) return true;
      }
    }
  }
  return false;
}

function getRememberedAdDomainSetForSite(pageHost) {
  if (!pageHost || rememberedAdDomainsBySite.size === 0) return null;
  const canon = canonicalHost(pageHost);
  const cached = rememberedAdDomainSetsBySite.get(canon);
  if (cached) return cached;
  const collected = new Set();
  const direct = rememberedAdDomainsBySite.get(canon);
  if (direct) direct.forEach((d) => collected.add(d));
  let idx = canon.indexOf(".");
  while (idx !== -1) {
    const suffix = canon.slice(idx + 1);
    const parentSet = rememberedAdDomainsBySite.get(suffix);
    if (parentSet) parentSet.forEach((d) => collected.add(d));
    idx = canon.indexOf(".", idx + 1);
  }
  if (rememberedAdDomainSetsBySite.size > 128) {
    rememberedAdDomainSetsBySite.clear();
  }
  rememberedAdDomainSetsBySite.set(canon, collected);
  return collected;
}

function getRememberedAdDomainsForSite(pageHost) {
  const set = getRememberedAdDomainSetForSite(pageHost);
  return set && set.size > 0 ? Array.from(set) : [];
}

function isRememberedAdHostForSite(pageHost, reqHost) {
  if (!pageHost || !reqHost || rememberedAdDomainsBySite.size === 0) return false;
  const rememberedSet = getRememberedAdDomainSetForSite(pageHost);
  if (!rememberedSet || rememberedSet.size === 0) return false;
  return hostMatchesSet(canonicalHost(reqHost), rememberedSet) || hostMatchesSet(reqHost, rememberedSet);
}

function applyPrivacyConfig(msg) {
  try {
    if (typeof msg.webRtcEnabled === "boolean" && browser.privacy && browser.privacy.network) {
      if (browser.privacy.network.peerConnectionEnabled) {
        browser.privacy.network.peerConnectionEnabled.set({ value: msg.webRtcEnabled });
      }
      if (browser.privacy.network.webRTCIPHandlingPolicy) {
        browser.privacy.network.webRTCIPHandlingPolicy.set({
          value: msg.webRtcEnabled ? "default_public_interface_only" : "disable_non_proxied_udp"
        });
      }
    }
    if (browser.privacy && browser.privacy.websites && browser.privacy.websites.referrersEnabled) {
      browser.privacy.websites.referrersEnabled.set({ value: true });
    }
    if (typeof msg.adBlockEnabled === "boolean") {
      adBlockGlobalEnabled = msg.adBlockEnabled;
    }
    if (Array.isArray(msg.adDomains) && msg.adDomains.length > 0) {
      adDomainSet = new Set(DEFAULT_AD_DOMAINS.concat(msg.adDomains.map((d) => String(d).toLowerCase())));
    }
    if (Array.isArray(msg.videoAdDomains) && msg.videoAdDomains.length > 0) {
      videoAdDomainSet = new Set(DEFAULT_VIDEO_AD_DOMAINS.concat(msg.videoAdDomains.map((d) => String(d).toLowerCase())));
    }
    if (Array.isArray(msg.pathMarkers) && msg.pathMarkers.length > 0) {
      pathMarkers = Array.from(new Set(DEFAULT_PATH_MARKERS.concat(msg.pathMarkers.map((m) => String(m).toLowerCase()))));
    }
    if (Array.isArray(msg.queryKeys) && msg.queryKeys.length > 0) {
      queryKeys = msg.queryKeys.map((k) => String(k).toLowerCase());
    }
    if (Array.isArray(msg.disabledAdHosts)) {
      disabledSiteHosts = new Set(msg.disabledAdHosts.map((h) => canonicalHost(String(h))));
    }
    if (Array.isArray(msg.filterDomains)) {
      filterDomainSet = new Set(msg.filterDomains.map((d) => String(d).toLowerCase()).filter(Boolean));
    }
    if (Array.isArray(msg.filterExceptionDomains)) {
      filterExceptionDomainSet = new Set(msg.filterExceptionDomains.map((d) => String(d).toLowerCase()).filter(Boolean));
    }
    if (Array.isArray(msg.cosmeticGlobalSelectors)) {
      cosmeticGlobalSelectors = msg.cosmeticGlobalSelectors.filter((s) => typeof s === "string" && s.length > 0 && s.length <= 180);
    }
    if (msg.cosmeticByHost && typeof msg.cosmeticByHost === "object") {
      cosmeticByHost = msg.cosmeticByHost;
    }
    if (msg.scriptletByHost && typeof msg.scriptletByHost === "object") {
      scriptletByHost = msg.scriptletByHost;
    }
    if (Array.isArray(msg.cosmeticGlobalSelectors) || msg.cosmeticByHost || msg.scriptletByHost) {
      const sig = String(cosmeticGlobalSelectors.length) + ":" +
        String(Object.keys(cosmeticByHost).length) + ":" +
        String(Object.keys(scriptletByHost).length) + ":" +
        (cosmeticGlobalSelectors[0] || "") + ":" +
        (cosmeticGlobalSelectors[cosmeticGlobalSelectors.length - 1] || "");
      if (sig !== lastCosmeticBroadcastSig) {
        lastCosmeticBroadcastSig = sig;
        sendToAllTabs({
          action: "apply_cosmetic_rules",
          cosmeticGlobalSelectors: cosmeticGlobalSelectors,
          cosmeticByHost: cosmeticByHost,
          scriptletByHost: scriptletByHost
        });
      }
    }
    if (Array.isArray(msg.rememberedAdDomainsBySite)) {
      const nextMap = new Map();
      for (let i = 0; i < msg.rememberedAdDomainsBySite.length; i++) {
        const entry = String(msg.rememberedAdDomainsBySite[i] || "");
        const sep = entry.indexOf("|");
        if (sep <= 0 || sep >= entry.length - 1) continue;
        const site = canonicalHost(entry.slice(0, sep));
        const adHost = canonicalHost(entry.slice(sep + 1));
        if (!site || !adHost || site === adHost) continue;
        if (GOOGLE_ALLOWLIST.has(adHost) || isYoutubeHost(adHost) || hostMatchesSet(adHost, CONSENT_CMP_DOMAINS)) continue;
        let set = nextMap.get(site);
        if (!set) {
          set = new Set();
          nextMap.set(site, set);
        }
        set.add(adHost);
      }
      rememberedAdDomainsBySite = nextMap;
      rememberedAdDomainSetsBySite.clear();
      sendToAllTabs({
        action: "update_remembered_ad_domains",
        entries: msg.rememberedAdDomainsBySite
      });
    }
    const darkChanged =
      (typeof msg.darkModeEnabled === "boolean" && msg.darkModeEnabled !== darkModeEnabled) ||
      Array.isArray(msg.forceDarkDisabledHosts) ||
      Array.isArray(msg.learnedDarkFallbackHosts) ||
      (msg.siteDarkModes && typeof msg.siteDarkModes === "object");
    if (darkChanged) {
      darkConfigVersion++;
      lastDarkVersionByTab.clear();
    }
    if (typeof msg.darkModeEnabled === "boolean") {
      darkModeEnabled = msg.darkModeEnabled;
    }
    if (Array.isArray(msg.forceDarkDisabledHosts)) {
      forceDarkDisabledHosts = new Set(msg.forceDarkDisabledHosts.map((h) => canonicalHost(String(h))));
    }
    if (Array.isArray(msg.learnedDarkFallbackHosts)) {
      learnedDarkFallbackHosts = new Set(msg.learnedDarkFallbackHosts.map((h) => canonicalHost(String(h))).filter(Boolean));
    }
    if (msg.siteDarkModes && typeof msg.siteDarkModes === "object") {
      const nextModes = {};
      Object.keys(msg.siteDarkModes).forEach((k) => {
        const clean = canonicalHost(String(k));
        const v = String(msg.siteDarkModes[k] || "").toLowerCase();
        // Legacy "forced" migrates safely to "auto" (omitted).
        if (clean && (v === "native" || v === "amoled" || v === "smart" || v === "off" || v === "original")) {
          nextModes[clean] = (v === "smart") ? "amoled" : (v === "original" ? "off" : v);
        }
      });
      siteDarkModes = nextModes;
    }
    if (darkChanged) {
      syncDynamicDarkBootHint();
      sendToAllTabs({
        action: "apply_dark_mode",
        darkEnabled: darkModeEnabled,
        disabledHosts: Array.from(forceDarkDisabledHosts),
        learnedFallbackHosts: Array.from(learnedDarkFallbackHosts),
        siteDarkModes: siteDarkModes
      });
    }
    const mediaChanged =
      (typeof msg.backgroundPlayEnabled === "boolean" && msg.backgroundPlayEnabled !== backgroundPlayEnabled) ||
      (typeof msg.crossfadeEnabled === "boolean" && msg.crossfadeEnabled !== crossfadeEnabled) ||
      (typeof msg.crossfadeSeconds === "number" && msg.crossfadeSeconds !== crossfadeSeconds);
    if (typeof msg.backgroundPlayEnabled === "boolean") {
      backgroundPlayEnabled = msg.backgroundPlayEnabled;
    }
    if (typeof msg.crossfadeEnabled === "boolean") {
      crossfadeEnabled = msg.crossfadeEnabled;
    }
    if (typeof msg.crossfadeSeconds === "number" && Number.isFinite(msg.crossfadeSeconds)) {
      crossfadeSeconds = Math.max(1, Math.min(12, Math.round(msg.crossfadeSeconds)));
    }
    if (mediaChanged) {
      sendToAllTabs({
        action: "apply_media_config",
        backgroundPlayEnabled: backgroundPlayEnabled,
        crossfadeEnabled: crossfadeEnabled,
        crossfadeSeconds: crossfadeSeconds
      });
    }
  } catch (_) {
    // Ignore unsupported privacy APIs gracefully
  }
}

function isForceDarkDisabledForHost(host) {
  if (!host || forceDarkDisabledHosts.size === 0) return false;
  const canon = canonicalHost(host);
  if (forceDarkDisabledHosts.has(canon) || forceDarkDisabledHosts.has(host)) return true;
  let idx = canon.indexOf(".");
  while (idx !== -1) {
    const suffix = canon.slice(idx + 1);
    if (forceDarkDisabledHosts.has(suffix)) return true;
    idx = canon.indexOf(".", idx + 1);
  }
  return false;
}

function resolveSiteDarkModeForHost(host) {
  if (!host) return "auto";
  const canon = canonicalHost(host);
  if (siteDarkModes[canon]) return siteDarkModes[canon];
  if (siteDarkModes[host]) return siteDarkModes[host];
  let idx = canon.indexOf(".");
  while (idx !== -1) {
    const suffix = canon.slice(idx + 1);
    if (siteDarkModes[suffix]) return siteDarkModes[suffix];
    idx = canon.indexOf(".", idx + 1);
  }
  return isForceDarkDisabledForHost(host) ? "off" : "auto";
}

function sendToAllTabs(payload) {
  try {
    browser.tabs.query({}).then((tabs) => {
      if (!tabs || tabs.length === 0) return;
      tabs.forEach((tab) => {
        if (typeof tab.id === "number") {
          browser.tabs.sendMessage(tab.id, payload).catch(() => {});
        }
      });
    }).catch(() => {});
  } catch (_) {}
}

function sendToActiveTabs(payload) {
  try {
    browser.tabs.query({ active: true }).then((tabs) => {
      if (!tabs || tabs.length === 0) return;
      tabs.forEach((tab) => {
        if (typeof tab.id === "number") {
          browser.tabs.sendMessage(tab.id, payload).catch(() => {});
        }
      });
    }).catch(() => {});
  } catch (_) {}
}

try {
  if (browser.webRequest && browser.webRequest.onBeforeRequest) {
    browser.webRequest.onBeforeRequest.addListener(
      (details) => {
        try {
          if (!details || !details.url) return {};
          const reqHost = extractHost(details.url);
          // Fast passthrough: never touch real media segments, manifests, Range requests, googlevideo, or real downloads.
          if (isMediaOrManifestRequest(details, reqHost)) return {};
          if (isRealDownloadFileRequest(details, reqHost)) return {};

          const docUrl = details.documentUrl || details.originUrl || "";
          const pageHost = extractHost(docUrl);
          if (isAdBlockDisabledForPage(pageHost)) return {};

          // Never block same-origin or scoped first-party/same-site compatibility resources
          // (web_manifest, worker/sharedworker, websocket, form, sub_frame) unless URL explicitly
          // hits a known ad/tracker domain, VAST/VMAP tag, or ad/popunder path marker.
          const sameOrigin = pageHost && reqHost && canonicalHost(pageHost) === canonicalHost(reqHost);
          const sameSite = pageHost && reqHost && isSameSiteOrFirstParty(pageHost, reqHost);
          const reqType = (details.type || "").toLowerCase();
          const lowerUrl = details.url.toLowerCase();
          const isCompatType = reqType === "web_manifest" ||
            reqType === "websocket" ||
            reqType === "sub_frame" ||
            reqType === "script";

          if (!sameSite && isCspReportEndpoint(lowerUrl)) {
            if (nativePort) {
              try {
                nativePort.postMessage({
                  type: "ad_blocked",
                  pageUrl: docUrl,
                  blockedUrl: details.url,
                  kind: "csp_report"
                });
              } catch (_) {}
            }
            return { cancel: true };
          }

          // Preserve real YouTube Shorts playback, reel feeds, and comments unless explicitly hitting ad hosts/paths.
          if (reqHost && isYoutubeHost(reqHost) && !isYoutubeAdHost(reqHost)) {
            let pathname = "";
            try { pathname = new URL(details.url).pathname || ""; } catch (_) {}
            if (YOUTUBE_SHORTS_CONTENT_PATH_RE.test(pathname) &&
              !YOUTUBE_AD_PATH_RE.test(details.url) &&
              !VIDEO_AD_TAG_RE.test(details.url)) {
              return {};
            }
            if (reqHost === "music.youtube.com" &&
              YOUTUBE_MUSIC_PLAYER_API_RE.test(pathname) &&
              !YOUTUBE_AD_PATH_RE.test(details.url) &&
              !VIDEO_AD_TAG_RE.test(details.url)) {
              return {};
            }
          }

          // xHamster compatibility: protect legitimate xhcdn media/UI assets and first-party player scripts
          // while strictly blocking in-video VAST/preroll/midroll, popunders, and ad/cam endpoints.
          const onXhamsterPage = !!(pageHost && XHAMSTER_HOST_RE.test(pageHost));
          if (onXhamsterPage) {
            if (reqHost && XHAMSTER_AD_HOST_RE.test(reqHost)) {
              if (nativePort) {
                try {
                  nativePort.postMessage({
                    type: "ad_blocked",
                    pageUrl: docUrl,
                    blockedUrl: details.url,
                    kind: "xhamster_ad_host"
                  });
                } catch (_) {}
              }
              return { cancel: true };
            }
            if (XHAMSTER_AD_PATH_RE.test(lowerUrl)) {
              if (nativePort) {
                try {
                  nativePort.postMessage({
                    type: "ad_blocked",
                    pageUrl: docUrl,
                    blockedUrl: details.url,
                    kind: "xhamster_ad_path"
                  });
                } catch (_) {}
              }
              return { cancel: true };
            }
            if (reqHost && (XHAMSTER_CDN_HOST_RE.test(reqHost) || XHAMSTER_HOST_RE.test(reqHost))) {
              if (!isBlockedVideoAdRequest(details.url, reqHost) &&
                !hostMatchesSet(reqHost, adDomainSet) &&
                !hostMatchesSet(reqHost, videoAdDomainSet)) {
                return {};
              }
            }
          }

          if (sameOrigin || (sameSite && isCompatType)) {
            let hitPath = VIDEO_AD_TAG_RE.test(details.url) || YOUTUBE_AD_PATH_RE.test(details.url) || ROTATING_CLICK_PATH_RE.test(lowerUrl);
            if (!hitPath) {
              const qPos = lowerUrl.indexOf("?");
              if (qPos !== -1 && BELOWVID_ATTR_QUERY_RE.test(lowerUrl.slice(qPos + 1))) {
                hitPath = true;
              }
            }
            if (!hitPath) {
              for (let i = 0; i < pathMarkers.length; i++) {
                if (lowerUrl.indexOf(pathMarkers[i]) !== -1) {
                  // On xHamster first-party scripts, avoid false-positive blocking of generic loader/18plus strings.
                  if (onXhamsterPage && (pathMarkers[i] === "/loader.min.js" || pathMarkers[i] === "/18plus" || pathMarkers[i] === "/invoke.js")) {
                    continue;
                  }
                  hitPath = true;
                  break;
                }
              }
            }
            const knownAdHit = reqHost && !hostMatchesSet(reqHost, filterExceptionDomainSet) && (hostMatchesSet(reqHost, adDomainSet) || hostMatchesSet(reqHost, filterDomainSet) || hostMatchesSet(reqHost, videoAdDomainSet) || HOT_INDIA_HOST_RE.test(reqHost) || ROTATING_PXL_HOST_RE.test(reqHost) || FAPHOUSE_HOST_RE.test(reqHost) || HTML_LOAD_HOST_RE.test(reqHost) || DMSIK_HOST_RE.test(reqHost) || AGL_AD_HOST_RE.test(reqHost) || FYGONOTABOZYJU_HOST_RE.test(reqHost) || XHAMSTER_AD_HOST_RE.test(reqHost));
            if (!hitPath && !knownAdHit) return {};
          }

          if (isBlockedAdRequestUrl(details.url, reqHost, lowerUrl) || (!sameSite && isRememberedAdHostForSite(pageHost, reqHost))) {
            if (nativePort) {
              try {
                nativePort.postMessage({
                  type: "ad_blocked",
                  pageUrl: docUrl,
                  blockedUrl: details.url,
                  kind: "network"
                });
              } catch (_) {}
            }
            return { cancel: true };
          }
        } catch (_) {}
        return {};
      },
      {
        urls: ["http://*/*", "https://*/*", "ws://*/*", "wss://*/*"],
        types: ["script", "sub_frame", "xmlhttprequest", "image", "object", "beacon", "websocket", "web_manifest", "other"]
      },
      ["blocking"]
    );
  }
  if (browser.webRequest && browser.webRequest.onSendHeaders) {
    browser.webRequest.onSendHeaders.addListener(
      (details) => {
        try {
          if (!nativePort || !details || !details.url || !Array.isArray(details.requestHeaders)) return;
          const host = extractHost(details.url);
          const now = Date.now();
          const isDownloadLike = isRealDownloadFileRequest(details, host);
          if (!isDownloadLike && host) {
            const last = recentHeaderPostByHost.get(host) || 0;
            if (now - last < 8000) return;
            recentHeaderPostByHost.set(host, now);
            if (recentHeaderPostByHost.size > 64) {
              recentHeaderPostByHost.clear();
            }
          }
          let cookie = "";
          let referer = "";
          let userAgent = "";
          for (let i = 0; i < details.requestHeaders.length; i++) {
            const h = details.requestHeaders[i];
            if (!h || !h.name) continue;
            const n = h.name.toLowerCase();
            if (n === "cookie") cookie = h.value || "";
            else if (n === "referer") referer = h.value || "";
            else if (n === "user-agent") userAgent = h.value || "";
          }
          if (cookie || referer || userAgent) {
            nativePort.postMessage({
              type: "request_headers_hint",
              url: details.url,
              cookie: cookie,
              referer: referer,
              userAgent: userAgent
            });
          }
        } catch (_) {}
      },
      {
        urls: ["http://*/*", "https://*/*"],
        types: ["main_frame", "other"]
      },
      ["requestHeaders"]
    );
  }
} catch (_) {}

try {
  nativePort = browser.runtime.connectNative("lumaHelper");
  nativePort.onMessage.addListener((msg) => {
    if (!msg) return;
    if (msg.type === "apply_privacy") {
      applyPrivacyConfig(msg);
    } else if (msg.action === "toggle_reader") {
      sendToActiveTabs({ action: "toggle_reader" });
    } else if (msg.action === "extract_translate_nodes") {
      sendToActiveTabs({
        action: "extract_translate_nodes",
        requestId: msg.requestId || 0,
        reset: !!msg.reset
      });
    } else if (msg.action === "apply_translated_nodes") {
      sendToActiveTabs({
        action: "apply_translated_nodes",
        requestId: msg.requestId || 0,
        items: Array.isArray(msg.items) ? msg.items : []
      });
    } else if (msg.action === "restore_original_nodes") {
      sendToActiveTabs({ action: "restore_original_nodes" });
    } else if (msg.action === "video_command") {
      sendToActiveTabs({
        action: "video_command",
        command: msg.command || "",
        value: msg.value,
        qualityId: msg.qualityId || "",
        wasPlaying: (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : undefined
      });
    } else if (msg.action === "fullscreen_state") {
      sendToActiveTabs({
        action: "fullscreen_state",
        active: !!msg.active
      });
    } else if (msg.action === "standalone_app_mode") {
      const h = canonicalHost(String(msg.host || extractHost(msg.appUrl || "")));
      if (h) {
        if (msg.active) standaloneAppHosts.add(h);
        else standaloneAppHosts.delete(h);
      }
      sendToActiveTabs({
        action: "apply_standalone_mode",
        active: !!msg.active,
        host: h
      });
    } else if (msg.action === "apply_ytm_native_mini") {
      ytmNativeMiniActive = !!msg.active;
      sendToActiveTabs({
        action: "apply_ytm_native_mini",
        active: ytmNativeMiniActive
      });
    } else if (msg.action === "close_player_overlay") {
      sendToActiveTabs({ action: "close_player_overlay" });
    } else if (msg.action === "cancel_crossfade") {
      sendToActiveTabs({ action: "cancel_crossfade", reason: msg.reason || "manual" });
    } else if (msg.action === "clear_private_state") {
      recentHeaderPostByHost.clear();
    }
  });

  browser.runtime.onMessage.addListener((msg, sender, sendResponse) => {
    try {
      if (!msg) return false;
      if (msg.type === "video_state") {
        const enriched = Object.assign({}, msg, {
          tabUrl: (sender && sender.tab && sender.tab.url) ? sender.tab.url : (msg.pageUrl || ""),
          frameId: (sender && typeof sender.frameId === "number") ? sender.frameId : 0
        });
        if (nativePort) nativePort.postMessage(enriched);
        return false;
      }
      if (
        msg.type === "user_tap_context" ||
        msg.type === "ad_blocked" ||
        msg.type === "video_command_ack" ||
        msg.type === "video_probe_result" ||
        msg.type === "page_scroll_metrics" ||
        msg.type === "redirect_stub_detected" ||
        msg.type === "crossfade_state" ||
        msg.type === "fullscreen_overlay_state" ||
        msg.type === "fullscreen_exit_intent" ||
        msg.type === "ytm_av_switch" ||
        msg.type === "ytm_ad_state" ||
        msg.type === "ytm_crossfade_handoff" ||
        msg.type === "ytm_player_ui_state" ||
        msg.type === "ytm_save_offline_request" ||
        msg.type === "dark_mode_status" ||
        msg.type === "pwa_manifest_detected" ||
        msg.type === "video_buffer_state" ||
        msg.type === "bg_media_ended" ||
        msg.type === "reader_article_extracted" ||
        msg.type === "translate_nodes_batch"
      ) {
        if (nativePort) nativePort.postMessage(msg);
        return false;
      }
      if (msg.type === "get_media_config") {
        const senderHost = canonicalHost(extractHost(msg.pageUrl || (sender && sender.url) || ""));
        const isStandalone = !!(senderHost && (standaloneAppHosts.has(senderHost) ||
          Array.from(standaloneAppHosts).some((h) => senderHost.endsWith("." + h))));
        sendResponse({
          backgroundPlayEnabled: backgroundPlayEnabled,
          crossfadeEnabled: crossfadeEnabled,
          crossfadeSeconds: crossfadeSeconds,
          standaloneAppMode: isStandalone,
          ytmNativeMiniActive: ytmNativeMiniActive
        });
        return false;
      }
      if (msg.type === "get_adblock_config") {
        const host = extractHost(msg.pageUrl || (sender && sender.url) || "");
        const canon = canonicalHost(host);
        const hostCosmetic = (host && Array.isArray(cosmeticByHost[host])) ? cosmeticByHost[host]
          : (canon && Array.isArray(cosmeticByHost[canon]) ? cosmeticByHost[canon] : []);
        const hostScriptlets = [].concat(
          Array.isArray(scriptletByHost["*"]) ? scriptletByHost["*"] : [],
          (host && Array.isArray(scriptletByHost[host])) ? scriptletByHost[host] : [],
          (canon && Array.isArray(scriptletByHost[canon])) ? scriptletByHost[canon] : []
        );
        sendResponse({
          enabled: !isAdBlockDisabledForPage(host),
          adDomains: Array.from(adDomainSet),
          videoAdDomains: Array.from(videoAdDomainSet),
          pathMarkers: pathMarkers,
          rememberedAdDomains: getRememberedAdDomainsForSite(host),
          cosmeticSelectors: cosmeticGlobalSelectors.concat(hostCosmetic),
          scriptlets: Array.from(new Set(hostScriptlets))
        });
        return false;
      }
      if (msg.type === "get_dark_mode_config") {
        const host = extractHost(msg.pageUrl || (sender && sender.url) || "");
        const resolvedMode = resolveSiteDarkModeForHost(host);
        const isIncognito = Boolean(sender && sender.tab && sender.tab.incognito);
        sendResponse({
          darkEnabled: darkModeEnabled || isIncognito,
          hostDisabled: resolvedMode === "off",
          hostMode: resolvedMode,
          learnedFallbackHosts: Array.from(learnedDarkFallbackHosts),
          siteDarkModes: siteDarkModes
        });
        return false;
      }
    } catch (_) {}
    return false;
  });
  if (browser.tabs && browser.tabs.onUpdated) {
    browser.tabs.onUpdated.addListener((tabId, changeInfo, tab) => {
      if (typeof tabId !== "number") return;
      const tabUrl = (changeInfo && changeInfo.url) || (tab && tab.url) || "";
      if (tabUrl && !tabUrl.startsWith("http://") && !tabUrl.startsWith("https://")) return;
      if (changeInfo.status === "loading" || changeInfo.url) {
        lastDarkVersionByTab.set(tabId, darkConfigVersion);
        browser.tabs.sendMessage(tabId, {
          action: "apply_dark_mode",
          darkEnabled: darkModeEnabled,
          disabledHosts: Array.from(forceDarkDisabledHosts),
          learnedFallbackHosts: Array.from(learnedDarkFallbackHosts),
          siteDarkModes: siteDarkModes
        }).catch(() => {});
      }
    });
  }
  if (browser.tabs && browser.tabs.onActivated) {
    browser.tabs.onActivated.addListener((activeInfo) => {
      if (!activeInfo || typeof activeInfo.tabId !== "number") return;
      if (lastDarkVersionByTab.get(activeInfo.tabId) === darkConfigVersion) return;
      lastDarkVersionByTab.set(activeInfo.tabId, darkConfigVersion);
      browser.tabs.sendMessage(activeInfo.tabId, {
        action: "apply_dark_mode",
        darkEnabled: darkModeEnabled,
        disabledHosts: Array.from(forceDarkDisabledHosts),
        learnedFallbackHosts: Array.from(learnedDarkFallbackHosts),
        siteDarkModes: siteDarkModes
      }).catch(() => {});
    });
  }
  if (browser.tabs && browser.tabs.onRemoved) {
    browser.tabs.onRemoved.addListener((tabId) => {
      lastDarkVersionByTab.delete(tabId);
    });
  }
  syncDynamicDarkBootHint();
} catch (_) {
  // Native messaging unavailable
}
