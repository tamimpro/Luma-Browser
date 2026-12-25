// Hides YouTube mobile "Open App" upsell banners and ad slots via static CSS (zero polling),
// applies a strictly cosmetic YouTube Premium header logo swap (pure CSS, light/dark,
// desktop/mobile, no layout shift), exports page-safe visibility getters for background
// playback in GeckoView, emits passive scroll metrics, handles overlay-safe fullscreen
// settings dismissal, and runs event-driven single-session crossfade + recovery probes.
(function () {
  try {
    var PREMIUM_SVG_LIGHT =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%230F0F0F' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";
    var PREMIUM_SVG_DARK =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%23FFFFFF' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";

    var backgroundPlayEnabled = true;
    var crossfadeEnabled = true;
    var crossfadeSeconds = 5;
    var crossfadePhase = "IDLE";
    var crossfadePrefetchedUrl = "";
    var crossfadeTargetUrl = "";
    var crossfadeTargetTitle = "";
    var crossfadeSourceUrl = "";
    var crossfadeFadeInActive = false;
    var crossfadeNavTriggeredForUrl = "";
    var lastScrollEmitTs = 0;
    var scrollRafPending = false;
    var lastCrossfadePostTs = 0;
    var boundVideoEl = null;
    var boundVideoHandlers = null;
    var duckBaseVolume = 1;
    var isDucked = false;
    var lastAdCheckTs = 0;
    var lastAdSeekedSrc = "";

    var standaloneAppMode = false;
    var openAppSweepRafPending = false;
    var overlayReportRafPending = false;

    function isMusicYoutubeHost() {
      try {
        return /(?:^|\.)music\.youtube\.com$/i.test(String(window.location.hostname || ""));
      } catch (_) {
        return false;
      }
    }

    function detectDisplayModeStandalone() {
      try {
        if (window.navigator && window.navigator.standalone === true) return true;
        if (window.matchMedia) {
          if (window.matchMedia("(display-mode: standalone)").matches) return true;
          if (window.matchMedia("(display-mode: fullscreen)").matches) return true;
        }
      } catch (_) {}
      return false;
    }

    function applyStandaloneFlag(active) {
      standaloneAppMode = !!active || detectDisplayModeStandalone();
      try {
        var root = doc.documentElement;
        if (!root) return;
        if (standaloneAppMode) {
          root.setAttribute("data-luma-standalone-yt", "1");
          scheduleOpenAppSweep();
        } else {
          root.removeAttribute("data-luma-standalone-yt");
        }
      } catch (_) {}
    }

    function buildStyleCss() {
      return (
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, " +
        ".mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer, " +
        "ytmusic-upsell-dialog-renderer, ytmusic-mealbar-promo-renderer, " +
        "ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, " +
        "ytm-companion-ad-renderer, .ytp-ad-overlay-container, .ytp-ad-text-overlay, " +
        "ytd-ad-slot-renderer, ytm-ad-slot-renderer, " +
        "ytd-in-feed-ad-layout-renderer, ytm-in-feed-ad-layout-renderer, " +
        "ytd-display-ad-renderer, ytm-display-ad-renderer, " +
        "ytd-banner-promo-renderer, ytm-banner-promo-renderer, " +
        "ytd-statement-banner-renderer, ytm-statement-banner-renderer, " +
        "ytd-promoted-sparkles-web-renderer, ytd-promoted-sparkles-text-search-renderer, " +
        "ytd-promoted-video-renderer, ytd-compact-promoted-item-renderer, ytm-compact-promoted-item-renderer, " +
        "ytd-search-pyv-renderer, ytm-search-pyv-renderer, " +
        "ytd-companion-slot-renderer, ytd-action-companion-ad-renderer, ytm-action-companion-ad-renderer, " +
        "ytd-video-masthead-ad-v3-renderer, ytm-video-masthead-ad-renderer, " +
        "ytd-primetime-promo-renderer, ytd-brand-video-shelf-renderer, ytd-brand-video-singleton-renderer, " +
        "ytd-engagement-panel-section-list-renderer[target-id='engagement-panel-ads'], " +
        "ytm-engagement-panel-section-list-renderer[target-id='engagement-panel-ads'], " +
        "ytd-reel-video-renderer[is-ad]:not([is-ad='false']), ytm-reel-video-renderer[is-ad]:not([is-ad='false']), " +
        "ytd-reel-player-overlay-renderer[is-ad]:not([is-ad='false']), ytm-reel-player-overlay-renderer[is-ad]:not([is-ad='false']), " +
        "ytm-reel-video-renderer:not([is-ad='false']):has(ytm-ad-badge-view-model:not([hidden]):not([aria-hidden='true'])), " +
        "ytd-reel-video-renderer:not([is-ad='false']):has(ad-badge-view-model:not([hidden]):not([aria-hidden='true'])), " +
        "ytm-reel-video-renderer:not([is-ad='false']) > ytm-promoted-sparkles-web-renderer:not([hidden]), " +
        "ytd-reel-video-renderer:not([is-ad='false']) > ytd-promoted-sparkles-web-renderer:not([hidden]), " +
        "#player-ads, #masthead-ad, .video-ads, .ytp-ad-module, " +
        ".ytp-ad-player-overlay, .ytp-ad-player-overlay-instream-info, " +
        ".ytp-ad-image-overlay, .ytp-ad-action-interstitial, " +
        ".ytp-ad-preview-container, .ytp-ad-overlay-slot " +
        "{ display: none !important; }" +
        // Scoped strictly to standalone shortcut app mode: remove top-right Open App pill cleanly.
        "html[data-luma-standalone-yt='1'] ytm-open-app-button, " +
        "html[data-luma-standalone-yt='1'] .open-app-button, " +
        "html[data-luma-standalone-yt='1'] .mobile-topbar-header-open-app-button, " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href*='applink'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href^='intent://'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href*='play.google.com/store/apps'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Use app' i], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Get app' i], " +
        "html[data-luma-standalone-yt='1'] ytmusic-nav-bar [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] ytmusic-mobile-topbar-renderer [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] [data-luma-open-app-hidden='1'] " +
        "{ display: none !important; width: 0 !important; min-width: 0 !important; margin: 0 !important; padding: 0 !important; border: 0 !important; overflow: hidden !important; pointer-events: none !important; }" +
        // Cosmetic YouTube Premium header logo (desktop, mobile & YouTube Music) - pure CSS, preserves
        // exact element dimensions, hitbox, href, country code, and home-tap behavior.
        ":root { --luma-yt-premium-logo: " + PREMIUM_SVG_LIGHT + "; }" +
        "html[dark], ytd-app[dark], body[dark], html.dark-theme, ytm-app[dark], ytmusic-app, " +
        "ytm-mobile-topbar-renderer[data-mode='watch'], [data-theme='dark'] " +
        "{ --luma-yt-premium-logo: " + PREMIUM_SVG_DARK + "; }" +
        "@media (prefers-color-scheme: dark) { " +
        ":root { --luma-yt-premium-logo: " + PREMIUM_SVG_DARK + "; } " +
        "html[light], body[data-theme='light'], html.light-theme, ytd-app:not([dark]) " +
        "{ --luma-yt-premium-logo: " + PREMIUM_SVG_LIGHT + "; } " +
        "}" +
        // Desktop header logo
        "ytd-topbar-logo-renderer #logo-icon, ytd-masthead #logo-icon { " +
        "background-image: var(--luma-yt-premium-logo) !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: contain !important; " +
        "width: 116px !important; " +
        "min-width: 116px !important; " +
        "height: 20px !important; " +
        "display: inline-block !important; " +
        "}" +
        "ytd-topbar-logo-renderer #logo-icon > svg, " +
        "ytd-topbar-logo-renderer #logo-icon .yt-icon-shape, " +
        "ytd-masthead #logo-icon > svg, " +
        "ytd-masthead #logo-icon .yt-icon-shape { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}" +
        // Mobile header logo - never forces display on ytm-home-logo so search/watch hide works
        "ytm-home-logo a, ytm-home-logo button, ytm-home-logo .mobile-topbar-header-endpoint { " +
        "background-image: var(--luma-yt-premium-logo) !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: auto 20px !important; " +
        "min-width: 116px !important; " +
        "box-sizing: border-box !important; " +
        "}" +
        "ytm-home-logo a svg, ytm-home-logo button svg, ytm-home-logo .mobile-topbar-header-endpoint svg, " +
        "ytm-home-logo a c3-icon, ytm-home-logo button c3-icon, ytm-home-logo .mobile-topbar-header-endpoint c3-icon, " +
        "ytm-home-logo a yt-icon, ytm-home-logo button yt-icon, " +
        "ytm-home-logo a .yt-icon-shape, ytm-home-logo button .yt-icon-shape, " +
        "ytm-home-logo .mobile-topbar-header-endpoint .yt-icon-shape { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}" +
        // YouTube Music cosmetic Premium wordmark swap (preserves home-tap hitbox and dark theme)
        "ytmusic-nav-bar .left-content a[href='/'], " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] { " +
        "background-image: " + PREMIUM_SVG_DARK + " !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: auto 22px !important; " +
        "min-width: 122px !important; " +
        "min-height: 24px !important; " +
        "display: inline-flex !important; " +
        "align-items: center !important; " +
        "box-sizing: border-box !important; " +
        "}" +
        "ytmusic-nav-bar .left-content a[href='/'] img, " +
        "ytmusic-nav-bar .left-content a[href='/'] svg, " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo img, " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo svg, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar img, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar svg, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] img, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] svg { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}"
      );
    }

    function safeSend(payload) {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      try {
        browser.runtime.sendMessage(payload).catch(function () {});
      } catch (_) {}
    }

    function injectStyle() {
      var target = document.head || document.documentElement;
      if (!target) return;
      var existing = document.getElementById("luma-yt-clean-style");
      if (existing) {
        if (existing.parentElement !== target) {
          target.appendChild(existing);
        }
        return;
      }
      var style = document.createElement("style");
      style.id = "luma-yt-clean-style";
      style.textContent = buildStyleCss();
      target.appendChild(style);
    }

    var isDraggingMediaTarget = false;
    function isMediaDragTarget(target) {
      if (!target || typeof target.closest !== "function") return false;
      try {
        return !!target.closest(
          "video, input[type='range'], [role='slider'], .progress-bar, .player-controls-content, " +
          ".ytp-progress-bar-container, ytm-custom-control, .ytmusic-player-bar, #player-control-container"
        );
      } catch (_) {
        return false;
      }
    }
    window.addEventListener("pointerdown", function (ev) {
      isDraggingMediaTarget = isMediaDragTarget(ev && ev.target);
    }, { passive: true, capture: true });
    window.addEventListener("pointerup", function () {
      isDraggingMediaTarget = false;
    }, { passive: true, capture: true });
    window.addEventListener("pointercancel", function () {
      isDraggingMediaTarget = false;
    }, { passive: true, capture: true });

    // Emit passive scroll metrics so the browser chrome and shortcut pull-to-refresh work smoothly.
    function emitScrollMetrics(force) {
      try {
        var now = Date.now();
        if (!force && now - lastScrollEmitTs < 65) return;
        lastScrollEmitTs = now;
        var docEl = document.documentElement;
        var body = document.body;
        var scrollY = window.scrollY || (docEl ? docEl.scrollTop : 0) || (body ? body.scrollTop : 0) || 0;
        var scrollHeight = Math.max(
          docEl ? docEl.scrollHeight : 0,
          body ? body.scrollHeight : 0
        );
        var viewportHeight = window.innerHeight || (docEl ? docEl.clientHeight : 0) || 0;
        var roundedY = Math.round(Math.max(0, scrollY));
        safeSend({
          type: "page_scroll_metrics",
          pageUrl: window.location.href || "",
          scrollHeight: Math.round(scrollHeight),
          viewportHeight: Math.round(viewportHeight),
          scrollY: roundedY,
          atTop: roundedY <= 2,
          isShorts: isShortsPage(),
          isDraggingMedia: isDraggingMediaTarget
        });
      } catch (_) {}
    }

    function scheduleScrollMetrics() {
      if (scrollRafPending) return;
      scrollRafPending = true;
      var run = function () {
        scrollRafPending = false;
        emitScrollMetrics(false);
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        scrollRafPending = false;
        emitScrollMetrics(false);
      }
    }

    function initListeners() {
      injectStyle();
      bindActiveVideoListeners();
      emitScrollMetrics(true);
      reportOverlayState();
    }

    if (document.documentElement) {
      injectStyle();
    }
    if (document.readyState === "loading") {
      window.addEventListener("DOMContentLoaded", initListeners, { once: true });
    } else {
      initListeners();
    }
    window.addEventListener("pageshow", initListeners, { passive: true });
    function isShortsPage() {
      try {
        var path = String(window.location.pathname || "");
        return /^\/shorts(\/|$)/i.test(path);
      } catch (_) {
        return false;
      }
    }

    window.addEventListener("yt-navigate-finish", function () {
      var nextUrl = window.location.href || "";
      lastAdSeekedSrc = "";
      if (isShortsPage() || isMusicYoutubeHost()) {
        resetCrossfade(isMusicYoutubeHost() ? "music_native_queue" : "shorts_page");
      } else if (crossfadeNavTriggeredForUrl && nextUrl.indexOf("watch") !== -1 && nextUrl !== crossfadeSourceUrl) {
        crossfadeFadeInActive = crossfadeEnabled && backgroundPlayEnabled;
        crossfadePhase = crossfadeFadeInActive ? "FADING_IN" : "IDLE";
        crossfadeNavTriggeredForUrl = "";
        postCrossfadeState(crossfadePhase, nextUrl, "");
      } else if (nextUrl !== crossfadeSourceUrl) {
        crossfadeNavTriggeredForUrl = "";
        resetCrossfade("navigation");
      }
      initListeners();
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });
    window.addEventListener("scroll", scheduleScrollMetrics, { passive: true, capture: true });
    window.addEventListener("resize", scheduleScrollMetrics, { passive: true });

    // Export getters into the page compartment via Gecko's exportFunction so YouTube's
    // bootstrap JS never throws Xray "Permission denied" when reading document.hidden
    // or document.visibilityState.
    var doc = window.document;
    var targetDoc = doc.wrappedJSObject || doc;
    if (typeof exportFunction === "function") {
      try {
        var origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, "hidden");
        var origStateDesc = Object.getOwnPropertyDescriptor(Document.prototype, "visibilityState");
        var hiddenGetter = exportFunction(function () {
          if (backgroundPlayEnabled) return false;
          try {
            return origHiddenDesc && origHiddenDesc.get ? !!origHiddenDesc.get.call(doc) : false;
          } catch (_) {
            return false;
          }
        }, window);
        var stateGetter = exportFunction(function () {
          if (backgroundPlayEnabled) return "visible";
          try {
            return origStateDesc && origStateDesc.get ? String(origStateDesc.get.call(doc)) : "visible";
          } catch (_) {
            return "visible";
          }
        }, window);
        Object.defineProperty(targetDoc, "hidden", {
          configurable: true,
          get: hiddenGetter
        });
        Object.defineProperty(targetDoc, "visibilityState", {
          configurable: true,
          get: stateGetter
        });
      } catch (_) {}
    }

    // Prevent YouTube from pausing audio/video when background play is enabled.
    window.addEventListener("visibilitychange", function (e) {
      if (backgroundPlayEnabled && doc.hidden) {
        e.stopImmediatePropagation();
      }
    }, true);
    doc.addEventListener("visibilitychange", function (e) {
      if (backgroundPlayEnabled && doc.hidden) {
        e.stopImmediatePropagation();
      }
    }, true);

    // Fullscreen overlay / settings menu detection & safe dismissal (never exits fullscreen).
    var OVERLAY_SELECTORS = [
      ".ytp-settings-menu",
      "ytm-bottom-sheet-renderer",
      ".ytm-menu-popup-renderer",
      "tp-yt-paper-dialog",
      "ytm-player-settings-dialog"
    ];

    function isElementVisible(el) {
      if (!el) return false;
      try {
        if (el.hasAttribute("hidden") || el.getAttribute("aria-hidden") === "true") {
          return false;
        }
        var style = window.getComputedStyle(el);
        if (!style) return false;
        if (style.display === "none" || style.visibility === "hidden" || parseFloat(style.opacity || "1") <= 0.02) {
          return false;
        }
        var rect = el.getBoundingClientRect();
        return rect.width > 8 && rect.height > 8;
      } catch (_) {
        return false;
      }
    }

    function findOpenOverlay() {
      for (var i = 0; i < OVERLAY_SELECTORS.length; i++) {
        var list = doc.querySelectorAll(OVERLAY_SELECTORS[i]);
        for (var j = 0; j < list.length; j++) {
          if (isElementVisible(list[j])) return list[j];
        }
      }
      return null;
    }

    var OPEN_APP_TEXT_RE = /^(?:open\s+app|use\s+app|get\s+app)$/i;
    var PROTECTED_TOPBAR_RE = /\b(sign\s*in|log\s*in|account|profile|avatar|search|menu|more|settings|home|back|cast|notification|notifications|create|upload)\b/i;

    function isProtectedTopbarControl(el) {
      if (!el) return true;
      try {
        var tag = (el.tagName || "").toUpperCase();
        if (tag === "YTM-SEARCH-BOX" || tag === "YTM-HOME-LOGO") return true;
        var cls = (typeof el.className === "string" ? el.className : "") + " " + (el.id || "");
        var aria = el.getAttribute ? (el.getAttribute("aria-label") || "") : "";
        var txt = (el.textContent || "").trim();
        if (PROTECTED_TOPBAR_RE.test(aria) || PROTECTED_TOPBAR_RE.test(cls)) return true;
        if (txt.length > 0 && PROTECTED_TOPBAR_RE.test(txt) && !OPEN_APP_TEXT_RE.test(txt)) return true;
        if (el.querySelector && el.querySelector("input, img.yt-img-shadow, img.avatar, ytm-profile-icon")) return true;
      } catch (_) {}
      return false;
    }

    function hideOpenAppButtonsInTopbar() {
      if (!standaloneAppMode) return;
      try {
        var topbars = doc.querySelectorAll("ytm-mobile-topbar-renderer, ytmusic-nav-bar, ytmusic-mobile-topbar-renderer, header");
        for (var t = 0; t < topbars.length; t++) {
          var bar = topbars[t];
          var controls = bar.querySelectorAll("a, button, ytm-open-app-button, ytm-button-renderer, yt-button-view-model");
          for (var i = 0; i < controls.length; i++) {
            var el = controls[i];
            if (el.getAttribute && el.getAttribute("data-luma-open-app-hidden") === "1") continue;
            if (isProtectedTopbarControl(el)) continue;
            var tag = (el.tagName || "").toUpperCase();
            var href = el.getAttribute ? (el.getAttribute("href") || "").toLowerCase() : "";
            var aria = el.getAttribute ? (el.getAttribute("aria-label") || "").trim() : "";
            var txt = (el.textContent || "").replace(/\s+/g, " ").trim();
            var matchByTag = tag === "YTM-OPEN-APP-BUTTON";
            var matchByHref = href.indexOf("intent://") === 0 ||
              href.indexOf("applink") !== -1 ||
              href.indexOf("play.google.com/store/apps") !== -1;
            var matchByLabel = OPEN_APP_TEXT_RE.test(aria) || OPEN_APP_TEXT_RE.test(txt);
            if (matchByTag || matchByHref || matchByLabel) {
              el.setAttribute("data-luma-open-app-hidden", "1");
              el.style.setProperty("display", "none", "important");
              var wrap = el.closest ? el.closest("ytm-button-renderer, yt-button-view-model") : null;
              if (wrap && wrap !== el && !isProtectedTopbarControl(wrap)) {
                var wText = (wrap.textContent || "").replace(/\s+/g, " ").trim();
                if (!wText || OPEN_APP_TEXT_RE.test(wText)) {
                  wrap.setAttribute("data-luma-open-app-hidden", "1");
                  wrap.style.setProperty("display", "none", "important");
                }
              }
            }
          }
        }
      } catch (_) {}
    }

    function scheduleOpenAppSweep() {
      if (!standaloneAppMode || openAppSweepRafPending) return;
      openAppSweepRafPending = true;
      var run = function () {
        openAppSweepRafPending = false;
        hideOpenAppButtonsInTopbar();
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        run();
      }
    }

    function scheduleOverlayReport() {
      if (overlayReportRafPending) return;
      overlayReportRafPending = true;
      var run = function () {
        overlayReportRafPending = false;
        reportOverlayState();
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        run();
      }
    }

    function isFullscreenToggleClick(target) {
      if (!target) return false;
      var el = target.nodeType === 1 ? target : target.parentElement;
      if (!el || typeof el.closest !== "function") return false;
      var btn = el.closest(
        ".ytp-fullscreen-button, button.fullscreen-icon, [aria-label*='Exit full screen' i], [aria-label*='Exit fullscreen' i]"
      );
      if (btn) return true;
      if (doc.fullscreenElement || doc.webkitFullscreenElement) {
        var anyFsBtn = el.closest(
          "button[aria-label*='Full screen' i], button[aria-label*='Fullscreen' i], .player-control-fullscreen-button, .fullscreen-icon"
        );
        if (anyFsBtn) return true;
      }
      return false;
    }

    function isOverlayRelatedClick(target) {
      if (!target) return false;
      var el = target.nodeType === 1 ? target : target.parentElement;
      if (!el || typeof el.closest !== "function") return false;
      return !!el.closest(
        ".ytp-settings-button, .ytp-settings-menu, ytm-bottom-sheet-renderer, .ytm-menu-popup-renderer, tp-yt-paper-dialog, ytm-player-settings-dialog, button[aria-label*='More' i], button[aria-label*='Settings' i], button[aria-label*='Quality' i], button[aria-label*='Caption' i], button[aria-label*='Speed' i]"
      );
    }

    function reportOverlayState(forceOpen) {
      var open = typeof forceOpen === "boolean" ? forceOpen : !!findOpenOverlay();
      safeSend({
        type: "fullscreen_overlay_state",
        pageUrl: window.location.href || "",
        isOpen: open
      });
      return open;
    }

    function closeOpenOverlaySafely() {
      var overlay = findOpenOverlay();
      if (!overlay) {
        reportOverlayState(false);
        return false;
      }
      try {
        var closeBtn = overlay.querySelector(
          "button[aria-label*='Close' i], button[aria-label*='Dismiss' i], button[aria-label*='Back' i], .ytm-bottom-sheet-close-button, .icon-button"
        );
        if (closeBtn && typeof closeBtn.click === "function") {
          closeBtn.click();
        } else {
          // Click backdrop or dispatch Escape scoped strictly to the overlay, never fullscreen exit.
          var backdrop = doc.querySelector("tp-yt-iron-overlay-backdrop.opened, .ytm-bottom-sheet-backdrop, .ytm-dialog-backdrop");
          if (backdrop && typeof backdrop.click === "function") {
            backdrop.click();
          } else {
            var ev = new KeyboardEvent("keydown", { key: "Escape", code: "Escape", keyCode: 27, bubbles: true, cancelable: true });
            overlay.dispatchEvent(ev);
          }
        }
      } catch (_) {}
      reportOverlayState();
      return true;
    }

    doc.addEventListener("click", function (e) {
      if (isFullscreenToggleClick(e.target)) {
        // Explicit user tap on YouTube's fullscreen button: clear stale overlay flag and signal exit intent.
        safeSend({
          type: "fullscreen_exit_intent",
          pageUrl: window.location.href || ""
        });
        reportOverlayState(false);
        return;
      }
      // Only track overlay state when clicking a settings/menu trigger or when inside fullscreen.
      if ((doc.fullscreenElement || doc.webkitFullscreenElement) && isOverlayRelatedClick(e.target)) {
        scheduleOverlayReport();
      } else if (!doc.fullscreenElement && !doc.webkitFullscreenElement) {
        reportOverlayState(false);
      }
    }, true);

    function emitVideoAspectIfAvailable() {
      try {
        var v = findMainVideo();
        if (!v || !v.videoWidth || !v.videoHeight) return;
        safeSend({
          type: "video_state",
          pageUrl: window.location.href || "",
          hasVideo: true,
          videoWidth: v.videoWidth,
          videoHeight: v.videoHeight,
          duration: Number.isFinite(v.duration) ? v.duration : -1,
          currentTime: Number.isFinite(v.currentTime) ? v.currentTime : 0,
          paused: !!v.paused,
          buffering: v.readyState < 3
        });
      } catch (_) {}
    }

    function handleYoutubeFullscreenChange() {
      if (!doc.fullscreenElement && !doc.webkitFullscreenElement) {
        reportOverlayState(false);
      } else {
        emitVideoAspectIfAvailable();
      }
    }
    doc.addEventListener("fullscreenchange", handleYoutubeFullscreenChange, { passive: true });
    doc.addEventListener("webkitfullscreenchange", handleYoutubeFullscreenChange, { passive: true });
    window.addEventListener("popstate", function () {
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });
    window.addEventListener("load", function () {
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });

    // Event-driven video discovery & Spotify-style single-session crossfade.
    function findMainVideo() {
      var vids = doc.querySelectorAll("video");
      var best = null;
      var bestScore = -1;
      for (var i = 0; i < vids.length; i++) {
        var v = vids[i];
        var score = 0;
        if (!v.paused && !v.ended) score += 1000;
        if (v.readyState >= 2) score += 200;
        if (v.videoWidth > 0) score += 150;
        if (score > bestScore) {
          bestScore = score;
          best = v;
        }
      }
      return best;
    }

    function discoverNextVideo() {
      if (isShortsPage() || isMusicYoutubeHost()) return null;
      var currentUrl = window.location.href || "";
      var selectors = [
        "a.ytp-next-button[href*='/watch']",
        "ytm-autonav-bar a[href*='/watch']",
        "ytm-watch-next-secondary-results-renderer ytm-compact-video-renderer a[href*='/watch']",
        "ytm-compact-video-renderer a.compact-media-item-image[href*='/watch']",
        "ytd-compact-video-renderer a#thumbnail[href*='/watch']",
        "a.media-item-thumbnail-container[href*='/watch']",
        "a[href*='/watch?v=']"
      ];
      for (var i = 0; i < selectors.length; i++) {
        var el = doc.querySelector(selectors[i]);
        if (!el || !el.href) continue;
        var candidate = String(el.href);
        if (candidate === currentUrl) continue;
        if (candidate.indexOf("/watch") === -1) continue;
        var title = "";
        var titleNode = el.closest("ytm-compact-video-renderer, ytd-compact-video-renderer, ytm-video-with-context-renderer");
        if (titleNode) {
          var h = titleNode.querySelector("h3, h4, #video-title, .media-item-headline");
          if (h && h.textContent) title = h.textContent.trim();
        }
        if (!title && el.getAttribute("aria-label")) {
          title = el.getAttribute("aria-label").trim();
        }
        return { url: candidate, title: title.slice(0, 120) };
      }
      return null;
    }

    function prefetchUrl(url) {
      if (!url || crossfadePrefetchedUrl === url) return;
      crossfadePrefetchedUrl = url;
      try {
        var head = doc.head || doc.documentElement;
        if (!head) return;
        var existing = doc.getElementById("luma-next-prefetch");
        if (existing) existing.parentNode.removeChild(existing);
        var link = doc.createElement("link");
        link.id = "luma-next-prefetch";
        link.rel = "prefetch";
        link.as = "document";
        link.href = url;
        head.appendChild(link);
      } catch (_) {}
    }

    function postCrossfadeState(phase, nextUrl, nextTitle) {
      var now = Date.now();
      if (phase === "FADING_OUT" || phase === "FADING_IN") {
        if (now - lastCrossfadePostTs < 450) return;
      }
      lastCrossfadePostTs = now;
      safeSend({
        type: "crossfade_state",
        phase: phase,
        pageUrl: window.location.href || "",
        nextUrl: nextUrl || "",
        nextTitle: nextTitle || ""
      });
    }

    function restoreVolume(video) {
      if (!video || isDucked) return;
      try {
        var currentVol = (typeof video.volume === "number" && Number.isFinite(video.volume)) ? video.volume : 1;
        if (Math.abs(currentVol - 1) > 0.005) {
          video.volume = 1;
        }
      } catch (_) {}
    }

    function resetCrossfade(reason) {
      var v = findMainVideo();
      restoreVolume(v);
      crossfadeFadeInActive = false;
      crossfadeTargetUrl = "";
      crossfadeTargetTitle = "";
      if (crossfadePhase !== "IDLE") {
        crossfadePhase = "IDLE";
        postCrossfadeState("CANCELLED", "", reason || "reset");
      }
    }

    function fadeOutGain(progress) {
      var p = Math.max(0, Math.min(1, progress));
      return Math.cos(p * (Math.PI / 2));
    }

    function fadeInGain(progress) {
      var p = Math.max(0, Math.min(1, progress));
      return Math.sin(p * (Math.PI / 2));
    }

    function handleCrossfadeTick(video) {
      if (!video) return;
      if (isShortsPage() || isMusicYoutubeHost()) {
        restoreVolume(video);
        return;
      }
      if (video.seeking) {
        return;
      }
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("disabled");
        return;
      }
      if (crossfadeSourceUrl && window.location.href !== crossfadeSourceUrl && crossfadeNavTriggeredForUrl) {
        crossfadeNavTriggeredForUrl = "";
      }
      var duration = Number(video.duration);
      var currentTime = Number(video.currentTime);
      if (!Number.isFinite(duration) || duration < 15 || !Number.isFinite(currentTime)) {
        restoreVolume(video);
        return;
      }
      var lead = Math.max(1, Math.min(12, Number(crossfadeSeconds) || 5));

      if (crossfadeFadeInActive) {
        var inProg = Math.max(0, Math.min(1, currentTime / lead));
        try {
          video.volume = inProg >= 1 ? 1 : fadeInGain(inProg);
        } catch (_) {}
        if (inProg >= 1) {
          crossfadeFadeInActive = false;
          crossfadePhase = "IDLE";
          postCrossfadeState("IDLE", "", "");
        }
        return;
      }

      if (video.paused || video.ended) return;

      var remaining = Math.max(0, duration - currentTime);
      if (remaining > lead + 10) {
        restoreVolume(video);
        return;
      }

      var next = discoverNextVideo();
      if (!next || !next.url) {
        restoreVolume(video);
        return;
      }
      crossfadeSourceUrl = window.location.href || "";
      crossfadeTargetUrl = next.url;
      crossfadeTargetTitle = next.title || "";

      if (remaining <= lead + 10 && remaining > lead) {
        prefetchUrl(next.url);
        if (crossfadePhase !== "PRELOADING") {
          crossfadePhase = "PRELOADING";
          postCrossfadeState("PRELOADING", next.url, next.title);
        }
        restoreVolume(video);
        return;
      }

      if (remaining <= lead && remaining > 0.35) {
        var outProg = Math.max(0, Math.min(1, 1 - (remaining / lead)));
        try {
          video.volume = fadeOutGain(outProg);
        } catch (_) {}
        if (crossfadePhase !== "FADING_OUT") {
          crossfadePhase = "FADING_OUT";
          postCrossfadeState("FADING_OUT", next.url, next.title);
        }
        return;
      }

      if (remaining <= 0.35 && crossfadeNavTriggeredForUrl !== next.url) {
        crossfadeNavTriggeredForUrl = next.url;
        crossfadePhase = "HANDOFF";
        postCrossfadeState("HANDOFF", next.url, next.title);
        try {
          video.volume = 0;
          window.location.assign(next.url);
        } catch (_) {
          restoreVolume(video);
          resetCrossfade("handoff_error");
        }
      }
    }

    // Event-driven in-player and Shorts ad skipper (no polling loops or observers).
    var adSavedMediaState = new WeakMap();
    var MAX_SKIPPABLE_AD_DURATION_SEC = 180;
    var SKIP_BUTTON_SEL = ".ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, .ytp-ad-skip-button-slot button, [class*='skip-ad-button']";

    function isProvableAdPlaying(video) {
      if (!video || !video.closest) return false;
      try {
        var reel = video.closest("ytm-reel-video-renderer, ytd-reel-video-renderer");
        if (reel) {
          var isAdAttr = reel.getAttribute("is-ad");
          if (isAdAttr === "false") return false;
          if (reel.hasAttribute("is-ad")) return true;
          var badges = reel.querySelectorAll("ytm-ad-badge-view-model, ad-badge-view-model, ytm-promoted-sparkles-web-renderer");
          for (var i = 0; i < badges.length; i++) {
            if (isElementVisible(badges[i])) return true;
          }
          return false;
        }
        var adPlayer = video.closest(".html5-video-player.ad-showing, .html5-video-player.ad-interrupting, .ad-showing, .ad-interrupting");
        if (adPlayer) {
          // Guard against stale .ad-showing class lingering after YouTube swaps back to a long main video/song.
          var dur = video.duration;
          if (Number.isFinite(dur) && dur > MAX_SKIPPABLE_AD_DURATION_SEC) {
            return false;
          }
          return true;
        }
      } catch (_) {}
      return false;
    }

    function restoreAdSavedState(video) {
      if (!video || !adSavedMediaState.has(video)) return;
      var saved = adSavedMediaState.get(video);
      adSavedMediaState.delete(video);
      try {
        video.muted = saved.muted;
        var currentRate = (typeof video.playbackRate === "number" && Number.isFinite(video.playbackRate)) ? video.playbackRate : 1;
        var targetRate = (Number.isFinite(saved.playbackRate) && saved.playbackRate > 0 && saved.playbackRate < 8) ? saved.playbackRate : 1;
        if (Math.abs(currentRate - targetRate) > 0.01) {
          video.playbackRate = targetRate;
        }
      } catch (_) {}
    }

    function handlePotentialAdVideo(video) {
      if (!video || video.tagName !== "VIDEO") return;
      if (!isProvableAdPlaying(video)) {
        restoreAdSavedState(video);
        return;
      }
      try {
        var playerRoot = video.closest(".html5-video-player, ytm-reel-video-renderer, ytd-reel-video-renderer") || doc;
        var skipBtn = playerRoot.querySelector ? playerRoot.querySelector(SKIP_BUTTON_SEL) : null;
        if (skipBtn && typeof skipBtn.click === "function") {
          skipBtn.click();
        }
        if (!adSavedMediaState.has(video)) {
          var safeRate = (Number.isFinite(video.playbackRate) && video.playbackRate > 0 && video.playbackRate < 8)
            ? video.playbackRate
            : 1;
          adSavedMediaState.set(video, {
            muted: !!video.muted,
            playbackRate: safeRate
          });
        }
        video.muted = true;
        if (video.playbackRate < 8) {
          video.playbackRate = 16;
        }
        var srcKey = String(video.currentSrc || video.src || "") + "|" + String(Math.round((Number(video.duration) || 0) * 10));
        if (!isMusicYoutubeHost() &&
            !video.seeking &&
            video.readyState >= 2 &&
            lastAdSeekedSrc !== srcKey &&
            Number.isFinite(video.duration) &&
            video.duration > 0.3 &&
            video.duration <= MAX_SKIPPABLE_AD_DURATION_SEC &&
            video.currentTime < video.duration - 0.15) {
          lastAdSeekedSrc = srcKey;
          video.currentTime = Math.max(0, video.duration - 0.05);
        }
      } catch (_) {}
    }

    function onCaptureMediaEvent(e) {
      var target = e && e.target;
      if (!target || target.tagName !== "VIDEO") return;
      if (e.type === "loadstart" || e.type === "emptied") {
        lastAdSeekedSrc = "";
        restoreAdSavedState(target);
        restoreVolume(target);
        return;
      }
      if (e.type === "timeupdate") {
        var now = Date.now();
        if (now - lastAdCheckTs < 250) return;
        lastAdCheckTs = now;
        if (!isShortsPage() && !adSavedMediaState.has(target)) {
          var player = doc.querySelector(".ad-showing, .ad-interrupting");
          if (!player) return;
        }
      }
      handlePotentialAdVideo(target);
    }
    doc.addEventListener("loadstart", onCaptureMediaEvent, true);
    doc.addEventListener("emptied", onCaptureMediaEvent, true);
    doc.addEventListener("play", onCaptureMediaEvent, true);
    doc.addEventListener("playing", onCaptureMediaEvent, true);
    doc.addEventListener("loadedmetadata", onCaptureMediaEvent, true);
    doc.addEventListener("canplay", onCaptureMediaEvent, true);
    doc.addEventListener("durationchange", onCaptureMediaEvent, true);
    doc.addEventListener("timeupdate", onCaptureMediaEvent, true);

    function detachBoundVideoListeners() {
      if (!boundVideoEl || !boundVideoHandlers) return;
      try {
        boundVideoEl.removeEventListener("timeupdate", boundVideoHandlers.timeupdate);
        boundVideoEl.removeEventListener("pause", boundVideoHandlers.pause);
        boundVideoEl.removeEventListener("seeked", boundVideoHandlers.seeked);
        boundVideoEl.removeEventListener("playing", boundVideoHandlers.playing);
        boundVideoEl.removeEventListener("ended", boundVideoHandlers.ended);
        boundVideoEl.removeEventListener("error", boundVideoHandlers.error);
      } catch (_) {}
      boundVideoHandlers = null;
    }

    function bindActiveVideoListeners() {
      var video = findMainVideo();
      if (!video || video === boundVideoEl) return;
      detachBoundVideoListeners();
      boundVideoEl = video;
      handlePotentialAdVideo(video);
      var handlers = {
        timeupdate: function () {
          handleCrossfadeTick(video);
        },
        pause: function () {
          if (!video.ended && crossfadePhase === "FADING_OUT") {
            resetCrossfade("paused");
          }
        },
        seeked: function () {
          if (crossfadePhase === "FADING_OUT" || crossfadePhase === "FADING_IN") {
            resetCrossfade("seeked");
          }
          restoreVolume(video);
        },
        playing: function () {
          if (!isProvableAdPlaying(video)) {
            restoreAdSavedState(video);
          }
          if (!crossfadeFadeInActive && crossfadePhase !== "FADING_OUT") {
            restoreVolume(video);
          }
        },
        ended: function () {
          restoreAdSavedState(video);
          if (isShortsPage() || isMusicYoutubeHost()) {
            restoreVolume(video);
            return;
          }
          if (backgroundPlayEnabled && crossfadeEnabled && crossfadeTargetUrl && crossfadeNavTriggeredForUrl !== crossfadeTargetUrl) {
            crossfadeNavTriggeredForUrl = crossfadeTargetUrl;
            postCrossfadeState("HANDOFF", crossfadeTargetUrl, crossfadeTargetTitle);
            try {
              window.location.assign(crossfadeTargetUrl);
            } catch (_) {
              restoreVolume(video);
              resetCrossfade("ended_error");
            }
          } else {
            restoreVolume(video);
          }
        },
        error: function () {
          restoreAdSavedState(video);
          restoreVolume(video);
          resetCrossfade("media_error");
        }
      };
      boundVideoHandlers = handlers;
      video.addEventListener("timeupdate", handlers.timeupdate, { passive: true });
      video.addEventListener("pause", handlers.pause, { passive: true });
      video.addEventListener("seeked", handlers.seeked, { passive: true });
      video.addEventListener("playing", handlers.playing, { passive: true });
      video.addEventListener("ended", handlers.ended, { passive: true });
      video.addEventListener("error", handlers.error, { passive: true });
    }

    function sendProbe(video) {
      safeSend({
        type: "video_probe_result",
        pageUrl: window.location.href || "",
        hasVideo: !!video,
        videoWidth: video ? (Number(video.videoWidth) || 0) : 0,
        readyState: video ? (Number(video.readyState) || 0) : 0,
        hasError: !!(video && video.error),
        currentTime: video && Number.isFinite(video.currentTime) ? video.currentTime : 0,
        paused: video ? !!video.paused : true
      });
    }

    function applyMediaConfig(cfg) {
      if (!cfg) return;
      if (typeof cfg.backgroundPlayEnabled === "boolean") {
        backgroundPlayEnabled = cfg.backgroundPlayEnabled;
      }
      if (typeof cfg.crossfadeEnabled === "boolean") {
        crossfadeEnabled = cfg.crossfadeEnabled;
      }
      if (typeof cfg.crossfadeSeconds === "number" && Number.isFinite(cfg.crossfadeSeconds)) {
        crossfadeSeconds = Math.max(1, Math.min(12, Math.round(cfg.crossfadeSeconds)));
      }
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("settings_disabled");
      }
      if (cfg && typeof cfg.standaloneAppMode === "boolean") {
        applyStandaloneFlag(cfg.standaloneAppMode);
      }
    }

    if (detectDisplayModeStandalone()) {
      applyStandaloneFlag(true);
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
      try {
        browser.runtime.sendMessage({
          type: "get_media_config",
          pageUrl: window.location.href || ""
        }).then(function (resp) {
          applyMediaConfig(resp);
        }).catch(function () {});
      } catch (_) {}
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener(function (msg) {
        try {
          if (!msg) return;
          if (msg.action === "apply_media_config") {
            applyMediaConfig(msg);
            return;
          }
          if (msg.action === "apply_standalone_mode") {
            applyStandaloneFlag(!!msg.active);
            return;
          }
          if (msg.action === "close_player_overlay") {
            closeOpenOverlaySafely();
            return;
          }
          if (msg.action === "cancel_crossfade") {
            resetCrossfade(msg.reason || "manual_cancel");
            return;
          }
          if (msg.action !== "video_command") return;
          var video = findMainVideo();
          if (msg.command === "request_state") {
            sendProbe(video);
            return;
          }
          if (!video) {
            sendProbe(null);
            return;
          }
          bindActiveVideoListeners();
          if (msg.command === "set_ducked") {
            var factor = (typeof msg.value === "number" && Number.isFinite(msg.value)) ? Math.max(0.05, Math.min(1, msg.value)) : 0.25;
            if (!isDucked) {
              var curV = (typeof video.volume === "number" && Number.isFinite(video.volume) && video.volume > 0) ? video.volume : 1;
              duckBaseVolume = curV;
              isDucked = true;
            }
            try { video.volume = Math.max(0.05, Math.min(1, duckBaseVolume * factor)); } catch (_) {}
            return;
          }
          if (msg.command === "unduck") {
            isDucked = false;
            try {
              var restoreTo = (Number.isFinite(duckBaseVolume) && duckBaseVolume > 0) ? duckBaseVolume : 1;
              video.volume = Math.max(0.05, Math.min(1, restoreTo));
            } catch (_) {}
            duckBaseVolume = 1;
            return;
          }
          if (msg.command === "seek_to") {
            if (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value >= 0) {
              try {
                var target = Number.isFinite(video.duration) && video.duration > 0
                  ? Math.min(msg.value, Math.max(0, video.duration - 0.1))
                  : msg.value;
                video.currentTime = Math.max(0, target);
              } catch (_) {}
            }
            sendProbe(video);
            return;
          }
          if (msg.command !== "recover_video" && msg.command !== "restore_time") return;
          var targetSec = (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value >= 0) ? msg.value : -1;
          var wantPlaying = (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : null;

          var applyState = function () {
            try {
              isDucked = false;
              restoreVolume(video);
              if (targetSec >= 0 && Math.abs((video.currentTime || 0) - targetSec) > 1.0) {
                if (Number.isFinite(video.duration) && video.duration > 1.0) {
                  video.currentTime = Math.min(targetSec, Math.max(0, video.duration - 0.5));
                } else {
                  video.currentTime = targetSec;
                }
              }
              if (wantPlaying === true && video.paused) {
                var p = video.play();
                if (p && typeof p.catch === "function") p.catch(function () {});
              } else if (wantPlaying === false && !video.paused) {
                video.pause();
              }
            } catch (_) {}
          };

          if (video.readyState >= 1) {
            applyState();
          } else if (targetSec >= 0 || wantPlaying !== null) {
            video.addEventListener("loadedmetadata", applyState, { once: true });
          }

          sendProbe(video);
        } catch (_) {}
      });
    }
  } catch (_) {}
})();
