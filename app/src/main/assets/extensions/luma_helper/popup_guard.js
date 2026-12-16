// Tap-target capture for smart popup bypass + cosmetic in-page ad banner & fake notification filter.
// Runs on non-YouTube pages only (YouTube is excluded in manifest.json).
(function () {
  try {
    var adBlockEnabled = true;
    var adDomainSet = new Set([
      "doubleclick.net", "googlesyndication.com", "googleadservices.com", "popads.net",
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
      "nagad88.com", "crickex.com", "marvelbet.com"
    ]);
    var pathMarkers = [
      "/afu.php", "/popunder", "/clickunder", "/adclick", "/ad_redirect",
      "/inpage-push", "/inpage_push", "/push-ad", "/ntfc.php", "/invoke.js"
    ];

    var hiddenNodes = new WeakSet();
    var reportedCount = 0;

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
        if (host.indexOf("adservice.google.") === 0) return true;
        if (adDomainSet.has(host)) return true;
        var idx = host.indexOf(".");
        while (idx !== -1) {
          if (adDomainSet.has(host.slice(idx + 1))) return true;
          idx = host.indexOf(".", idx + 1);
        }
      }
      var lower = url.toLowerCase();
      for (var i = 0; i < pathMarkers.length; i++) {
        if (lower.indexOf(pathMarkers[i]) !== -1) return true;
      }
      return false;
    }

    // =========================================================================
    // PART 1: TAP TARGET CAPTURE (runs in capture phase before page scripts)
    // =========================================================================

    var DOWNLOAD_EXT_RE = /\.(apk|zip|rar|7z|tar|gz|bz2|xz|pdf|mp4|mkv|webm|avi|mp3|flac|wav|m4a|exe|msi|dmg|iso|deb|rpm|epub|doc|docx|xls|xlsx|ppt|pptx)(\?|#|$)/i;
    var DOWNLOAD_TEXT_RE = /\b(download|get file|direct link|save file|free download|start download|mirror)\b/i;
    var AUTH_PAYMENT_RE = /\b(sign in|log in|login|signin|oauth|continue with google|continue with apple|checkout|pay now|payment|billing|bkash|nagad|stripe|paypal|upload|choose file)\b/i;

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
        var coversMost = (rect.width >= vw * 0.72 && rect.height >= vh * 0.62);
        if ((pos === "fixed" || pos === "absolute") && coversMost) {
          var z = parseInt(style.zIndex, 10);
          var text = (el.textContent || "").trim();
          var hasVisibleMedia = !!el.querySelector("img, video, svg, picture");
          if ((!isNaN(z) && z >= 999) || (!text && !hasVisibleMedia)) {
            return true;
          }
        }
      } catch (_) {}
      return false;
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

    var lastTapSentAt = 0;
    function reportTrustedTap(event) {
      try {
        if (!event || !event.isTrusted) return;
        var target = event.target;
        if (!target || target.nodeType !== 1) return;

        // Deduplicate pointerdown + touchstart + click firing within 40ms for the exact same gesture,
        // unless the later event resolves a richer href.
        var now = Date.now();
        var clientX = typeof event.clientX === "number" ? event.clientX : (event.touches && event.touches[0] ? event.touches[0].clientX : null);
        var clientY = typeof event.clientY === "number" ? event.clientY : (event.touches && event.touches[0] ? event.touches[0].clientY : null);

        var anchor = findAnchor(target);
        var button = findInteractiveButton(target);
        var overlay = isInvisibleOverlay(target) || (anchor ? isInvisibleOverlay(anchor) : false);

        var rawHref = resolveAnchorHref(anchor);
        if (!rawHref && button) {
          rawHref = extractButtonHref(button);
        }

        // If an invisible clickjacking overlay sits directly over a real link or download button,
        // remember the real link underneath so smart popup bypass lands the user on it on the first tap.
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

        var isDownload = isDownloadElement(anchor, button, rawHref);
        var isAuthOrPayment = isAuthOrPaymentElement(anchor, button, rawHref);
        var targetBlank = !!(anchor && (anchor.getAttribute("target") || "").toLowerCase() === "_blank");

        if (now - lastTapSentAt < 35 && !rawHref) return;
        lastTapSentAt = now;

        browser.runtime.sendMessage({
          type: "user_tap_context",
          pageUrl: window.location.href || "",
          href: rawHref,
          isVisibleLink: isVisibleLink,
          isOverlayTrap: overlay,
          isInteractiveButton: isButton,
          isDownloadTarget: isDownload,
          isAuthOrPaymentTarget: isAuthOrPayment,
          targetBlank: targetBlank,
          timestampMs: now
        }).catch(function () {});
      } catch (_) {}
    }

    window.addEventListener("pointerdown", reportTrustedTap, { capture: true, passive: true });
    window.addEventListener("touchstart", reportTrustedTap, { capture: true, passive: true });
    window.addEventListener("click", reportTrustedTap, { capture: true, passive: true });

    // =========================================================================
    // PART 2: COSMETIC IN-PAGE AD & FAKE NOTIFICATION BANNER FILTERING
    // =========================================================================

    var AD_ATTR_RE = /(?:^|[-_\s])(inpage[-_]?push|ipush|push[-_]?notif(?:ication)?[-_]?ad|notif[-_]?ad|ad[-_]?notif|sticky[-_]?ad|fixed[-_]?ad|bottom[-_]?ad|float(?:ing)?[-_]?ad|pop[-_]?ad|popunder|gambling[-_]?ad|casino[-_]?ad|bet[-_]?banner|banner[-_]?ad|ad[-_]?banner|ad[-_]?card|ad[-_]?overlay|ad[-_]?popup|ad[-_]?modal|ad[-_]?slot|ad[-_]?wrapper|monetag|adsterra|propellerads|exoclick|mgid|taboola|outbrain|adskeeper)(?:$|[-_\s\d])/i;
    var GAMBLING_CTA_RE = /\b(play\s+now|claim\s+(?:your\s+)?bonus|cash\s*out|free\s+spins?|deposit\s+bonus|welcome\s+bonus|withdraw\s+now|bet\s+now|spin\s*(?:&|and)\s*win|win\s+(?:real\s+)?cash|jackpot|1xbet|1win|melbet|mostbet|betwinner|linebet|pin-?up|parimatch|glory\s*casino|jeetbuzz|baji\s*999|babu\s*88|krikya|nagad\s*88|crickex|marvelbet|claim\s+prize|you\s+won|bonus\s+waiting)\b/i;
    var CONSENT_RE = /\b(cookie|cookies|gdpr|ccpa|privacy\s+preferences|privacy\s+policy|consent|accept\s+all|reject\s+all|manage\s+preferences|we\s+use\s+cookies)\b/i;
    var AUTH_FORM_RE = /\b(sign\s+in|log\s+in|password|two-?factor|verification\s+code|create\s+account)\b/i;
    var PLAYER_CLASS_RE = /(?:vjs-|jw-|plyr|video-?js|player-?controls|shaka-|hls-)/i;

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
      // Never hide containers holding core page content, media players, forms, or real download inputs.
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

        // Protect real same-site download buttons/anchors (non-ad file downloads)
        var dlAnchor = el.tagName === "A" ? el : el.querySelector("a[download], a[href]");
        if (dlAnchor) {
          var dlHref = resolveAnchorHref(dlAnchor);
          if (dlHref && !isKnownAdUrl(dlHref)) {
            if (dlAnchor.hasAttribute("download") || DOWNLOAD_EXT_RE.test(dlHref)) {
              // Only protect if the card is NOT also a gambling/bonus card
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
          if (txt === "×" || txt === "✕" || txt === "✖" || txt === "X" || txt === "x" || aria.indexOf("close") !== -1 || cls.indexOf("close") !== -1) {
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

      // 1. Ad iframe directly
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

      // 2. Explicit ad-network / in-page push / sticky-ad container classes or IDs
      if (matchesAdAttr && (isFloating || hasHighZ || containsAdLinkOrIframe(el) || rect.height <= vh * 0.65)) {
        return true;
      }

      // 3. Container whose links/iframes point directly to known ad / gambling / push networks
      if ((isFloating || (pos === "absolute" && hasHighZ)) && rect.height <= vh * 0.75 && containsAdLinkOrIframe(el)) {
        return true;
      }

      // 4. Floating or high-z-index fake notification cards / gambling & bonus ad overlays
      var text = (el.textContent || "").trim();
      if (text.length > 0 && text.length <= 600) {
        var hasGamblingCue = GAMBLING_CTA_RE.test(text);
        if (hasGamblingCue && (isFloating || (pos === "absolute" && hasHighZ) || hasFakeCloseCross(el) || hasExternalLinksOnly(el))) {
          // Guard against hiding an entire news/article body even if it mentions a casino word
          if (rect.height <= vh * 0.68 && rect.width <= vw * 1.05) {
            return true;
          }
        }
        // Fake notification card (stacked floating box with close cross + external link + short CTA)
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

        // Collapse immediate single-purpose empty wrapper container so no dead blank gap stays behind.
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

    function scanDomForAds(root) {
      if (!adBlockEnabled || !root || !document.body) return;
      try {
        var candidates = root.querySelectorAll
          ? root.querySelectorAll("iframe, div, aside, section, a, ins")
          : [];
        var maxScan = Math.min(candidates.length, 450);
        for (var i = 0; i < maxScan; i++) {
          var node = candidates[i];
          if (hiddenNodes.has(node)) continue;
          if (isAdBannerOrFakeNotification(node)) {
            collapseNodeAndEmptyWrapper(node);
          }
        }
      } catch (_) {}
    }

    var scanTimer = null;
    function scheduleAdScan() {
      if (!adBlockEnabled || scanTimer !== null) return;
      scanTimer = setTimeout(function () {
        scanTimer = null;
        scanDomForAds(document.body);
      }, 180);
    }

    function initCosmeticFilter() {
      if (!adBlockEnabled) return;
      scanDomForAds(document.body);
      try {
        if (window.MutationObserver && document.body) {
          var observer = new MutationObserver(function (mutations) {
            if (!adBlockEnabled) return;
            for (var i = 0; i < mutations.length; i++) {
              if (mutations[i].addedNodes && mutations[i].addedNodes.length > 0) {
                scheduleAdScan();
                break;
              }
            }
          });
          observer.observe(document.body, { childList: true, subtree: true });
        }
      } catch (_) {}
      // Re-verify once after scroll settles so ads that re-inject on scroll stay removed.
      window.addEventListener("scroll", scheduleAdScan, { passive: true });
    }

    // Fetch per-site adblock toggle and shared domain list from background.js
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
        if (cfg && Array.isArray(cfg.pathMarkers) && cfg.pathMarkers.length > 0) {
          pathMarkers = cfg.pathMarkers;
        }
        if (adBlockEnabled && document.body) {
          scanDomForAds(document.body);
        }
      }).catch(function () {});
    } catch (_) {}

    if (document.readyState === "loading") {
      document.addEventListener("DOMContentLoaded", initCosmeticFilter, { once: true });
    } else {
      initCosmeticFilter();
    }
    window.addEventListener("load", function () {
      if (adBlockEnabled) scanDomForAds(document.body);
    }, { once: true });
  } catch (_) {}
})();
