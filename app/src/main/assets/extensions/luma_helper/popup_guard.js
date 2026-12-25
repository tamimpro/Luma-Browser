// Tap-target capture for smart popup bypass + cosmetic in-page ad filter +
// playback smoothness guard + fullscreen video capability bridge + page scroll metrics.
// Runs on non-YouTube pages only (YouTube is excluded in manifest.json).
// Never uses polling loops.
(function () {
  try {
    var adBlockEnabled = true;
    var adDomainSet = new Set([
      "doubleclick.net", "doubleclick.com", "googlesyndication.com", "googleadservices.com",
      "googletagservices.com", "googleads.com", "googleadapis.com", "2mdn.net", "adservice.google.com",
      "ads.youtube.com", "ad.youtube.com", "adform.net", "innovid.com", "sizmek.com",
      "extremereach.com", "flashtalking.com", "c3metrics.com", "exactag.com", "weborama.com",
      "nielsen.com", "comscore.com", "kantar.com", "dynata.com", "doubleverify.com",
      "integralads.com", "moatads.com", "adsafeprotected.com", "popads.net",
      "popcash.net", "propellerads.com", "monetag.com", "exoclick.com", "exosrv.com",
      "realsrv.com", "adsterra.com", "highcpmrevenuegate.com", "effectivegatecpm.com",
      "profitablegatecpm.com", "topcreativeformat.com", "highperformanceformat.com",
      "clickadu.com", "clickadilla.com", "hilltopads.net", "hilltopads.com", "adcash.com",
      "admaven.com", "ad-maven.com", "pushground.com", "richpush.co", "richads.com",
      "galaksion.com", "evadav.com", "pushame.com", "dolohen.com", "inpagepush.com",
      "alwingulla.com", "pemsrv.com", "trwl1.com", "tsyndicate.com", "magsrv.com",
      "pushance.com", "notix.io", "propu.sh", "fpyf8.com", "pushnami.com", "webpushs.com",
      "pushwelcome.com", "pushub.net", "pushhouse.net", "push.house", "rollerads.com",
      "mybid.io", "kadam.net", "dao.ad", "daopush.com", "froggyads.com", "mondiad.com",
      "mgid.com", "taboola.com", "outbrain.com", "revcontent.com", "adskeeper.com",
      "1xbet.com", "1win.pro", "1win.xyz", "melbet.com", "mostbet.com", "betwinner.com",
      "linebet.com", "pin-up.bet", "pin-up.casino", "parimatch.com", "glorycasino.com",
      "jeetbuzz.com", "baji999.live", "mcwcasino.com", "babu88.com", "krikya.com",
      "nagad88.com", "crickex.com", "marvelbet.com", "ad-maven.net",
      "profitabledisplaynetwork.com", "highperformancecpmgate.com",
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
      "fygonotabozyju.com", "cdn.fygonotabozyju.com"
    ]);
    var pathMarkers = [
      "/afu.php", "/popunder", "/pop-under", "/pop_under", "/popunder.js", "/pop.js",
      "/clickunder", "/click-under", "/click_under", "/adclick", "/ad_redirect",
      "/fake-player", "/fake_player", "/fakeplay", "/play-now-ad",
      "/download-now-ad", "/download-ad", "/dl-ad",
      "/inpage-push", "/inpage_push", "/push-ad", "/interstitial-ad",
      "/banner-ad", "/ad-banner", "/ad-overlay", "/pause-ad", "/video-ad",
      "/ntfc.php", "/invoke.js", "/adframe",
      "/adult-ad", "/adult_ad", "/cam-ad", "/cam_ad", "/casino-ad", "/casino_ad",
      "/betting-ad", "/bet-ad", "/slot-ad", "/gambling-ad", "/18plus",
      "/pop-ad", "/pop_ad", "/popunder/", "/clickunder/",
      "/do2/click", "/do1/click", "/do3/click", "/belowvid", "/bck-belowvid",
      "/html-load", "/loader.min.js", "/vast.xml", "/vmap.xml", "/preroll", "/midroll",
      "googleadservices.com/pagead", "/pagead/", "/api/stats/ads",
      "/youtubei/v1/player/ad_break", "/ptracking", "/pcs/activeview", "/get_midroll_info"
    ];
    var ROTATING_PXL_HOST_RE = /^pxl(?:-[a-z0-9]{1,8})+\.[a-z0-9-]+\.[a-z]{2,}$/i;
    var HOT_INDIA_HOST_RE = /(?:^|\.)hot-india\.[a-z]{2,}$/i;
    var FAPHOUSE_HOST_RE = /(?:^|\.)faphouse[0-9a-z-]*\.[a-z]{2,}$/i;
    var HTML_LOAD_HOST_RE = /(?:^|\.)(?:[0-9a-z-]+\.)*html-load\.[a-z]{2,}$/i;
    var DMSIK_HOST_RE = /(?:^|\.)dmsik\.[a-z]{2,}$/i;
    var AGL_AD_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*agl\d{2,4}\.(?:online|site|xyz|top|click|fun|live|shop|info|icu|pro)$/i;
    var FYGONOTABOZYJU_HOST_RE = /(?:^|\.)(?:[a-z0-9-]+\.)*fygonotabozyju\.[a-z]{2,}$/i;
    var GO_SAFE_FIRST_PARTY_RE = /(?:^|\.)(?:google|youtube|microsoft|github|gitlab|apple|mozilla|cloudflare|amazon|paypal|stripe)\.[a-z]{2,}$/i;
    var GO_TRACKER_QUERY_RE = /(?:^|[?&])(?:userid|memberid|utm_source|utm_medium|utm_campaign|click_?id|subid|zoneid|aff_?id|creative_?id|campaign_?id)=/i;
    var ROTATING_CLICK_PATH_RE = /\/(?:do\d*|clk\d*|trk\d*|redir\d*)\/click(?:\?|\/|$)|\/click\?(?:[^#]*&)?c=[a-z0-9_%-]{6,}/i;
    var BELOWVID_QUERY_RE = /(?:^|[?&])(?:campaign=belowvid(?:eo)?|source=bck-belowvid|realdomain=(?:creative\.)?[^&]*(?:hot-india|exoclick|juicyads|trafficjunky|adsterra|monetag|propeller|popads|popcash|stripchat|chaturbate|bongacams|lelylakybyhawu|faphouse|dmsik|html-load)[^&]*|target=(?:www\.|go\.|creative\.)?(?:hot-india|lelylakybyhawu|chaturbate|stripchat|bongacams|faphouse[0-9a-z-]*|dmsik)\.[a-z]{2,}[^&]*)(?:&|$)/i;

    var videoAdDomainSet = new Set([
      "imasdk.googleapis.com", "imasdk.google.com", "pubads.g.doubleclick.net",
      "pubads.doubleclick.net", "securepubads.g.doubleclick.net",
      "video-ad-stats.googlesyndication.com", "fwmrm.net", "springserve.com",
      "spotxchange.com", "spotx.tv", "innovid.com", "flashtalking.com", "tremorhub.com",
      "connatix.com", "aniview.com", "vidazoo.com", "vidoomy.com", "lkqd.net", "adap.tv",
      "vast.exoclick.com", "v.exoclick.com", "ads.exosrv.com", "syndication.exosrv.com",
      "syndication.exoclick.com", "a.realsrv.com", "syndication.realsrv.com",
      "a.exdynsrv.com", "syndication.exdynsrv.com",
      "adserver.juicyads.com", "ads.trafficjunky.net", "ads.stickyadstv.com",
      "s.adtng.com", "a.adtng.com", "pt.adtng.com", "a.magsrv.com", "s.magsrv.com",
      "s.pemsrv.com", "a.tsyndicate.com", "s.tsyndicate.com", "ads.tsyndicate.com",
      "vast.tsyndicate.com", "cdn.html-load.com", "go.dmsik.com", "faphouse4.com",
      "agl002.online", "spix.agl002.online", "v-c.spix.agl002.online",
      "fygonotabozyju.com", "cdn.fygonotabozyju.com",
      "ads.youtube.com", "ad.youtube.com", "doubleclick.com", "googletagservices.com",
      "googleads.com", "googleadapis.com", "2mdn.net", "sizmek.com", "extremereach.com",
      "c3metrics.com", "exactag.com", "weborama.com", "nielsen.com", "comscore.com",
      "kantar.com", "dynata.com", "doubleverify.com", "integralads.com", "moatads.com",
      "adsafeprotected.com"
    ]);
    var hiddenNodes = new WeakSet();
    var siteRememberedAdDomains = new Set();
    var reportedCount = 0;
    var cosmeticObserver = null;
    var observerActive = false;
    var hostFullscreenActive = false;
    var videoPlayingCount = 0;
    var isFastScrolling = false;
    var fastScrollIdleTimer = null;
    var scanTimer = null;
    var redirectStubReported = false;

    function isDocumentFullscreen() {
      return !!(document.fullscreenElement || document.webkitFullscreenElement || hostFullscreenActive);
    }

    function isPlaybackSmoothMode() {
      return isDocumentFullscreen() || videoPlayingCount > 0 || isFastScrolling;
    }

    function shouldPauseHeavyWork() {
      return isPlaybackSmoothMode();
    }

    function pauseCosmeticWorkForPlayback() {
      if (scanTimer !== null) {
        clearTimeout(scanTimer);
        scanTimer = null;
      }
      if (cosmeticObserver && observerActive) {
        try {
          cosmeticObserver.disconnect();
        } catch (_) {}
        observerActive = false;
      }
    }

    function resumeCosmeticWorkIfIdle() {
      if (!adBlockEnabled || shouldPauseHeavyWork()) return;
      if (cosmeticObserver && !observerActive && document.body) {
        try {
          cosmeticObserver.observe(document.body, { childList: true, subtree: true });
          observerActive = true;
        } catch (_) {}
      }
    }

    function isKnownVideoAdUrl(url) {
      if (!url || typeof url !== "string") return false;
      var host = extractHost(url);
      if (!host) return false;
      if (videoAdDomainSet.has(host)) return true;
      var idx = host.indexOf(".");
      while (idx !== -1) {
        if (videoAdDomainSet.has(host.slice(idx + 1))) return true;
        idx = host.indexOf(".", idx + 1);
      }
      return false;
    }

    function extractHost(url) {
      try {
        if (!url) return "";
        return new URL(url, window.location.href).hostname.toLowerCase().replace(/\.$/, "");
      } catch (_) {
        return "";
      }
    }

    function canonicalHost(host) {
      return (host || "").toLowerCase().replace(/^(www\.|m\.)/, "");
    }

    function isKnownAdUrl(url) {
      if (!url || typeof url !== "string") return false;
      var host = extractHost(url);
      if (host) {
        var canon = canonicalHost(host);
        if (host.indexOf("adservice.google.") === 0) return true;
        if (HOT_INDIA_HOST_RE.test(host) || ROTATING_PXL_HOST_RE.test(host) || FAPHOUSE_HOST_RE.test(host) || HTML_LOAD_HOST_RE.test(host) || DMSIK_HOST_RE.test(host) || AGL_AD_HOST_RE.test(host) || FYGONOTABOZYJU_HOST_RE.test(host)) return true;
        if (adDomainSet.has(host) || siteRememberedAdDomains.has(host) || siteRememberedAdDomains.has(canon)) return true;
        var idx = host.indexOf(".");
        while (idx !== -1) {
          var suffix = host.slice(idx + 1);
          if (adDomainSet.has(suffix) || siteRememberedAdDomains.has(suffix)) return true;
          idx = host.indexOf(".", idx + 1);
        }
      }
      var lower = url.toLowerCase();
      if (ROTATING_CLICK_PATH_RE.test(lower)) return true;
      var qPos = lower.indexOf("?");
      if (qPos !== -1) {
        var q = lower.slice(qPos + 1);
        if (host && host.indexOf("go.") === 0 && !GO_SAFE_FIRST_PARTY_RE.test(host) && GO_TRACKER_QUERY_RE.test(q)) {
          return true;
        }
        if (BELOWVID_QUERY_RE.test(q)) return true;
        if (q.indexOf("belowvid") !== -1 && (q.indexOf("realdomain=") !== -1 || q.indexOf("source=bck-") !== -1 || q.indexOf("target=") !== -1)) {
          return true;
        }
      }
      for (var i = 0; i < pathMarkers.length; i++) {
        if (lower.indexOf(pathMarkers[i]) !== -1) return true;
      }
      return false;
    }

    // =========================================================================
    // PART 1: TAP TARGET CAPTURE + VIDEO PLAYER OVERLAY GUARD
    // =========================================================================

    var DOWNLOAD_EXT_RE = /\.(apk|zip|rar|7z|tar|gz|bz2|xz|pdf|mp4|mkv|webm|avi|mp3|flac|wav|m4a|exe|msi|dmg|iso|deb|rpm|epub|doc|docx|xls|xlsx|ppt|pptx)(\?|#|$)/i;
    var DOWNLOAD_TEXT_RE = /\b(download|get file|direct link|save file|free download|start download|mirror)\b/i;
    var CONTINUE_TEXT_RE = /\b(download|continue|get\s*link|proceed|next\s*step|verify\s*link|unlock\s*link|direct\s*link|go\s*to\s*download|server\s*\d+|slow\s*download|fast\s*download|cloud\s*download|g-?drive|mega|mediafire|telegram\s*file|generate\s*link|click\s*here\s*to\s*continue)\b/i;
    var AUTH_PAYMENT_RE = /\b(sign in|log in|login|signin|oauth|continue with google|continue with apple|checkout|pay now|payment|billing|bkash|nagad|stripe|paypal|upload|choose file)\b/i;
    var PLAYER_CLASS_RE = /(?:vjs-|jw-|plyr|video-?js|player-?controls|shaka-|hls-|video-?player|media-?player|artplayer|dplayer|fluid_video|fluid_controls|fp_controls|fp_progress|kt-player|kt-control)/i;
    var PLAYER_CONTROL_RE = /(?:control|play|pause|seek|progress|scrub|timebar|time-bar|timeline|buffer|volume|mute|fullscreen|caption|subtitle|quality|speed|settings|time|duration|skip|next|prev|slider)/i;

    function isInvisibleOverlay(el) {
      if (!el || el === document.body || el === document.documentElement) return false;
      try {
        var style = window.getComputedStyle(el);
        if (!style) return false;
        var opacity = parseFloat(style.opacity);
        if (!isNaN(opacity) && opacity < 0.08) return true;
        if (style.visibility === "hidden" || style.display === "none") return true;

        var rect = el.getBoundingClientRect();
        var vw = window.innerWidth || 1;
        var vh = window.innerHeight || 1;
        if (rect.width <= 2 || rect.height <= 2) return true;

        var pos = style.position;
        var coversMost = (rect.width >= vw * 0.42 && rect.height >= vh * 0.42);
        var coversButton = (rect.width >= 32 && rect.height >= 24 && (el.tagName === "DIV" || el.tagName === "SPAN" || el.tagName === "A"));
        if (pos === "fixed" || pos === "absolute") {
          var z = parseInt(style.zIndex, 10);
          var text = (el.textContent || "").trim();
          var hasVisibleMedia = !!el.querySelector("img, video, svg, picture, canvas, input, form");
          var bg = (style.backgroundColor || "").replace(/\s+/g, "");
          var isTransparentBg = bg === "transparent" || bg === "rgba(0,0,0,0)" || (!isNaN(opacity) && opacity < 0.12);
          if (coversMost) {
            if (!hasVisibleMedia && text.length === 0 && (isTransparentBg || (!isNaN(z) && z >= 50))) {
              return true;
            }
            if ((!isNaN(z) && z >= 999) && !hasVisibleMedia && text.length === 0) {
              return true;
            }
          } else if (coversButton && !hasVisibleMedia && text.length === 0 && isTransparentBg && !isNaN(z) && z >= 10) {
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function neutralizeFullPageTapTrap(el) {
      if (!adBlockEnabled || !el || el.nodeType !== 1 || hiddenNodes.has(el)) return false;
      if (isProtectedElement(el)) return false;
      if (isRealPlayerControl(el)) return false;
      try {
        var style = window.getComputedStyle(el);
        if (!style || style.display === "none" || style.pointerEvents === "none") return false;
        if (style.position !== "fixed" && style.position !== "absolute") return false;
        var rect = el.getBoundingClientRect();
        var vw = window.innerWidth || 360;
        var vh = window.innerHeight || 640;
        if (rect.width < vw * 0.42 || rect.height < vh * 0.42) return false;
        var text = (el.textContent || "").trim();
        var hasRealUi = !!el.querySelector("video, audio, form, input:not([type='hidden']), textarea, select, button");
        if (hasRealUi) return false;
        var opacity = parseFloat(style.opacity);
        var bg = (style.backgroundColor || "").replace(/\s+/g, "");
        var isTransparent = (!isNaN(opacity) && opacity < 0.12) || bg === "transparent" || bg === "rgba(0,0,0,0)";
        var href = el.tagName === "A" ? resolveAnchorHref(el) : "";
        var hasAdDest = (href && isKnownAdUrl(href)) || containsAdLinkOrIframe(el);
        if ((isTransparent && text.length === 0) || hasAdDest) {
          collapseNodeAndEmptyWrapper(el);
          return true;
        }
      } catch (_) {}
      return false;
    }

    function isRealPlayerControl(el) {
      if (!el || el.nodeType !== 1) return false;
      var tag = el.tagName;
      if (tag === "VIDEO" || tag === "BUTTON" || tag === "INPUT" || tag === "SELECT") return true;
      var role = (el.getAttribute("role") || "").toLowerCase();
      if (role === "button" || role === "slider" || role === "menuitem" || role === "progressbar") return true;
      var cls = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || "")).toLowerCase();
      if (/(?:timebar|time[-_]?bar|seekbar|seek[-_]?bar|scrubber|timeline|control[-_]?bar|controlbar|player[-_]?controls|fp_controls|fp_progress|kt-controls|vjs-control|jw-controlbar|plyr__controls|shaka-controls)/.test(cls)) return true;
      if (PLAYER_CLASS_RE.test(cls) && PLAYER_CONTROL_RE.test(cls)) return true;
      return false;
    }

    function isFullPlayerClickOverlay(el, videoEl) {
      if (!el || !videoEl || el === videoEl || el.contains(videoEl)) return false;
      if (isRealPlayerControl(el)) return false;
      try {
        var style = window.getComputedStyle(el);
        if (!style || style.display === "none" || style.pointerEvents === "none") return false;
        if (style.position !== "absolute" && style.position !== "fixed") return false;
        var vRect = videoEl.getBoundingClientRect();
        var eRect = el.getBoundingClientRect();
        if (vRect.width < 120 || vRect.height < 80) return false;
        var overlapW = Math.min(vRect.right, eRect.right) - Math.max(vRect.left, eRect.left);
        var overlapH = Math.min(vRect.bottom, eRect.bottom) - Math.max(vRect.top, eRect.top);
        if (overlapW < vRect.width * 0.55 || overlapH < vRect.height * 0.55) return false;
        var text = (el.textContent || "").trim();
        var hasControlsInside = !!el.querySelector("button, input, video, svg, [role='slider'], [role='progressbar'], .vjs-control, .jw-controlbar, .plyr__controls, .shaka-controls-container, .fp_controls, .kt-controls, [class*='timebar'], [class*='time-bar'], [class*='seekbar'], [class*='seek-bar'], [class*='scrubber'], [class*='progress'], [class*='control-bar'], [class*='controlbar']");
        if (hasControlsInside) return false;
        var opacity = parseFloat(style.opacity);
        var bg = (style.backgroundColor || "").replace(/\s+/g, "");
        var isTransparent = (!isNaN(opacity) && opacity < 0.15) || bg === "transparent" || bg === "rgba(0,0,0,0)";
        var href = el.tagName === "A" ? resolveAnchorHref(el) : "";
        if (href && isKnownAdUrl(href)) return true;
        if (isTransparent && text.length === 0) return true;
      } catch (_) {}
      return false;
    }

    function neutralizePlayerClickOverlays(videoEl) {
      if (!adBlockEnabled || !videoEl || !videoEl.parentElement) return;
      try {
        var container = videoEl.parentElement;
        var siblings = container.children;
        for (var i = 0; i < siblings.length && i < 20; i++) {
          var sib = siblings[i];
          if (sib === videoEl || hiddenNodes.has(sib)) continue;
          if (isFullPlayerClickOverlay(sib, videoEl)) {
            hiddenNodes.add(sib);
            sib.setAttribute("data-luma-player-overlay-stripped", "1");
            sib.style.setProperty("pointer-events", "none", "important");
            sib.style.setProperty("display", "none", "important");
          }
        }
      } catch (_) {}
    }

    function findAnchor(startEl) {
      var cur = startEl;
      var depth = 0;
      while (cur && cur.nodeType === 1 && depth < 12) {
        if (cur.tagName === "A" && cur.hasAttribute("href")) {
          return cur;
        }
        cur = cur.parentElement;
        depth++;
      }
      // Handle compact wrapper buttons like <div class="dl-btn"><a href="...">Download</a></div>
      try {
        var vw = window.innerWidth || 360;
        var wrap = startEl;
        var wDepth = 0;
        while (wrap && wrap.nodeType === 1 && wDepth < 2) {
          if (wrap === document.body || wrap === document.documentElement) break;
          var wRect = wrap.getBoundingClientRect();
          if (wRect.width > 4 && wRect.width < vw * 0.85 && wRect.height > 4 && wRect.height < 140) {
            var inner = wrap.querySelectorAll("a[href]");
            if (inner.length === 1) {
              var candidate = inner[0];
              var cHref = resolveAnchorHref(candidate);
              if (cHref && !isKnownAdUrl(cHref) && !candidate.hasAttribute("data-luma-ad-hidden")) {
                return candidate;
              }
            }
          }
          wrap = wrap.parentElement;
          wDepth++;
        }
      } catch (_) {}
      return null;
    }

    function findInteractiveButton(startEl) {
      var cur = startEl;
      var depth = 0;
      while (cur && cur.nodeType === 1 && depth < 8) {
        var tag = cur.tagName;
        var role = (cur.getAttribute && cur.getAttribute("role")) || "";
        if (
          tag === "BUTTON" ||
          (tag === "INPUT" && (cur.type === "submit" || cur.type === "button" || cur.type === "file")) ||
          role === "button" ||
          role === "link"
        ) {
          return cur;
        }
        cur = cur.parentElement;
        depth++;
      }
      return null;
    }

    function extractButtonHref(btn) {
      if (!btn || !btn.getAttribute) return "";
      var candidates = [
        btn.getAttribute("data-href"),
        btn.getAttribute("data-url"),
        btn.getAttribute("data-download"),
        btn.getAttribute("data-link"),
        btn.getAttribute("formaction")
      ];
      for (var i = 0; i < candidates.length; i++) {
        var raw = (candidates[i] || "").trim();
        if (raw && !/^javascript:/i.test(raw) && raw !== "#") {
          try {
            return new URL(raw, window.location.href).href;
          } catch (_) {}
        }
      }
      return "";
    }

    function resolveAnchorHref(anchor) {
      if (!anchor) return "";
      var attrHref = (anchor.getAttribute("href") || "").trim();
      if (!attrHref || /^javascript:/i.test(attrHref) || attrHref === "#") return "";
      return anchor.href || attrHref;
    }

    function findVideoAtTap(target, clientX, clientY) {
      try {
        if (target && target.tagName === "VIDEO") return target;
        var cur = target;
        var depth = 0;
        while (cur && cur.nodeType === 1 && depth < 6) {
          var cls = ((typeof cur.className === "string" ? cur.className : "") + " " + (cur.id || "")).toLowerCase();
          if (PLAYER_CLASS_RE.test(cls) || /\bplayer\b/.test(cls)) {
            var v = cur.querySelector("video");
            if (v) return v;
          }
          cur = cur.parentElement;
          depth++;
        }
        if (typeof clientX === "number" && typeof clientY === "number" && document.elementsFromPoint) {
          var stack = document.elementsFromPoint(clientX, clientY);
          for (var i = 0; i < stack.length && i < 10; i++) {
            var el = stack[i];
            if (el && el.tagName === "VIDEO") return el;
          }
        }
      } catch (_) {}
      return null;
    }

    function findUnderlyingRealTarget(clientX, clientY, topTarget) {
      if (typeof clientX !== "number" || typeof clientY !== "number" || !document.elementsFromPoint) {
        return null;
      }
      try {
        var stack = document.elementsFromPoint(clientX, clientY);
        if (!stack || stack.length <= 1) return null;
        for (var i = 0; i < stack.length && i < 10; i++) {
          var el = stack[i];
          if (!el || el === topTarget || el === document.body || el === document.documentElement) continue;
          if (isInvisibleOverlay(el)) continue;
          var a = findAnchor(el);
          if (a && !isInvisibleOverlay(a)) {
            var href = resolveAnchorHref(a);
            if (href && !isKnownAdUrl(href)) {
              return { anchor: a, button: null, href: href };
            }
          }
          var b = findInteractiveButton(el);
          if (b && !isInvisibleOverlay(b)) {
            var bHref = extractButtonHref(b);
            if (bHref && !isKnownAdUrl(bHref)) {
              return { anchor: null, button: b, href: bHref };
            }
          }
        }
      } catch (_) {}
      return null;
    }

    function isDownloadElement(anchor, button, href) {
      if (href && isKnownAdUrl(href)) return false;
      if (anchor && anchor.hasAttribute("download")) return true;
      if (href && DOWNLOAD_EXT_RE.test(href)) return true;
      var el = anchor || button;
      if (!el) return false;
      var label = ((el.textContent || "") + " " + (el.getAttribute("aria-label") || "") + " " + (el.className || "")).slice(0, 180);
      if (DOWNLOAD_TEXT_RE.test(label) && href) return true;
      return false;
    }

    function isAuthOrPaymentElement(anchor, button, href) {
      var el = anchor || button;
      var label = el ? ((el.textContent || "") + " " + (el.getAttribute("aria-label") || "")).slice(0, 180) : "";
      if (AUTH_PAYMENT_RE.test(label)) return true;
      if (href && /\/(oauth|signin|login|checkout|payment|auth)/i.test(href)) return true;
      if (button && button.tagName === "INPUT" && button.type === "file") return true;
      return false;
    }

    function isContinueOrDownloadButton(anchor, button, href) {
      if (href && isKnownAdUrl(href)) return false;
      var el = button || anchor;
      if (!el || el.nodeType !== 1) return false;
      if (el.hasAttribute && el.hasAttribute("data-luma-ad-hidden")) return false;
      var clsAndId = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || ""));
      if (typeof AD_ATTR_RE !== "undefined" && AD_ATTR_RE.test(clsAndId)) return false;
      var label = ((el.textContent || "") + " " + (el.getAttribute ? (el.getAttribute("aria-label") || "") : "")).trim().slice(0, 140);
      if (!label) return false;
      if (typeof GAMBLING_CTA_RE !== "undefined" && GAMBLING_CTA_RE.test(label)) return false;
      return CONTINUE_TEXT_RE.test(label);
    }

    var lastTapSentAt = 0;
    var tapIdCounter = 0;
    var activeBurstTapId = 0;
    var activeBurstAt = 0;
    var activeBurstPageUrl = "";
    function reportTrustedTap(event) {
      try {
        if (!event || !event.isTrusted) return;
        var target = event.target;
        if (!target || target.nodeType !== 1) return;

        var now = Date.now();
        var pageUrlNow = window.location.href || "";
        if (now - activeBurstAt > 150 || activeBurstPageUrl !== pageUrlNow) {
          tapIdCounter += 1;
          activeBurstTapId = (now * 10) + (tapIdCounter % 10);
          activeBurstAt = now;
          activeBurstPageUrl = pageUrlNow;
        }
        var currentTapId = activeBurstTapId;

        var clientX = typeof event.clientX === "number" ? event.clientX : (event.touches && event.touches[0] ? event.touches[0].clientX : null);
        var clientY = typeof event.clientY === "number" ? event.clientY : (event.touches && event.touches[0] ? event.touches[0].clientY : null);

        var videoAtTap = findVideoAtTap(target, clientX, clientY);
        var hitPlayerOverlay = false;
        if (videoAtTap) {
          if (isFullPlayerClickOverlay(target, videoAtTap)) {
            hitPlayerOverlay = true;
            neutralizePlayerClickOverlays(videoAtTap);
          } else {
            neutralizePlayerClickOverlays(videoAtTap);
          }
        }

        var hitTapTrap = false;
        if (!hitPlayerOverlay && neutralizeFullPageTapTrap(target)) {
          hitTapTrap = true;
        }

        var anchor = findAnchor(target);
        var button = findInteractiveButton(target);
        if (!hitTapTrap && anchor && neutralizeFullPageTapTrap(anchor)) {
          hitTapTrap = true;
        }
        var overlay = hitPlayerOverlay || hitTapTrap || isInvisibleOverlay(target) || (anchor ? isInvisibleOverlay(anchor) : false);

        var rawHref = resolveAnchorHref(anchor);
        if (!rawHref && button) {
          rawHref = extractButtonHref(button);
        }

        var recoveredFromUnderOverlay = false;
        if (overlay || !rawHref) {
          var underlying = findUnderlyingRealTarget(clientX, clientY, target);
          if (underlying && underlying.href) {
            anchor = underlying.anchor || anchor;
            button = underlying.button || button;
            rawHref = underlying.href;
            recoveredFromUnderOverlay = true;
          }
        }

        var isVisibleLink = false;
        if (anchor && rawHref) {
          if (!overlay || recoveredFromUnderOverlay) {
            var aRect = anchor.getBoundingClientRect();
            var aText = (anchor.textContent || "").trim();
            var aMedia = !!anchor.querySelector("img, svg, picture, canvas");
            isVisibleLink = aRect.width > 4 && aRect.height > 4 && (aText.length > 0 || aMedia);
          }
        } else if (button && rawHref && (!overlay || recoveredFromUnderOverlay)) {
          var btnRect = button.getBoundingClientRect();
          isVisibleLink = btnRect.width > 4 && btnRect.height > 4;
        }

        var isButton = false;
        if (button && (!overlay || recoveredFromUnderOverlay)) {
          var bRect = button.getBoundingClientRect();
          isButton = bRect.width > 4 && bRect.height > 4;
        }

        // Genuine episode/next link outside the video element is NOT treated as a pure player tap.
        var isVideoPlayerTap = !!videoAtTap && !(isVisibleLink && rawHref && !isKnownAdUrl(rawHref) && !hitPlayerOverlay);
        var videoCurrentTimeSec = (videoAtTap && Number.isFinite(videoAtTap.currentTime)) ? videoAtTap.currentTime : -1;

        var isDownload = isDownloadElement(anchor, button, rawHref);
        var isContinueOrDownload = isContinueOrDownloadButton(anchor, button, rawHref);
        var isAuthOrPayment = isAuthOrPaymentElement(anchor, button, rawHref);
        var targetBlank = !!(anchor && (anchor.getAttribute("target") || "").toLowerCase() === "_blank");

        if (now - lastTapSentAt < 35 && !rawHref && !isVideoPlayerTap && !isContinueOrDownload && !recoveredFromUnderOverlay) return;
        lastTapSentAt = now;

        browser.runtime.sendMessage({
          type: "user_tap_context",
          pageUrl: pageUrlNow,
          href: rawHref,
          isVisibleLink: isVisibleLink,
          isOverlayTrap: overlay,
          isInteractiveButton: isButton,
          isDownloadTarget: isDownload,
          isContinueOrDownloadButton: isContinueOrDownload,
          isAuthOrPaymentTarget: isAuthOrPayment,
          targetBlank: targetBlank,
          isVideoPlayerTap: isVideoPlayerTap,
          videoCurrentTimeSec: videoCurrentTimeSec,
          tapId: currentTapId,
          recoveredFromOverlay: recoveredFromUnderOverlay,
          timestampMs: now
        }).catch(function () {});
      } catch (_) {}
    }

    window.addEventListener("pointerdown", reportTrustedTap, { capture: true, passive: true });
    window.addEventListener("touchstart", reportTrustedTap, { capture: true, passive: true });
    window.addEventListener("click", reportTrustedTap, { capture: true, passive: true });

    // =========================================================================
    // PART 2: COSMETIC IN-PAGE AD FILTERING (PAUSED DURING PLAYBACK/FULLSCREEN)
    // =========================================================================

    var AD_ATTR_RE = /(?:^|[-_\s])(inpage[-_]?push|ipush|push[-_]?notif(?:ication)?[-_]?ad|notif[-_]?ad|ad[-_]?notif|sticky[-_]?ad|fixed[-_]?ad|bottom[-_]?ad|float(?:ing)?[-_]?ad|pop[-_]?ad|popunder|adult[-_]?ad|cam[-_]?ad|slot[-_]?ad|sportsbook[-_]?ad|gambling[-_]?ad|casino[-_]?ad|below[-_]?vid(?:eo)?|bck[-_]?belowvid|bet[-_]?banner|banner[-_]?ad|ad[-_]?banner|ad[-_]?card|ad[-_]?overlay|ad[-_]?popup|ad[-_]?modal|ad[-_]?slot|ad[-_]?wrapper|monetag|adsterra|propellerads|exoclick|trafficjunky|juicyads|mgid|taboola|outbrain|adskeeper|hot[-_]?india)(?:$|[-_\s\d])/i;
    var GAMBLING_CTA_RE = /\b(play\s+now|claim\s+(?:your\s+)?bonus|cash\s*out|free\s+spins?|deposit\s+bonus|welcome\s+bonus|withdraw\s+now|bet\s+now|spin\s*(?:&|and)\s*win|win\s+(?:real\s+)?cash|jackpot|1xbet|1win|melbet|mostbet|betwinner|linebet|pin-?up|parimatch|glory\s*casino|jeetbuzz|baji\s*999|babu\s*88|krikya|nagad\s*88|crickex|marvelbet|bet365|stake\.com|bc\.game|roobet|22bet|megapari|betano|dafabet|10cric|jili\s*bet|live\s+cams?|sex\s+chat|adult\s+dating|hot\s+singles|meet\s+singles|18\+\s+only|chaturbate|stripchat|bongacams|livejasmin|camsoda|jerkmate|claim\s+prize|you\s+won|bonus\s+waiting)\b/i;
    var CONSENT_RE = /\b(cookie|cookies|gdpr|ccpa|privacy\s+preferences|privacy\s+policy|consent|accept\s+all|reject\s+all|manage\s+preferences|we\s+use\s+cookies)\b/i;
    var AUTH_FORM_RE = /\b(sign\s+in|log\s+in|password|two-?factor|verification\s+code|create\s+account)\b/i;

    function isProtectedElement(el) {
      if (!el || el.nodeType !== 1) return true;
      var tag = el.tagName;
      if (
        tag === "HTML" || tag === "BODY" || tag === "HEAD" ||
        tag === "MAIN" || tag === "ARTICLE" || tag === "NAV" ||
        tag === "HEADER" || tag === "FOOTER" || tag === "FORM" ||
        tag === "VIDEO" || tag === "AUDIO" || tag === "SCRIPT" || tag === "STYLE"
      ) {
        return true;
      }
      try {
        if (el.querySelector("main, article, video, audio, form, input[type='password'], input[type='email'], input[type='file'], input[type='search'], textarea")) {
          return true;
        }
        var role = (el.getAttribute("role") || "").toLowerCase();
        if (role === "navigation" || role === "main" || role === "banner" || role === "contentinfo" || role === "search") {
          return true;
        }
        var clsAndId = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || "")).toLowerCase();
        if (PLAYER_CLASS_RE.test(clsAndId)) return true;
        if (/(cookie|consent|gdpr|ccpa|onetrust|quantcast|didomi|cookiebot)/i.test(clsAndId)) return true;

        var text = (el.textContent || "").trim();
        if (text.length > 0 && text.length < 900) {
          if (CONSENT_RE.test(text)) return true;
          if (AUTH_FORM_RE.test(text) && el.querySelector("input, button[type='submit']")) return true;
        }

        var dlAnchor = el.tagName === "A" ? el : el.querySelector("a[download], a[href]");
        if (dlAnchor) {
          var dlHref = resolveAnchorHref(dlAnchor);
          if (dlHref && !isKnownAdUrl(dlHref)) {
            if (dlAnchor.hasAttribute("download") || DOWNLOAD_EXT_RE.test(dlHref)) {
              if (!GAMBLING_CTA_RE.test(text)) return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function hasFakeCloseCross(el) {
      try {
        var btns = el.querySelectorAll("button, span, div, a");
        var limit = Math.min(btns.length, 24);
        for (var i = 0; i < limit; i++) {
          var b = btns[i];
          var txt = (b.textContent || "").trim();
          var aria = (b.getAttribute("aria-label") || "").toLowerCase();
          var cls = typeof b.className === "string" ? b.className.toLowerCase() : "";
          if (txt === "\u00d7" || txt === "\u2715" || txt === "\u2716" || txt === "X" || txt === "x" || aria.indexOf("close") !== -1 || cls.indexOf("close") !== -1) {
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function containsAdLinkOrIframe(el) {
      try {
        if (el.tagName === "IFRAME") {
          var src = el.getAttribute("src") || el.getAttribute("data-src") || "";
          if (isKnownAdUrl(src)) return true;
        }
        var frames = el.querySelectorAll("iframe");
        for (var i = 0; i < frames.length && i < 6; i++) {
          var fSrc = frames[i].getAttribute("src") || frames[i].getAttribute("data-src") || "";
          if (isKnownAdUrl(fSrc)) return true;
        }
        var links = el.querySelectorAll("a[href]");
        for (var j = 0; j < links.length && j < 10; j++) {
          var href = resolveAnchorHref(links[j]);
          if (isKnownAdUrl(href)) return true;
        }
      } catch (_) {}
      return false;
    }

    function hasExternalLinksOnly(el) {
      try {
        var pageCanon = canonicalHost(window.location.hostname);
        if (!pageCanon) return false;
        var links = el.querySelectorAll("a[href]");
        if (!links || links.length === 0) return false;
        var extCount = 0;
        for (var i = 0; i < links.length && i < 8; i++) {
          var href = resolveAnchorHref(links[i]);
          if (!href) continue;
          var h = canonicalHost(extractHost(href));
          if (h && h !== pageCanon && !h.endsWith("." + pageCanon)) {
            extCount++;
          } else {
            return false;
          }
        }
        return extCount > 0;
      } catch (_) {
        return false;
      }
    }

    function isAdBannerOrFakeNotification(el) {
      if (!el || el.nodeType !== 1 || hiddenNodes.has(el)) return false;
      if (isProtectedElement(el)) return false;

      if (el.tagName === "IFRAME") {
        var src = el.getAttribute("src") || el.getAttribute("data-src") || "";
        if (isKnownAdUrl(src)) return true;
        var fCls = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || ""));
        if (AD_ATTR_RE.test(fCls)) return true;
        return false;
      }

      var style;
      try {
        style = window.getComputedStyle(el);
      } catch (_) {
        return false;
      }
      if (!style || style.display === "none" || style.visibility === "hidden") return false;

      var rect = el.getBoundingClientRect();
      if (rect.width < 40 || rect.height < 24) return false;
      var vw = window.innerWidth || 360;
      var vh = window.innerHeight || 640;

      var pos = style.position;
      var isFloating = (pos === "fixed" || pos === "sticky");
      var z = parseInt(style.zIndex, 10);
      var hasHighZ = !isNaN(z) && z >= 50;
      var clsAndId = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || ""));
      var matchesAdAttr = AD_ATTR_RE.test(clsAndId);

      var isStandardIabBanner =
        (rect.width >= 290 && rect.width <= 345 && rect.height >= 45 && rect.height <= 290) ||
        (rect.width >= 460 && rect.width <= 985 && rect.height >= 55 && rect.height <= 265) ||
        (rect.width >= 150 && rect.width <= 315 && rect.height >= 580 && rect.height <= 625);

      if (isStandardIabBanner && (matchesAdAttr || containsAdLinkOrIframe(el))) {
        return true;
      }

      if (matchesAdAttr && (isFloating || hasHighZ || containsAdLinkOrIframe(el) || rect.height <= vh * 0.65)) {
        return true;
      }

      if ((isFloating || (pos === "absolute" && hasHighZ)) && rect.height <= vh * 0.75 && containsAdLinkOrIframe(el)) {
        return true;
      }

      var text = (el.textContent || "").trim();
      if (text.length > 0 && text.length <= 600) {
        var hasGamblingCue = GAMBLING_CTA_RE.test(text);
        if (hasGamblingCue && (isFloating || (pos === "absolute" && hasHighZ) || hasFakeCloseCross(el) || hasExternalLinksOnly(el))) {
          if (rect.height <= vh * 0.68 && rect.width <= vw * 1.05) {
            return true;
          }
        }
        if (isFloating && hasHighZ && rect.height >= 55 && rect.height <= vh * 0.45 && hasFakeCloseCross(el) && hasExternalLinksOnly(el)) {
          if (/\b(play|bonus|claim|spin|win|cash|deposit|withdraw|install|update\s+now|message|notification|alert)\b/i.test(text)) {
            return true;
          }
        }
      }

      return false;
    }

    function collapseNodeAndEmptyWrapper(el) {
      if (!el || hiddenNodes.has(el)) return;
      hiddenNodes.add(el);
      try {
        el.setAttribute("data-luma-ad-hidden", "1");
        el.style.setProperty("display", "none", "important");
        el.style.setProperty("height", "0", "important");
        el.style.setProperty("min-height", "0", "important");
        el.style.setProperty("max-height", "0", "important");
        el.style.setProperty("margin", "0", "important");
        el.style.setProperty("padding", "0", "important");
        el.style.setProperty("border", "0", "important");
        el.style.setProperty("visibility", "hidden", "important");
        el.style.setProperty("pointer-events", "none", "important");

        var parent = el.parentElement;
        if (parent && !isProtectedElement(parent) && !hiddenNodes.has(parent)) {
          var visibleChildren = 0;
          var kids = parent.children;
          for (var i = 0; i < kids.length; i++) {
            var k = kids[i];
            if (k !== el && !hiddenNodes.has(k) && k.tagName !== "SCRIPT" && k.tagName !== "STYLE") {
              var kStyle = window.getComputedStyle(k);
              if (kStyle && kStyle.display !== "none" && kStyle.visibility !== "hidden") {
                visibleChildren++;
              }
            }
          }
          var parentText = (parent.textContent || "").replace((el.textContent || ""), "").trim();
          if (visibleChildren === 0 && parentText.length === 0) {
            hiddenNodes.add(parent);
            parent.setAttribute("data-luma-ad-hidden", "1");
            parent.style.setProperty("display", "none", "important");
            parent.style.setProperty("height", "0", "important");
            parent.style.setProperty("min-height", "0", "important");
            parent.style.setProperty("margin", "0", "important");
            parent.style.setProperty("padding", "0", "important");
          }
        }

        if (reportedCount < 40) {
          reportedCount++;
          browser.runtime.sendMessage({
            type: "ad_blocked",
            pageUrl: window.location.href || "",
            blockedUrl: el.tagName === "IFRAME" ? (el.getAttribute("src") || "") : "",
            kind: "cosmetic"
          }).catch(function () {});
        }
      } catch (_) {}
    }

    var FAKE_TRAP_TEXT_RE = /\b(play\s+now|watch\s+hd|stream\s+now|fast\s+download|direct\s+download|download\s+now|start\s+download|hd\s+player|video\s+is\s+ready)\b/i;

    function neutralizeFakePlayOrDownloadTraps(el) {
      if (!adBlockEnabled || !el || el.nodeType !== 1 || hiddenNodes.has(el)) return false;
      if (isProtectedElement(el) || isRealPlayerControl(el)) return false;
      try {
        var tag = el.tagName;
        if (tag !== "A" && tag !== "DIV" && tag !== "SECTION" && tag !== "ASIDE") return false;
        var rect = el.getBoundingClientRect();
        if (rect.width < 90 || rect.height < 36 || rect.width > (window.innerWidth || 400) * 1.05 || rect.height > 460) {
          return false;
        }
        var href = tag === "A" ? resolveAnchorHref(el) : "";
        var hasAdDest = (href && isKnownAdUrl(href)) || containsAdLinkOrIframe(el);
        if (!hasAdDest) return false;
        var text = (el.textContent || "").trim();
        var hasFakeCue = (text.length > 0 && text.length <= 160 && FAKE_TRAP_TEXT_RE.test(text)) ||
          (text.length <= 40 && !!el.querySelector("img, svg"));
        if (hasFakeCue) {
          collapseNodeAndEmptyWrapper(el);
          return true;
        }
      } catch (_) {}
      return false;
    }

    function scanDomForAds(root) {
      if (!adBlockEnabled || !root || !document.body || isPlaybackSmoothMode()) return;
      try {
        var videos = document.querySelectorAll("video");
        for (var v = 0; v < videos.length && v < 8; v++) {
          neutralizePlayerClickOverlays(videos[v]);
        }
        var candidates = root.querySelectorAll
          ? root.querySelectorAll("iframe, div, aside, section, a, ins")
          : [];
        var maxScan = Math.min(candidates.length, 320);
        for (var i = 0; i < maxScan; i++) {
          var node = candidates[i];
          if (hiddenNodes.has(node)) continue;
          if (neutralizeFullPageTapTrap(node)) continue;
          if (neutralizeFakePlayOrDownloadTraps(node)) continue;
          if (isAdBannerOrFakeNotification(node)) {
            collapseNodeAndEmptyWrapper(node);
          }
        }
      } catch (_) {}
    }

    function scheduleAdScan() {
      if (!adBlockEnabled || scanTimer !== null || isPlaybackSmoothMode()) return;
      scanTimer = setTimeout(function () {
        scanTimer = null;
        if (!isPlaybackSmoothMode()) {
          scanDomForAds(document.body);
        }
      }, 240);
    }

    // =========================================================================
    // PART 3: PAGE SCROLL METRICS (for BUG 3 URL bar short-page protection)
    // =========================================================================

    var isDraggingMediaTarget = false;
    window.addEventListener("pointerdown", function (ev) {
      try {
        var t = ev && ev.target;
        isDraggingMediaTarget = !!(t && t.closest && t.closest(
          "video, audio, input[type='range'], [role='slider'], .plyr__progress, .vjs-progress-control, .jw-slider-time"
        ));
      } catch (_) {
        isDraggingMediaTarget = false;
      }
    }, { passive: true, capture: true });
    window.addEventListener("pointerup", function () { isDraggingMediaTarget = false; }, { passive: true, capture: true });
    window.addEventListener("pointercancel", function () { isDraggingMediaTarget = false; }, { passive: true, capture: true });

    var scrollMetricsTimer = null;
    function reportPageScrollMetrics() {
      if (isDocumentFullscreen()) return;
      try {
        var docEl = document.documentElement;
        var body = document.body;
        var scrollHeight = Math.max(
          docEl ? docEl.scrollHeight : 0,
          body ? body.scrollHeight : 0
        );
        var viewportHeight = window.innerHeight || (docEl ? docEl.clientHeight : 0) || 0;
        var scrollY = window.scrollY || (docEl ? docEl.scrollTop : 0) || 0;
        if (viewportHeight <= 0) return;
        var roundedY = Math.round(Math.max(0, scrollY));
        var lowerHref = (window.location.href || "").toLowerCase();
        browser.runtime.sendMessage({
          type: "page_scroll_metrics",
          pageUrl: window.location.href || "",
          scrollHeight: Math.round(scrollHeight),
          viewportHeight: Math.round(viewportHeight),
          scrollY: roundedY,
          atTop: roundedY <= 2,
          isShorts: lowerHref.indexOf("/shorts/") !== -1 || /\/shorts$/.test(lowerHref),
          isDraggingMedia: isDraggingMediaTarget
        }).catch(function () {});
      } catch (_) {}
    }

    function scheduleScrollMetrics() {
      if (isDocumentFullscreen() || scrollMetricsTimer !== null) return;
      scrollMetricsTimer = setTimeout(function () {
        scrollMetricsTimer = null;
        reportPageScrollMetrics();
      }, 220);
    }

    // =========================================================================
    // PART 4: FULLSCREEN VIDEO CAPABILITY BRIDGE, MAX AUDIO/VIDEO QUALITY & UNIVERSAL SEEK
    // =========================================================================

    var boundVideos = new WeakSet();
    var lastVideoStateSentAt = 0;
    var activeVideoRef = null;
    var manualQualityLocked = false;
    var manualQualityId = "";
    var adaptiveNoteText = "";
    var lastDropSampleAt = 0;
    var lastDroppedFrames = 0;
    var lastTotalFrames = 0;
    var recentStallTimestamps = [];
    var smoothPlaybackSinceAt = 0;
    var steppedDownByAdaptive = false;
    var initialMaxQualityApplied = new WeakSet();

    function pageWindow() {
      try {
        return window.wrappedJSObject || window;
      } catch (_) {
        return window;
      }
    }

    function querySelectorAllDeep(root, selector, maxDepth) {
      var results = [];
      var seen = new Set();
      function walk(node, depth) {
        if (!node || depth > maxDepth) return;
        try {
          if (node.querySelectorAll) {
            var found = node.querySelectorAll(selector);
            for (var i = 0; i < found.length; i++) {
              if (!seen.has(found[i])) {
                seen.add(found[i]);
                results.push(found[i]);
              }
            }
            var all = node.querySelectorAll("*");
            var limit = Math.min(all.length, 400);
            for (var j = 0; j < limit; j++) {
              var el = all[j];
              if (el && el.shadowRoot) {
                walk(el.shadowRoot, depth + 1);
              }
            }
          }
        } catch (_) {}
      }
      walk(root, 0);
      return results;
    }

    function findActiveVideoElement() {
      try {
        var fsEl = document.fullscreenElement || document.webkitFullscreenElement;
        if (fsEl) {
          if (fsEl.tagName === "VIDEO") return fsEl;
          var insideDeep = querySelectorAllDeep(fsEl, "video", 4);
          if (insideDeep.length > 0) {
            for (var f = 0; f < insideDeep.length; f++) {
              if (!insideDeep[f].paused && !insideDeep[f].ended) return insideDeep[f];
            }
            return insideDeep[0];
          }
        }
        if (activeVideoRef && activeVideoRef.isConnected) {
          return activeVideoRef;
        }
        var vids = querySelectorAllDeep(document, "video", 4);
        var best = null;
        var bestScore = -1;
        for (var i = 0; i < vids.length; i++) {
          var v = vids[i];
          var score = 0;
          if (!v.paused && !v.ended) score += 1000;
          if (v.readyState >= 2) score += 200;
          if (v.videoHeight > 0) score += 150;
          var r = v.getBoundingClientRect();
          score += Math.min(500, (r.width * r.height) / 1000);
          if (score > bestScore) {
            bestScore = score;
            best = v;
          }
        }
        return best;
      } catch (_) {
        return null;
      }
    }

    function detectPlayerBackend(video) {
      var win = pageWindow();
      try {
        // 1. hls.js attached directly, via Plyr/Artplayer/DPlayer, or on window
        var hls = (video && (video.hls || video._hls)) ||
          win.hls ||
          (win.player && (win.player.hls || (win.player.plugins && win.player.plugins.hls))) ||
          (win.dp && win.dp.plugins && win.dp.plugins.hls) ||
          (win.art && win.art.hls);
        if (hls && Array.isArray(hls.levels) && hls.levels.length >= 1) {
          return { kind: "hls", instance: hls };
        }
      } catch (_) {}
      try {
        // 2. Shaka Player
        var shakaPlayer = (video && (video.shakaPlayer || video._shaka)) ||
          (win.player && typeof win.player.getVariantTracks === "function" ? win.player : null) ||
          (win.shakaPlayer && typeof win.shakaPlayer.getVariantTracks === "function" ? win.shakaPlayer : null);
        if (shakaPlayer && typeof shakaPlayer.getVariantTracks === "function") {
          var vTracks = shakaPlayer.getVariantTracks();
          if (Array.isArray(vTracks) && vTracks.length >= 1) {
            return { kind: "shaka", instance: shakaPlayer };
          }
        }
      } catch (_) {}
      try {
        // 3. dash.js
        var dashPlayer = (video && (video.dashPlayer || video._dash)) ||
          (win.player && typeof win.player.getBitrateInfoListFor === "function" ? win.player : null) ||
          (win.dashPlayer && typeof win.dashPlayer.getBitrateInfoListFor === "function" ? win.dashPlayer : null);
        if (dashPlayer && typeof dashPlayer.getBitrateInfoListFor === "function") {
          var vList = dashPlayer.getBitrateInfoListFor("video") || [];
          if (vList.length >= 1) {
            return { kind: "dash", instance: dashPlayer };
          }
        }
      } catch (_) {}
      try {
        // 4. JW Player
        if (typeof win.jwplayer === "function") {
          var jw = win.jwplayer();
          if (jw && typeof jw.getQualityLevels === "function") {
            var qList = jw.getQualityLevels();
            if (Array.isArray(qList) && qList.length >= 2) {
              return { kind: "jw", instance: jw };
            }
          }
        }
      } catch (_) {}
      try {
        // 5. Video.js with qualityLevels plugin
        if (typeof win.videojs === "function" && win.videojs.getAllPlayers) {
          var players = win.videojs.getAllPlayers();
          for (var i = 0; i < players.length; i++) {
            var p = players[i];
            if (p && typeof p.qualityLevels === "function") {
              var ql = p.qualityLevels();
              if (ql && ql.length >= 2) {
                return { kind: "vjs", instance: p, levels: ql };
              }
            }
          }
        }
      } catch (_) {}
      try {
        // 6. Multiple explicit <source> tags with quality labels
        if (video) {
          var sources = video.querySelectorAll("source[src]");
          var labeled = [];
          for (var s = 0; s < sources.length; s++) {
            var lbl = sources[s].getAttribute("label") || sources[s].getAttribute("data-quality") || sources[s].getAttribute("size");
            if (lbl) labeled.push({ el: sources[s], label: String(lbl) });
          }
          if (labeled.length >= 2) {
            return { kind: "sources", items: labeled };
          }
        }
      } catch (_) {}
      return null;
    }

    function removeArtificialQualityCaps(video, backend) {
      try {
        if (!backend) return;
        if (backend.kind === "hls" && backend.instance) {
          var hls = backend.instance;
          if (hls.config) {
            // Never downscale video to small CSS box size or throttle bitrate artificially
            hls.config.capLevelToPlayerSize = false;
            hls.config.capLevelOnFPSDrop = false;
            hls.config.startLevel = -1;
            if (typeof hls.config.maxBufferLength === "number" && hls.config.maxBufferLength < 60) {
              hls.config.maxBufferLength = 60;
            }
          }
          if (typeof hls.autoLevelCapping === "number" && hls.autoLevelCapping >= 0 && !manualQualityLocked) {
            hls.autoLevelCapping = -1;
          }
        } else if (backend.kind === "shaka" && backend.instance && typeof backend.instance.configure === "function") {
          backend.instance.configure({
            abr: {
              restrictions: {
                maxWidth: Infinity,
                maxHeight: Infinity,
                maxBandwidth: Infinity
              }
            }
          });
        } else if (backend.kind === "dash" && backend.instance && typeof backend.instance.updateSettings === "function") {
          backend.instance.updateSettings({
            streaming: {
              abr: {
                limitBitrateByPortal: false,
                maxBitrate: { audio: -1, video: -1 }
              }
            }
          });
        }
      } catch (_) {}
    }

    function selectMaximumAudioQuality(video, backend) {
      try {
        if (backend && backend.kind === "hls" && backend.instance) {
          var hls = backend.instance;
          var aTracks = hls.audioTracks;
          if (Array.isArray(aTracks) && aTracks.length > 1) {
            var curIdx = typeof hls.audioTrack === "number" ? hls.audioTrack : 0;
            var curLang = (aTracks[curIdx] && aTracks[curIdx].lang) ? String(aTracks[curIdx].lang).toLowerCase() : "";
            var bestIdx = curIdx;
            var bestScore = -1;
            for (var i = 0; i < aTracks.length; i++) {
              var tr = aTracks[i];
              if (!tr) continue;
              var trLang = tr.lang ? String(tr.lang).toLowerCase() : "";
              if (curLang && trLang && trLang.split("-")[0] !== curLang.split("-")[0]) continue;
              var ch = parseInt(tr.channels || "2", 10) || 2;
              var bw = Number(tr.bitrate || tr.bandwidth || 0) || 0;
              var score = (ch >= 2 ? 10000000 : 0) + (ch * 100000) + bw;
              if (score > bestScore) {
                bestScore = score;
                bestIdx = i;
              }
            }
            if (bestIdx >= 0 && bestIdx !== curIdx) {
              hls.audioTrack = bestIdx;
            }
          }
        } else if (backend && backend.kind === "dash" && backend.instance) {
          var dash = backend.instance;
          var audioList = typeof dash.getBitrateInfoListFor === "function" ? dash.getBitrateInfoListFor("audio") : null;
          if (Array.isArray(audioList) && audioList.length > 1 && typeof dash.setQualityFor === "function") {
            var topAudioIdx = 0;
            var topAudioBitrate = -1;
            for (var d = 0; d < audioList.length; d++) {
              var abw = Number(audioList[d] && audioList[d].bitrate) || 0;
              if (abw >= topAudioBitrate) {
                topAudioBitrate = abw;
                topAudioIdx = d;
              }
            }
            dash.setQualityFor("audio", topAudioIdx, true);
          }
        } else if (backend && backend.kind === "shaka" && backend.instance) {
          var shaka = backend.instance;
          var variants = shaka.getVariantTracks() || [];
          var activeVar = variants.find(function (v) { return v.active; });
          if (activeVar && variants.length > 1) {
            var sameVideoHigherAudio = variants.filter(function (v) {
              return v.language === activeVar.language &&
                (v.height || 0) >= (activeVar.height || 0) &&
                ((v.channelsCount || 2) > (activeVar.channelsCount || 2) ||
                  (v.audioBandwidth || 0) > (activeVar.audioBandwidth || 0));
            });
            if (sameVideoHigherAudio.length > 0 && typeof shaka.selectVariantTrack === "function") {
              sameVideoHigherAudio.sort(function (a, b) {
                return ((b.channelsCount || 2) - (a.channelsCount || 2)) ||
                  ((b.audioBandwidth || 0) - (a.audioBandwidth || 0)) ||
                  ((b.bandwidth || 0) - (a.bandwidth || 0));
              });
              shaka.selectVariantTrack(sameVideoHigherAudio[0], false);
            }
          }
        }
      } catch (_) {}
    }

    function extractRealQualities(video) {
      var backend = detectPlayerBackend(video);
      if (!backend) {
        return { qualities: [], activeQualityId: "", backend: null };
      }
      var list = [];
      var activeId = "";
      try {
        if (backend.kind === "hls") {
          var hls = backend.instance;
          if (hls.levels.length < 2) {
            return { qualities: [], activeQualityId: "", backend: backend };
          }
          list.push({ id: "auto", label: "Auto", height: 0, bitrate: 0, isAuto: true });
          for (var i = 0; i < hls.levels.length; i++) {
            var lv = hls.levels[i];
            var h = lv && lv.height ? Number(lv.height) : 0;
            var bw = Number(lv && lv.bitrate) || 0;
            var lbl = h > 0 ? (h + "p") : ("Level " + (i + 1));
            list.push({ id: "hls:" + i, label: lbl, height: h, bitrate: bw, isAuto: false });
          }
          activeId = (hls.autoLevelEnabled || hls.currentLevel < 0) ? "auto" : ("hls:" + hls.currentLevel);
        } else if (backend.kind === "shaka") {
          var shaka = backend.instance;
          var tracks = shaka.getVariantTracks() || [];
          var uniqueByHeight = new Map();
          for (var st = 0; st < tracks.length; st++) {
            var tr = tracks[st];
            var sh = Number(tr && tr.height) || 0;
            var sbw = Number(tr && tr.bandwidth) || 0;
            var prev = uniqueByHeight.get(sh);
            if (!prev || sbw > (Number(prev.bandwidth) || 0)) {
              uniqueByHeight.set(sh, tr);
            }
          }
          if (uniqueByHeight.size >= 2) {
            list.push({ id: "auto", label: "Auto", height: 0, bitrate: 0, isAuto: true });
            uniqueByHeight.forEach(function (trItem, heightKey) {
              var sLbl = heightKey > 0 ? (heightKey + "p") : ("Track " + trItem.id);
              list.push({
                id: "shaka:" + trItem.id,
                label: sLbl,
                height: heightKey,
                bitrate: Number(trItem.bandwidth) || 0,
                isAuto: false
              });
              if (trItem.active) activeId = "shaka:" + trItem.id;
            });
            var cfg = typeof shaka.getConfiguration === "function" ? shaka.getConfiguration() : null;
            if (cfg && cfg.abr && cfg.abr.enabled) activeId = "auto";
          }
        } else if (backend.kind === "dash") {
          var dash = backend.instance;
          var dList = dash.getBitrateInfoListFor("video") || [];
          if (dList.length >= 2) {
            list.push({ id: "auto", label: "Auto", height: 0, bitrate: 0, isAuto: true });
            for (var di = 0; di < dList.length; di++) {
              var dv = dList[di];
              var dh = Number(dv && dv.height) || 0;
              var dbw = Number(dv && dv.bitrate) || 0;
              list.push({
                id: "dash:" + di,
                label: dh > 0 ? (dh + "p") : ("Level " + (di + 1)),
                height: dh,
                bitrate: dbw,
                isAuto: false
              });
            }
            var curD = typeof dash.getQualityFor === "function" ? dash.getQualityFor("video") : -1;
            activeId = manualQualityLocked && curD >= 0 ? ("dash:" + curD) : "auto";
          }
        } else if (backend.kind === "jw") {
          var jw = backend.instance;
          var qLevels = jw.getQualityLevels() || [];
          var curIdx = typeof jw.getCurrentQuality === "function" ? jw.getCurrentQuality() : 0;
          for (var j = 0; j < qLevels.length; j++) {
            var q = qLevels[j];
            var qLabel = (q && q.label) ? String(q.label) : (q && q.height ? (q.height + "p") : ("Quality " + j));
            var isAutoQ = qLabel.toLowerCase() === "auto" || (j === 0 && qLabel.toLowerCase().indexOf("auto") !== -1);
            list.push({ id: "jw:" + j, label: qLabel, height: Number(q && q.height) || 0, bitrate: Number(q && q.bitrate) || 0, isAuto: isAutoQ });
          }
          activeId = "jw:" + curIdx;
        } else if (backend.kind === "vjs") {
          var ql = backend.levels;
          list.push({ id: "auto", label: "Auto", height: 0, bitrate: 0, isAuto: true });
          var enabledCount = 0;
          var singleEnabledIdx = -1;
          for (var k = 0; k < ql.length; k++) {
            var item = ql[k];
            var vh = Number(item && item.height) || 0;
            var vbw = Number(item && item.bitrate) || 0;
            var vLabel = vh > 0 ? (vh + "p") : ("Track " + (k + 1));
            list.push({ id: "vjs:" + k, label: vLabel, height: vh, bitrate: vbw, isAuto: false });
            if (item && item.enabled) {
              enabledCount++;
              singleEnabledIdx = k;
            }
          }
          activeId = (enabledCount === 1 && singleEnabledIdx >= 0) ? ("vjs:" + singleEnabledIdx) : "auto";
        } else if (backend.kind === "sources") {
          var curSrc = video.currentSrc || video.src || "";
          for (var m = 0; m < backend.items.length; m++) {
            var it = backend.items[m];
            var numH = parseInt(it.label, 10) || 0;
            var normLabel = /^\d+$/.test(it.label.trim()) ? (it.label.trim() + "p") : it.label.trim();
            list.push({ id: "src:" + m, label: normLabel, height: numH, bitrate: 0, isAuto: false });
            if (curSrc && it.el.src && curSrc === it.el.src) {
              activeId = "src:" + m;
            }
          }
          if (!activeId && list.length > 0) activeId = list[0].id;
        }
      } catch (_) {
        return { qualities: [], activeQualityId: "", backend: null };
      }
      return { qualities: list, activeQualityId: activeId, backend: backend };
    }

    function applyQualitySelection(video, qualityId, fromAdaptive) {
      var info = extractRealQualities(video);
      var backend = info.backend;
      if (!backend || !qualityId) return false;
      try {
        if (!fromAdaptive) {
          manualQualityLocked = qualityId !== "auto";
          manualQualityId = manualQualityLocked ? qualityId : "";
          adaptiveNoteText = "";
        }
        removeArtificialQualityCaps(video, backend);
        selectMaximumAudioQuality(video, backend);
        if (backend.kind === "hls") {
          var hls = backend.instance;
          if (qualityId === "auto") {
            hls.autoLevelCapping = -1;
            hls.nextLevel = -1;
            hls.currentLevel = -1;
            return true;
          }
          var hlsIdx = parseInt(qualityId.replace("hls:", ""), 10);
          if (!isNaN(hlsIdx) && hlsIdx >= 0 && hlsIdx < hls.levels.length) {
            hls.nextLevel = hlsIdx;
            hls.currentLevel = hlsIdx;
            return true;
          }
        } else if (backend.kind === "shaka") {
          var shaka = backend.instance;
          if (qualityId === "auto") {
            shaka.configure({ abr: { enabled: true } });
            return true;
          }
          var targetId = parseInt(qualityId.replace("shaka:", ""), 10);
          var vTracks = shaka.getVariantTracks() || [];
          var matched = vTracks.find(function (t) { return t.id === targetId; });
          if (matched) {
            shaka.configure({ abr: { enabled: false } });
            shaka.selectVariantTrack(matched, false);
            return true;
          }
        } else if (backend.kind === "dash") {
          var dash = backend.instance;
          if (qualityId === "auto") {
            if (typeof dash.updateSettings === "function") {
              dash.updateSettings({ streaming: { abr: { autoSwitchBitrate: { video: true } } } });
            }
            return true;
          }
          var dIdx = parseInt(qualityId.replace("dash:", ""), 10);
          if (!isNaN(dIdx) && dIdx >= 0) {
            if (typeof dash.updateSettings === "function") {
              dash.updateSettings({ streaming: { abr: { autoSwitchBitrate: { video: false } } } });
            }
            if (typeof dash.setQualityFor === "function") {
              dash.setQualityFor("video", dIdx, true);
              return true;
            }
          }
        } else if (backend.kind === "jw") {
          var jwIdx = parseInt(qualityId.replace("jw:", ""), 10);
          if (!isNaN(jwIdx) && typeof backend.instance.setCurrentQuality === "function") {
            backend.instance.setCurrentQuality(jwIdx);
            return true;
          }
        } else if (backend.kind === "vjs") {
          var ql = backend.levels;
          if (qualityId === "auto") {
            for (var i = 0; i < ql.length; i++) ql[i].enabled = true;
            return true;
          }
          var vjsIdx = parseInt(qualityId.replace("vjs:", ""), 10);
          if (!isNaN(vjsIdx) && vjsIdx >= 0 && vjsIdx < ql.length) {
            for (var j = 0; j < ql.length; j++) ql[j].enabled = (j === vjsIdx);
            return true;
          }
        } else if (backend.kind === "sources") {
          var srcIdx = parseInt(qualityId.replace("src:", ""), 10);
          if (!isNaN(srcIdx) && backend.items[srcIdx]) {
            var targetSrc = backend.items[srcIdx].el.src;
            if (targetSrc && targetSrc !== video.currentSrc) {
              var savedTime = Number.isFinite(video.currentTime) ? video.currentTime : 0;
              var wasPlaying = !video.paused;
              var savedRate = video.playbackRate || 1.0;
              video.src = targetSrc;
              video.addEventListener("loadedmetadata", function () {
                try {
                  if (savedTime > 0 && Number.isFinite(video.duration)) {
                    video.currentTime = Math.min(savedTime, video.duration);
                  }
                  video.playbackRate = savedRate;
                  if (wasPlaying) video.play().catch(function () {});
                } catch (_) {}
              }, { once: true });
              return true;
            }
          }
        }
      } catch (_) {}
      return false;
    }

    function preferInitialMaximumQuality(video) {
      if (!video || manualQualityLocked || initialMaxQualityApplied.has(video)) return;
      var info = extractRealQualities(video);
      if (!info.backend) return;
      initialMaxQualityApplied.add(video);
      removeArtificialQualityCaps(video, info.backend);
      selectMaximumAudioQuality(video, info.backend);
      // Prefer highest sustainable rendition on initial start (never artificially cap low)
      var ranked = info.qualities
        .filter(function (q) { return !q.isAuto && q.height > 0; })
        .sort(function (a, b) { return (a.height - b.height) || ((a.bitrate || 0) - (b.bitrate || 0)); });
      if (ranked.length >= 2) {
        var top = ranked[ranked.length - 1];
        if (info.backend.kind === "hls" && info.backend.instance) {
          var hls = info.backend.instance;
          var topIdx = parseInt(top.id.replace("hls:", ""), 10);
          if (!isNaN(topIdx) && hls.currentLevel < topIdx) {
            hls.nextLevel = topIdx;
          }
        } else if (info.backend.kind !== "sources") {
          applyQualitySelection(video, top.id, true);
        }
      }
    }

    function getBufferedAheadSeconds(video) {
      try {
        var ct = Number.isFinite(video.currentTime) ? video.currentTime : 0;
        if (video.buffered && video.buffered.length > 0) {
          for (var b = 0; b < video.buffered.length; b++) {
            var bs = video.buffered.start(b);
            var be = video.buffered.end(b);
            if (ct >= bs - 0.5 && ct <= be + 0.5) {
              return Math.max(0, be - ct);
            }
          }
        }
      } catch (_) {}
      return 0;
    }

    function stepAdaptiveQuality(video, direction, isEmergency) {
      if (manualQualityLocked && !isEmergency) return;
      var info = extractRealQualities(video);
      if (!info.backend || info.qualities.length < 2) return;
      var ranked = info.qualities
        .filter(function (q) { return !q.isAuto && q.height > 0; })
        .sort(function (a, b) { return (a.height - b.height) || ((a.bitrate || 0) - (b.bitrate || 0)); });
      if (ranked.length < 2) return;

      var currentHeight = video.videoHeight || 0;
      var curPos = -1;
      for (var i = 0; i < ranked.length; i++) {
        if (ranked[i].id === info.activeQualityId || (currentHeight > 0 && ranked[i].height === currentHeight)) {
          curPos = i;
          break;
        }
      }
      if (curPos === -1) {
        curPos = direction > 0 ? 0 : (ranked.length - 1);
      }
      var nextPos = curPos + direction;
      if (nextPos < 0 || nextPos >= ranked.length) return;
      var target = ranked[nextPos];
      if (applyQualitySelection(video, target.id, true)) {
        if (direction < 0) {
          steppedDownByAdaptive = true;
          smoothPlaybackSinceAt = Date.now();
          adaptiveNoteText = "Adapted to " + target.label + " for smooth playback";
        } else {
          adaptiveNoteText = nextPos === ranked.length - 1
            ? ("Maximum quality " + target.label)
            : ("Upgraded to " + target.label);
          if (nextPos === ranked.length - 1) steppedDownByAdaptive = false;
        }
        emitVideoState(video, true);
      }
    }

    function evaluateAdaptiveHealth(video) {
      if (!video || video.paused || video.ended) return;
      var now = Date.now();
      if (now - lastDropSampleAt < 4000) return;
      try {
        var backend = detectPlayerBackend(video);
        if (backend) {
          removeArtificialQualityCaps(video, backend);
          selectMaximumAudioQuality(video, backend);
        }
        if (typeof video.getVideoPlaybackQuality === "function") {
          var q = video.getVideoPlaybackQuality();
          var dropped = Number(q.droppedVideoFrames) || 0;
          var total = Number(q.totalVideoFrames) || 0;
          if (lastDropSampleAt > 0 && total > lastTotalFrames) {
            var dDropped = dropped - lastDroppedFrames;
            var dTotal = total - lastTotalFrames;
            if (dTotal >= 20) {
              var dropRatio = dDropped / dTotal;
              var bufAhead = getBufferedAheadSeconds(video);
              if (manualQualityLocked) {
                // Hold manual user selection unless severe stalls/drops threaten playback.
                if (dropRatio >= 0.25 && recentStallTimestamps.length >= 2) {
                  stepAdaptiveQuality(video, -1, true);
                }
              } else if (dropRatio >= 0.12) {
                stepAdaptiveQuality(video, -1, false);
              } else if (
                dropRatio <= 0.025 &&
                bufAhead >= 4.5 &&
                recentStallTimestamps.length === 0 &&
                (now - smoothPlaybackSinceAt) >= 4000
              ) {
                // Actively climb toward maximum sustainable quality (even from initial low start).
                stepAdaptiveQuality(video, 1, false);
                smoothPlaybackSinceAt = now;
              }
            }
          }
          lastDroppedFrames = dropped;
          lastTotalFrames = total;
          lastDropSampleAt = now;
        }
      } catch (_) {}
    }

    function resolveSeekRange(video) {
      var duration = Number.isFinite(video.duration) && video.duration > 0 ? video.duration : -1;
      var seekStart = 0;
      var seekEnd = duration;
      var canSeek = false;
      try {
        if (video.seekable && video.seekable.length > 0) {
          var sStart = video.seekable.start(0);
          var sEnd = video.seekable.end(video.seekable.length - 1);
          if (Number.isFinite(sStart) && Number.isFinite(sEnd) && (sEnd - sStart) > 1.0) {
            seekStart = Math.max(0, sStart);
            seekEnd = sEnd;
            if (duration <= 0 && sEnd > 1.0 && sEnd < 86400) {
              duration = sEnd;
            }
            canSeek = true;
          }
        }
      } catch (_) {}
      // Some HLS/MP4 players expose finite duration before seekable populates completely.
      if (!canSeek && duration > 1.0 && video.readyState >= 1) {
        seekStart = 0;
        seekEnd = duration;
        canSeek = true;
      }
      var isLive = duration <= 0 || video.duration === Infinity;
      if (isLive && !(seekEnd > seekStart + 1.0 && seekEnd < 86400)) {
        canSeek = false;
      }
      return {
        duration: duration,
        seekStart: seekStart,
        seekEnd: seekEnd > seekStart ? seekEnd : Math.max(0, duration),
        canSeek: canSeek && !isLive,
        isLive: isLive
      };
    }

    function performRealSeek(video, targetSec) {
      if (!video || typeof targetSec !== "number" || !Number.isFinite(targetSec)) {
        return { handled: false, currentTime: 0 };
      }
      var range = resolveSeekRange(video);
      if (!range.canSeek || range.seekEnd <= range.seekStart) {
        return { handled: false, currentTime: Number(video.currentTime) || 0 };
      }
      var clamped = Math.max(range.seekStart, Math.min(range.seekEnd, targetSec));
      var win = pageWindow();
      var invokedApi = false;

      // 1. Try player-native seek APIs first so custom UI & ABR buffers stay in sync.
      try {
        if (typeof win.jwplayer === "function") {
          var jw = win.jwplayer();
          if (jw && typeof jw.seek === "function") {
            jw.seek(clamped);
            invokedApi = true;
          }
        }
      } catch (_) {}

      if (!invokedApi) {
        try {
          if (typeof win.videojs === "function" && win.videojs.getAllPlayers) {
            var vjsPlayers = win.videojs.getAllPlayers();
            for (var i = 0; i < vjsPlayers.length; i++) {
              var vp = vjsPlayers[i];
              if (vp && typeof vp.currentTime === "function") {
                vp.currentTime(clamped);
                invokedApi = true;
                break;
              }
            }
          }
        } catch (_) {}
      }

      if (!invokedApi) {
        try {
          if (win.player && typeof win.player.seek === "function") {
            win.player.seek(clamped);
            invokedApi = true;
          } else if (win.dp && typeof win.dp.seek === "function") {
            win.dp.seek(clamped);
            invokedApi = true;
          } else if (win.art && typeof win.art.seek === "number") {
            win.art.seek = clamped;
            invokedApi = true;
          } else if (win.dashPlayer && typeof win.dashPlayer.seek === "function") {
            win.dashPlayer.seek(clamped);
            invokedApi = true;
          }
        } catch (_) {}
      }

      // 2. Directly seek the underlying <video> element if player API wasn't used or didn't move it.
      try {
        var beforeTime = Number(video.currentTime) || 0;
        if (!invokedApi || Math.abs(beforeTime - clamped) > 0.75) {
          video.currentTime = clamped;
        }
      } catch (_) {
        try {
          if (typeof video.fastSeek === "function") {
            video.fastSeek(clamped);
          }
        } catch (_) {}
      }

      // 3. Emit confirmed position when 'seeked' fires (never fake permanently if seek fails).
      try {
        var onSeeked = function () {
          emitVideoState(video, true, true);
        };
        video.addEventListener("seeked", onSeeked, { once: true });
      } catch (_) {}

      return { handled: true, currentTime: Number(video.currentTime) || clamped };
    }

    function findPlaylistControl(dir) {
      try {
        var win = pageWindow();
        if (typeof win.jwplayer === "function") {
          var jw = win.jwplayer();
          if (jw && typeof jw.getPlaylist === "function") {
            var pl = jw.getPlaylist();
            var idx = typeof jw.getPlaylistIndex === "function" ? jw.getPlaylistIndex() : 0;
            if (Array.isArray(pl) && pl.length > 1) {
              if (dir === "next" && idx < pl.length - 1) {
                return function () { jw.playlistItem(idx + 1); };
              }
              if (dir === "prev" && idx > 0) {
                return function () { jw.playlistItem(idx - 1); };
              }
            }
          }
        }
        var selector = dir === "next"
          ? "a[rel='next'], button.vjs-next-button, .jw-icon-next"
          : "a[rel='prev'], button.vjs-prev-button, .jw-icon-prev";
        var el = document.querySelector(selector);
        if (el) {
          return function () { el.click(); };
        }
      } catch (_) {}
      return null;
    }

    function emitVideoState(video, force, seekConfirmed) {
      try {
        var now = Date.now();
        if (!force && now - lastVideoStateSentAt < 320) return;
        lastVideoStateSentAt = now;

        if (!video) {
          browser.runtime.sendMessage({
            type: "video_state",
            pageUrl: window.location.href || "",
            isTopFrame: window === window.top,
            hasVideo: false
          }).catch(function () {});
          return;
        }

        var range = resolveSeekRange(video);
        var duration = range.duration;
        var currentTime = Number.isFinite(video.currentTime) ? video.currentTime : 0;
        var isLive = range.isLive;
        var canSeek = range.canSeek;

        var bufferedEnd = 0;
        if (video.buffered && video.buffered.length > 0) {
          try {
            for (var b = 0; b < video.buffered.length; b++) {
              var bStart = video.buffered.start(b);
              var bEnd = video.buffered.end(b);
              if (currentTime >= bStart - 0.5 && currentTime <= bEnd + 0.5) {
                bufferedEnd = bEnd;
                break;
              }
              if (bEnd > bufferedEnd) bufferedEnd = bEnd;
            }
          } catch (_) {}
        }

        var qInfo = extractRealQualities(video);
        var hasNext = !!findPlaylistControl("next");
        var hasPrev = !!findPlaylistControl("prev");

        browser.runtime.sendMessage({
          type: "video_state",
          pageUrl: window.location.href || "",
          isTopFrame: window === window.top,
          title: document.title || "",
          hasVideo: true,
          paused: !!video.paused,
          buffering: video.readyState < 3 && !video.paused && !video.ended,
          isLive: isLive,
          currentTime: currentTime,
          duration: duration,
          bufferedEnd: bufferedEnd,
          canSeek: canSeek,
          canChangeRate: !isLive && typeof video.playbackRate === "number",
          playbackRate: Number(video.playbackRate) || 1.0,
          qualities: qInfo.qualities,
          activeQualityId: qInfo.activeQualityId,
          adaptiveNote: adaptiveNoteText,
          hasNext: hasNext,
          hasPrevious: hasPrev,
          seekConfirmed: !!seekConfirmed
        }).catch(function () {});
      } catch (_) {}
    }

    // =========================================================================
    // PART 4B: PROVABLY-SAFE IN-VIDEO AD SKIPPER & PLAYER OVERLAY HIDER (BUG 9)
    // =========================================================================

    var skippedAdSources = new Set();
    var adMutedRestoreMap = new WeakMap();
    var PLAYER_AD_STATE_SELECTOR = ".vjs-ad-playing, .vjs-ad-loading, .jw-flag-ads, .jw-state-ad, .plyr--ad, .ima-ad-container, .ad-showing, .ad-interrupting, .fp_ad_playing, .kt-ad-playing, .vast-playing, [class*='preroll-playing'], [class*='midroll-playing'], [class*='video-ad-playing'], [data-ad-playing='true'], [data-ad-break='true']";
    var PLAYER_SKIP_BTN_SELECTOR = ".vjs-skip-ad-button, .jw-skip, .ima-skip-button, .videoAdUiSkipButton, .fp_skip, .kt-skip, .skip_ad, .skip-btn, .skip-button, .btn-skip, [data-skip-ad], [class*='skip-ad'], [class*='skipAd'], [class*='skip_ad'], [id*='skip-ad'], [id*='skip_ad']";
    var PLAYER_AD_OVERLAY_SELECTOR = ".vjs-pause-ad, .jw-pause-ad, [class*='pause-ad'], [class*='pause_ad'], [id*='pause-ad'], .vjs-ad-overlay, .jw-ad-overlay, .ima-overlay, .player-ad-banner, .video-ad-overlay, .video-ads-overlay, .fp_ad_overlay, .kt-ad-overlay, .vast-overlay, [class*='video-ad-overlay'], [class*='preroll-overlay'], [class*='midroll-overlay'], [class*='spot-ad'], [class*='belowvid'], [data-ad-break], .jw-plugin-googima, .vjs-ima-ad-container, .ad-overlay-container";
    var SUBTITLE_OR_CONTROL_RE = /(?:caption|subtitle|text-track|vjs-control|jw-controlbar|plyr__controls|shaka-controls|fp_controls|fp_progress|kt-control|timebar|time-bar|seekbar|seek-bar|scrubber|timeline|buffer|player-bar|control-bar|controlbar|duration|current-time|seek|progress|volume|fullscreen|play-control|slider)/i;

    function findPlayerContainerForVideo(video) {
      if (!video) return null;
      var cur = video.parentElement;
      var depth = 0;
      while (cur && cur.nodeType === 1 && depth < 6) {
        var cls = ((typeof cur.className === "string" ? cur.className : "") + " " + (cur.id || "")).toLowerCase();
        if (PLAYER_CLASS_RE.test(cls) || /\bplayer\b/.test(cls) || (cur.matches && cur.matches(PLAYER_AD_STATE_SELECTOR))) {
          return cur;
        }
        cur = cur.parentElement;
        depth++;
      }
      return video.parentElement;
    }

    function isProvableVideoAd(video, container) {
      if (!video) return false;
      var src = video.currentSrc || video.src || "";
      if (src && isKnownVideoAdUrl(src)) return true;
      try {
        if (container && container.matches && container.matches(PLAYER_AD_STATE_SELECTOR)) {
          return true;
        }
        var cur = video.parentElement;
        var depth = 0;
        while (cur && cur.nodeType === 1 && depth < 5) {
          if (cur.matches && cur.matches(PLAYER_AD_STATE_SELECTOR)) return true;
          cur = cur.parentElement;
          depth++;
        }
      } catch (_) {}
      return false;
    }

    function hidePlayerAdOverlays(video) {
      if (!adBlockEnabled || !video) return;
      var container = findPlayerContainerForVideo(video);
      if (!container || !container.querySelectorAll) return;
      try {
        var overlays = container.querySelectorAll(PLAYER_AD_OVERLAY_SELECTOR);
        for (var i = 0; i < overlays.length && i < 12; i++) {
          var ov = overlays[i];
          if (!ov || hiddenNodes.has(ov) || ov === video || ov.contains(video)) continue;
          var cls = ((typeof ov.className === "string" ? ov.className : "") + " " + (ov.id || "")).toLowerCase();
          if (SUBTITLE_OR_CONTROL_RE.test(cls)) continue;
          if (ov.querySelector("video, track, .vjs-text-track-display, .jw-captions, .plyr__captions")) continue;
          hiddenNodes.add(ov);
          ov.setAttribute("data-luma-video-ad-overlay-hidden", "1");
          ov.style.setProperty("display", "none", "important");
          ov.style.setProperty("pointer-events", "none", "important");
        }
      } catch (_) {}
    }

    function restoreMutedAfterAdIfNeeded(video) {
      if (!video || !adMutedRestoreMap.has(video)) return;
      try {
        var prevMuted = adMutedRestoreMap.get(video);
        adMutedRestoreMap.delete(video);
        video.muted = !!prevMuted;
      } catch (_) {}
    }

    function tryClickPlayerSkipButton(container) {
      if (!container || !container.querySelectorAll) return false;
      try {
        var buttons = container.querySelectorAll(PLAYER_SKIP_BTN_SELECTOR + ", button, a[role='button'], div[role='button'], span[role='button']");
        var limit = Math.min(buttons.length, 32);
        for (var i = 0; i < limit; i++) {
          var btn = buttons[i];
          if (!btn || btn.disabled || btn.getAttribute("aria-disabled") === "true") continue;
          var matchesSel = btn.matches && btn.matches(PLAYER_SKIP_BTN_SELECTOR);
          var txt = (btn.textContent || "").trim();
          var matchesText = /^skip(?:\s+(?:ads?|video|now))?$/i.test(txt);
          if (!matchesSel && !matchesText) continue;
          if (/skip\s+in\s*\d+/i.test(txt) || /\b\d+\s*s\b/i.test(txt) && /skip/i.test(txt)) continue;
          var style = window.getComputedStyle(btn);
          if (!style || style.display === "none" || style.visibility === "hidden" || style.pointerEvents === "none") continue;
          var r = btn.getBoundingClientRect();
          if (r.width >= 16 && r.height >= 12) {
            btn.click();
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function isMainVideoElementAlongsideAdVideo(video, container) {
      if (!container || !container.querySelectorAll) return false;
      var vids = container.querySelectorAll("video");
      if (vids.length < 2) return false;
      var src = video.currentSrc || video.src || "";
      if (src && isKnownVideoAdUrl(src)) return false;
      for (var i = 0; i < vids.length; i++) {
        var other = vids[i];
        if (other === video) continue;
        var oSrc = other.currentSrc || other.src || "";
        if (oSrc && isKnownVideoAdUrl(oSrc)) return true;
      }
      return false;
    }

    function trySafeSkipInVideoAd(video) {
      if (!adBlockEnabled || !video) return;
      try {
        hidePlayerAdOverlays(video);
        var container = findPlayerContainerForVideo(video);
        if (tryClickPlayerSkipButton(container)) {
          return;
        }
        if (isMainVideoElementAlongsideAdVideo(video, container)) {
          restoreMutedAfterAdIfNeeded(video);
          return;
        }
        if (!isProvableVideoAd(video, container)) {
          restoreMutedAfterAdIfNeeded(video);
          return;
        }
        var duration = video.duration;
        if (!Number.isFinite(duration) || duration <= 0.5 || duration > 120) {
          return;
        }
        var adKey = (video.currentSrc || video.src || "") + "|" + Math.round(duration);
        if (skippedAdSources.has(adKey)) return;
        skippedAdSources.add(adKey);
        if (!adMutedRestoreMap.has(video)) {
          adMutedRestoreMap.set(video, !!video.muted);
        }
        video.muted = true;
        var targetEnd = Math.max(0, duration - 0.15);
        if (video.currentTime < targetEnd - 0.25) {
          video.currentTime = targetEnd;
        }
      } catch (_) {}
    }

    var inlineReflowHinted = new WeakSet();
    var INLINE_CONTROL_BAR_SEL = ".vjs-control-bar, .jw-controlbar, .plyr__controls, .shaka-controls-container, .fp_controls, .kt-controls, .dplayer-controller, .art-bottom, .fluid_controls_container, [class*='timebar'], [class*='time-bar'], [class*='seekbar'], [class*='seek-bar'], [class*='control-bar'], [class*='controlbar']";

    function isDecorativeBackgroundVideo(video) {
      if (!video) return true;
      try {
        if (video.hasAttribute("loop") && video.hasAttribute("muted") && video.hasAttribute("autoplay") && !video.hasAttribute("controls")) {
          var dur = video.duration;
          if (!Number.isFinite(dur) || dur <= 20) return true;
        }
        var rect = video.getBoundingClientRect();
        if (rect.width > 0 && rect.height > 0 && (rect.width < 120 || rect.height < 80)) {
          return true;
        }
      } catch (_) {}
      return false;
    }

    function ensureInlineVideoTimebarVisible(video) {
      if (!video || video.tagName !== "VIDEO" || isDocumentFullscreen()) return;
      try {
        var host = (window.location.hostname || "").toLowerCase();
        // YouTube & YouTube Music manage their own native mobile/music players.
        if (host.indexOf("youtube.com") !== -1 || host.indexOf("youtube-nocookie.com") !== -1) return;
        if (isDecorativeBackgroundVideo(video)) return;

        var container = findPlayerContainerForVideo(video);
        if (container && container.matches && container.matches(PLAYER_AD_STATE_SELECTOR)) return;

        var customBar = container && container.querySelector ? container.querySelector(INLINE_CONTROL_BAR_SEL) : null;
        if (customBar) {
          var cs = window.getComputedStyle(customBar);
          var rect = customBar.getBoundingClientRect();
          var collapsed = (cs.opacity === "0" || cs.visibility === "hidden" || rect.height === 0);
          if (collapsed && !customBar.hasAttribute("data-luma-inline-bar")) {
            customBar.setAttribute("data-luma-inline-bar", "1");
            customBar.style.setProperty("visibility", "visible", "important");
            customBar.style.setProperty("opacity", "1", "important");
            customBar.style.setProperty("pointer-events", "auto", "important");
            if (cs.display === "none") {
              customBar.style.setProperty("display", "flex", "important");
            }
          }
          // Trigger one resize reflow per inline video so custom players compute seekbar width immediately.
          if (!inlineReflowHinted.has(video) && rect.height <= 1) {
            inlineReflowHinted.add(video);
            try { window.dispatchEvent(new Event("resize")); } catch (_) {}
          }
        } else if (!video.hasAttribute("controls")) {
          // No custom player controls found: expose native inline controls without creating duplicates.
          video.controls = true;
          video.setAttribute("data-luma-inline-controls", "1");
        }
      } catch (_) {}
    }

    function bindVideoElement(video) {
      if (!video || boundVideos.has(video)) return;
      boundVideos.add(video);
      neutralizePlayerClickOverlays(video);
      hidePlayerAdOverlays(video);
      ensureInlineVideoTimebarVisible(video);

      video.addEventListener("loadedmetadata", function () {
        ensureInlineVideoTimebarVisible(video);
        preferInitialMaximumQuality(video);
        trySafeSkipInVideoAd(video);
        if (isDocumentFullscreen()) emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("canplay", function () {
        ensureInlineVideoTimebarVisible(video);
        trySafeSkipInVideoAd(video);
      }, { passive: true });

      video.addEventListener("play", function () {
        activeVideoRef = video;
        videoPlayingCount = Math.max(1, videoPlayingCount + 1);
        smoothPlaybackSinceAt = Date.now();
        pauseCosmeticWorkForPlayback();
        ensureInlineVideoTimebarVisible(video);
        preferInitialMaximumQuality(video);
        trySafeSkipInVideoAd(video);
        emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("playing", function () {
        activeVideoRef = video;
        pauseCosmeticWorkForPlayback();
        ensureInlineVideoTimebarVisible(video);
        preferInitialMaximumQuality(video);
        trySafeSkipInVideoAd(video);
        emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("pause", function () {
        videoPlayingCount = Math.max(0, videoPlayingCount - 1);
        hidePlayerAdOverlays(video);
        emitVideoState(video, true);
        resumeCosmeticWorkIfIdle();
      }, { passive: true });

      video.addEventListener("ended", function () {
        videoPlayingCount = Math.max(0, videoPlayingCount - 1);
        restoreMutedAfterAdIfNeeded(video);
        emitVideoState(video, true);
        resumeCosmeticWorkIfIdle();
      }, { passive: true });

      video.addEventListener("waiting", function () {
        var now = Date.now();
        recentStallTimestamps = recentStallTimestamps.filter(function (ts) { return now - ts < 12000; });
        recentStallTimestamps.push(now);
        if (!manualQualityLocked && recentStallTimestamps.length >= 2) {
          recentStallTimestamps = [];
          stepAdaptiveQuality(video, -1, false);
        } else if (manualQualityLocked && recentStallTimestamps.length >= 4) {
          recentStallTimestamps = [];
          stepAdaptiveQuality(video, -1, true);
        }
        emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("seeked", function () {
        if (isDocumentFullscreen()) emitVideoState(video, true, true);
      }, { passive: true });

      video.addEventListener("timeupdate", function () {
        trySafeSkipInVideoAd(video);
        if (isDocumentFullscreen()) {
          emitVideoState(video, false);
        }
        evaluateAdaptiveHealth(video);
      }, { passive: true });

      video.addEventListener("durationchange", function () {
        trySafeSkipInVideoAd(video);
        if (isDocumentFullscreen()) emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("ratechange", function () {
        if (isDocumentFullscreen()) emitVideoState(video, true);
      }, { passive: true });

      video.addEventListener("progress", function () {
        if (isDocumentFullscreen()) emitVideoState(video, false);
      }, { passive: true });

      bindInlineDoubleTapSeek(video);
    }

    // Inline (non-fullscreen) video double-tap left/right +/-10s seek with accumulation
    // and strict capability detection. Never interferes with single-tap controls, scrolling, or pinch zoom.
    var inlineSeekHudEl = null;
    var inlineSeekHudTimer = null;
    var inlineBurstSide = 0;
    var inlineBurstSec = 0;
    var inlineBurstExpiresAt = 0;

    function hideInlineSeekHud() {
      if (inlineSeekHudTimer !== null) {
        clearTimeout(inlineSeekHudTimer);
        inlineSeekHudTimer = null;
      }
      if (inlineSeekHudEl && inlineSeekHudEl.parentNode) {
        inlineSeekHudEl.parentNode.removeChild(inlineSeekHudEl);
      }
      inlineSeekHudEl = null;
      inlineBurstSide = 0;
      inlineBurstSec = 0;
    }

    function showInlineSeekHud(video, side, burstSec) {
      try {
        var rect = video.getBoundingClientRect();
        if (rect.width < 120 || rect.height < 80) return;
        if (!inlineSeekHudEl) {
          inlineSeekHudEl = document.createElement("div");
          inlineSeekHudEl.setAttribute("data-luma-seek-hud", "1");
          inlineSeekHudEl.style.cssText = [
            "position:fixed",
            "z-index:2147483645",
            "pointer-events:none",
            "padding:8px 14px",
            "border-radius:999px",
            "background:rgba(10,14,24,0.82)",
            "color:#FFFFFF",
            "font-family:system-ui,-apple-system,sans-serif",
            "font-size:13px",
            "font-weight:600",
            "letter-spacing:0.2px",
            "box-shadow:0 4px 14px rgba(0,0,0,0.45)",
            "transform:translate(-50%,-50%)",
            "transition:opacity 140ms ease"
          ].join(";");
          document.body.appendChild(inlineSeekHudEl);
        }
        var x = side < 0 ? (rect.left + rect.width * 0.22) : (rect.left + rect.width * 0.78);
        var y = rect.top + rect.height * 0.5;
        inlineSeekHudEl.style.left = Math.round(x) + "px";
        inlineSeekHudEl.style.top = Math.round(y) + "px";
        inlineSeekHudEl.style.opacity = "1";
        inlineSeekHudEl.textContent = side < 0 ? ("\u21BA -" + burstSec + "s") : ("+" + burstSec + "s \u21BB");
        if (inlineSeekHudTimer !== null) clearTimeout(inlineSeekHudTimer);
        inlineSeekHudTimer = setTimeout(function () {
          hideInlineSeekHud();
        }, 700);
      } catch (_) {}
    }

    function bindInlineDoubleTapSeek(video) {
      if (!video || video.getAttribute("data-luma-inline-dtap") === "1") return;
      try {
        video.setAttribute("data-luma-inline-dtap", "1");
        var touchStartX = 0;
        var touchStartY = 0;
        var touchMoved = false;
        var lastTapAt = 0;
        var lastTapX = 0;
        var lastTapY = 0;
        var lastTapSide = 0;

        video.addEventListener("touchstart", function (e) {
          if (isDocumentFullscreen() || !e.touches || e.touches.length !== 1) {
            touchMoved = true;
            return;
          }
          touchStartX = e.touches[0].clientX;
          touchStartY = e.touches[0].clientY;
          touchMoved = false;
        }, { passive: true });

        video.addEventListener("touchmove", function (e) {
          if (!e.touches || e.touches.length !== 1) {
            touchMoved = true;
            return;
          }
          var dx = e.touches[0].clientX - touchStartX;
          var dy = e.touches[0].clientY - touchStartY;
          if ((dx * dx + dy * dy) > 196) {
            touchMoved = true;
          }
        }, { passive: true });

        video.addEventListener("touchend", function (e) {
          if (isDocumentFullscreen() || touchMoved) return;
          if (!e.changedTouches || e.changedTouches.length !== 1) return;
          var range = resolveSeekRange(video);
          if (!range.canSeek || video.error) return;
          var rect = video.getBoundingClientRect();
          if (rect.width < 120 || rect.height < 80) return;

          var tx = e.changedTouches[0].clientX;
          var ty = e.changedTouches[0].clientY;
          var relX = (tx - rect.left) / rect.width;
          var side = 0;
          if (relX < 0.38) side = -1;
          else if (relX > 0.62) side = 1;
          else {
            lastTapAt = 0;
            return;
          }

          var now = Date.now();
          var withinTime = (now - lastTapAt) > 40 && (now - lastTapAt) <= 320;
          var dx = tx - lastTapX;
          var dy = ty - lastTapY;
          var withinDist = (dx * dx + dy * dy) <= 2304;
          if (withinTime && withinDist && lastTapSide === side) {
            var delta = side < 0 ? -10 : 10;
            var baseNow = Number.isFinite(video.currentTime) ? video.currentTime : 0;
            var res = performRealSeek(video, baseNow + delta);
            if (res.handled) {
              if (now <= inlineBurstExpiresAt && inlineBurstSide === side) {
                inlineBurstSec += 10;
              } else {
                inlineBurstSide = side;
                inlineBurstSec = 10;
              }
              inlineBurstExpiresAt = now + 800;
              showInlineSeekHud(video, side, inlineBurstSec);
              emitVideoState(video, true, false);
            }
            // Allow rapid follow-up taps to continue accumulating without resetting
            lastTapAt = now;
            lastTapX = tx;
            lastTapY = ty;
            lastTapSide = side;
          } else {
            lastTapAt = now;
            lastTapX = tx;
            lastTapY = ty;
            lastTapSide = side;
          }
        }, { passive: true });
      } catch (_) {}
    }

    function bindAllVideos() {
      try {
        var vids = querySelectorAllDeep(document, "video", 4);
        for (var i = 0; i < vids.length; i++) {
          bindVideoElement(vids[i]);
        }
      } catch (_) {}
    }

    function handleFullscreenChange() {
      if (isDocumentFullscreen()) {
        hideInlineSeekHud();
        pauseCosmeticWorkForPlayback();
        var v = findActiveVideoElement();
        if (v) {
          bindVideoElement(v);
          preferInitialMaximumQuality(v);
          emitVideoState(v, true);
        }
      } else {
        resumeCosmeticWorkIfIdle();
        scheduleScrollMetrics();
      }
    }

    document.addEventListener("fullscreenchange", handleFullscreenChange, { passive: true });
    document.addEventListener("webkitfullscreenchange", handleFullscreenChange, { passive: true });

    // Handle commands from native fullscreen controls & back-to-video restoration
    try {
      browser.runtime.onMessage.addListener(function (msg) {
        if (!msg) return;
        if (msg.action === "fullscreen_state") {
          hostFullscreenActive = !!msg.active;
          handleFullscreenChange();
          return;
        }
        if (msg.action === "update_remembered_ad_domains" && Array.isArray(msg.entries)) {
          var pageCanon = canonicalHost(window.location.hostname || "");
          var updated = new Set();
          for (var i = 0; i < msg.entries.length; i++) {
            var e = String(msg.entries[i] || "");
            var sep = e.indexOf("|");
            if (sep <= 0 || sep >= e.length - 1) continue;
            var site = canonicalHost(e.slice(0, sep));
            var adH = canonicalHost(e.slice(sep + 1));
            if (pageCanon && (pageCanon === site || pageCanon.endsWith("." + site))) {
              updated.add(adH);
            }
          }
          siteRememberedAdDomains = updated;
          if (adBlockEnabled && document.body && !isPlaybackSmoothMode()) {
            scheduleAdScan();
          }
          return;
        }
        if (msg.action !== "video_command") return;
        var video = findActiveVideoElement();
        if (!video) {
          if (msg.command === "recover_video") {
            browser.runtime.sendMessage({
              type: "video_probe_result",
              pageUrl: window.location.href || "",
              hasVideo: false,
              videoWidth: 0,
              readyState: 0,
              hasError: false,
              currentTime: 0,
              paused: true
            }).catch(function () {});
          }
          return;
        }
        bindVideoElement(video);
        var handled = true;
        try {
          switch (msg.command) {
            case "toggle_play":
              if (video.paused || video.ended) {
                video.play().catch(function () {});
              } else {
                video.pause();
              }
              break;
            case "play":
              video.play().catch(function () {});
              break;
            case "pause":
              video.pause();
              break;
            case "seek_to":
              if (typeof msg.value === "number" && Number.isFinite(msg.value)) {
                var rTo = performRealSeek(video, msg.value);
                handled = rTo.handled;
              } else {
                handled = false;
              }
              break;
            case "seek_by":
              if (typeof msg.value === "number" && Number.isFinite(msg.value)) {
                var baseNow = Number.isFinite(video.currentTime) ? video.currentTime : 0;
                var rBy = performRealSeek(video, baseNow + msg.value);
                handled = rBy.handled;
              } else {
                handled = false;
              }
              break;
            case "set_rate":
              if (typeof msg.value === "number" && msg.value >= 0.25 && msg.value <= 3.0) {
                video.playbackRate = msg.value;
              }
              break;
            case "set_ducked": {
              var factor = (typeof msg.value === "number" && msg.value >= 0.05 && msg.value <= 1.0) ? msg.value : 0.22;
              if (!video.dataset.lumaPreDuckVolume) {
                video.dataset.lumaPreDuckVolume = String(Number.isFinite(video.volume) ? video.volume : 1.0);
              }
              var baseVol = parseFloat(video.dataset.lumaPreDuckVolume);
              if (Number.isFinite(baseVol)) {
                video.volume = Math.max(0.0, Math.min(1.0, baseVol * factor));
              }
              break;
            }
            case "unduck": {
              if (video.dataset.lumaPreDuckVolume) {
                var restoreVol = parseFloat(video.dataset.lumaPreDuckVolume);
                if (Number.isFinite(restoreVol)) {
                  video.volume = Math.max(0.0, Math.min(1.0, restoreVol));
                }
                delete video.dataset.lumaPreDuckVolume;
              }
              break;
            }
            case "set_quality":
              if (msg.qualityId) {
                handled = applyQualitySelection(video, String(msg.qualityId), false);
              }
              break;
            case "next_track": {
              var nextFn = findPlaylistControl("next");
              if (nextFn) nextFn();
              else handled = false;
              break;
            }
            case "prev_track": {
              var prevFn = findPlaylistControl("prev");
              if (prevFn) prevFn();
              else handled = false;
              break;
            }
            case "restore_time":
            case "recover_video": {
              var restoreSec = (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value > 0) ? msg.value : -1;
              var wantPlaying = (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : null;
              var applyRecovery = function () {
                if (restoreSec > 0 && Math.abs((video.currentTime || 0) - restoreSec) > 1.0) {
                  performRealSeek(video, restoreSec);
                }
                if (wantPlaying === true && video.paused) {
                  var p = video.play();
                  if (p && typeof p.catch === "function") p.catch(function () {});
                } else if (wantPlaying === false && !video.paused) {
                  video.pause();
                }
              };
              if (video.readyState >= 1) {
                applyRecovery();
              } else if (restoreSec > 0 || wantPlaying !== null) {
                video.addEventListener("loadedmetadata", applyRecovery, { once: true });
              }
              if (msg.command === "recover_video") {
                browser.runtime.sendMessage({
                  type: "video_probe_result",
                  pageUrl: window.location.href || "",
                  hasVideo: true,
                  videoWidth: Number(video.videoWidth) || 0,
                  readyState: Number(video.readyState) || 0,
                  hasError: !!video.error,
                  currentTime: Number.isFinite(video.currentTime) ? video.currentTime : 0,
                  paused: !!video.paused
                }).catch(function () {});
              }
              break;
            }
            case "request_state":
              break;
            default:
              handled = false;
          }
          browser.runtime.sendMessage({
            type: "video_command_ack",
            command: msg.command || "",
            handled: handled,
            currentTime: Number.isFinite(video.currentTime) ? video.currentTime : 0
          }).catch(function () {});
          emitVideoState(video, true, false);
        } catch (_) {}
      });
    } catch (_) {}

    // =========================================================================
    // PART 5: DEAD 301/302/303/307/308 REDIRECT STUB RECOVERY (BUG 6)
    // =========================================================================

    function detectAndReportRedirectStub() {
      if (redirectStubReported || !document.body) return;
      try {
        var title = (document.title || "").trim();
        var bodyText = (document.body.innerText || document.body.textContent || "").trim();
        if (bodyText.length === 0 || bodyText.length > 600) return;
        var combined = title + "\n" + bodyText;
        var isRedirectBody = /\b(301|302|303|307|308)\b/i.test(combined) &&
          /\b(moved|redirect(?:ing|ed)?|found|document\s+has\s+moved)\b/i.test(combined);
        if (!isRedirectBody) return;
        var anchors = document.body.querySelectorAll("a[href]");
        if (!anchors || anchors.length === 0 || anchors.length > 3) return;
        var targetUrl = "";
        for (var i = 0; i < anchors.length; i++) {
          var a = anchors[i];
          var href = resolveAnchorHref(a);
          if (!href || !/^https?:\/\//i.test(href) || isKnownAdUrl(href)) continue;
          var txt = (a.textContent || "").trim().toLowerCase();
          if (txt === "here" || txt.indexOf("here") !== -1 || anchors.length === 1) {
            targetUrl = href;
            break;
          }
        }
        if (targetUrl && targetUrl !== window.location.href) {
          redirectStubReported = true;
          browser.runtime.sendMessage({
            type: "redirect_stub_detected",
            pageUrl: window.location.href || "",
            targetUrl: targetUrl
          }).catch(function () {});
        }
      } catch (_) {}
    }

    function initCosmeticFilter() {
      detectAndReportRedirectStub();
      bindAllVideos();
      reportPageScrollMetrics();
      if (!adBlockEnabled) return;
      if (!isPlaybackSmoothMode()) {
        scanDomForAds(document.body);
      }
      try {
        if (window.MutationObserver && document.body) {
          cosmeticObserver = new MutationObserver(function (mutations) {
            if (isPlaybackSmoothMode()) return;
            var sawVideo = false;
            var sawAdded = false;
            for (var i = 0; i < mutations.length; i++) {
              var added = mutations[i].addedNodes;
              if (added && added.length > 0) {
                sawAdded = true;
                for (var j = 0; j < added.length; j++) {
                  var n = added[j];
                  if (n && n.nodeType === 1) {
                    if (n.hasAttribute && n.hasAttribute("data-luma-seek-hud")) continue;
                    if (n.tagName === "VIDEO" || (n.querySelector && n.querySelector("video"))) {
                      sawVideo = true;
                    }
                  }
                }
              }
            }
            if (sawVideo) bindAllVideos();
            if (sawAdded && adBlockEnabled) scheduleAdScan();
          });
          if (!isPlaybackSmoothMode()) {
            cosmeticObserver.observe(document.body, { childList: true, subtree: true });
            observerActive = true;
          }
        }
      } catch (_) {}
      // Pause cosmetic DOM scans & observer work while actively scrolling to keep high FPS smooth.
      window.addEventListener("scroll", function () {
        if (!isFastScrolling) {
          isFastScrolling = true;
          pauseCosmeticWorkForPlayback();
        }
        if (fastScrollIdleTimer !== null) {
          clearTimeout(fastScrollIdleTimer);
        }
        fastScrollIdleTimer = setTimeout(function () {
          fastScrollIdleTimer = null;
          isFastScrolling = false;
          resumeCosmeticWorkIfIdle();
          if (!isPlaybackSmoothMode()) {
            scheduleScrollMetrics();
          }
        }, 280);
      }, { passive: true });
      window.addEventListener("resize", scheduleScrollMetrics, { passive: true });
    }

    try {
      browser.runtime.sendMessage({
        type: "get_adblock_config",
        pageUrl: window.location.href || ""
      }).then(function (cfg) {
        if (cfg && typeof cfg.enabled === "boolean") {
          adBlockEnabled = cfg.enabled;
        }
        if (cfg && Array.isArray(cfg.adDomains) && cfg.adDomains.length > 0) {
          adDomainSet = new Set(cfg.adDomains);
        }
        if (cfg && Array.isArray(cfg.videoAdDomains) && cfg.videoAdDomains.length > 0) {
          videoAdDomainSet = new Set(cfg.videoAdDomains);
        }
        if (cfg && Array.isArray(cfg.pathMarkers) && cfg.pathMarkers.length > 0) {
          pathMarkers = cfg.pathMarkers;
        }
        if (cfg && Array.isArray(cfg.rememberedAdDomains) && cfg.rememberedAdDomains.length > 0) {
          siteRememberedAdDomains = new Set(cfg.rememberedAdDomains.map(function (d) { return canonicalHost(String(d)); }));
        }
        if (adBlockEnabled && document.body && !isPlaybackSmoothMode()) {
          scanDomForAds(document.body);
        }
      }).catch(function () {});
    } catch (_) {}

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", initCosmeticFilter, { once: true });
    } else {
      initCosmeticFilter();
    }
    function cleanupPopupGuard() {
      if (scanTimer !== null) {
        clearTimeout(scanTimer);
        scanTimer = null;
      }
      if (scrollMetricsTimer !== null) {
        clearTimeout(scrollMetricsTimer);
        scrollMetricsTimer = null;
      }
      if (fastScrollIdleTimer !== null) {
        clearTimeout(fastScrollIdleTimer);
        fastScrollIdleTimer = null;
      }
      if (inlineSeekHudTimer !== null) {
        clearTimeout(inlineSeekHudTimer);
        inlineSeekHudTimer = null;
      }
      if (cosmeticObserver && observerActive) {
        try { cosmeticObserver.disconnect(); } catch (_) {}
        observerActive = false;
      }
    }

    window.addEventListener("load", function () {
      detectAndReportRedirectStub();
      bindAllVideos();
      reportPageScrollMetrics();
      if (adBlockEnabled && !isPlaybackSmoothMode()) scanDomForAds(document.body);
    }, { once: true });
    window.addEventListener("pagehide", cleanupPopupGuard, { passive: true });
    window.addEventListener("beforeunload", cleanupPopupGuard, { passive: true });
  } catch (_) {}
})();
