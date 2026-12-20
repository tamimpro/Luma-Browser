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

    function buildStyleCss() {
      return (
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, " +
        ".mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer, " +
        "ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, " +
        "ytm-companion-ad-renderer, .ytp-ad-overlay-container, .ytp-ad-text-overlay " +
        "{ display: none !important; }" +
        // Cosmetic YouTube Premium header logo (desktop & mobile) - pure CSS, preserves
        // exact element dimensions, hitbox, href, country code, and home-tap behavior.
        ":root { --luma-yt-premium-logo: " + PREMIUM_SVG_LIGHT + "; }" +
        "html[dark], ytd-app[dark], body[dark], html.dark-theme, ytm-app[dark], " +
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

    // Emit passive scroll metrics so the browser chrome smoothly hides/reveals on YouTube.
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
        safeSend({
          type: "page_scroll_metrics",
          pageUrl: window.location.href || "",
          scrollHeight: Math.round(scrollHeight),
          viewportHeight: Math.round(viewportHeight),
          scrollY: Math.round(Math.max(0, scrollY))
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
    } else {
      window.addEventListener("DOMContentLoaded", initListeners, { once: true });
    }
    window.addEventListener("DOMContentLoaded", initListeners, { once: true });
    window.addEventListener("pageshow", initListeners, { passive: true });
    window.addEventListener("yt-navigate-finish", function () {
      var nextUrl = window.location.href || "";
      if (crossfadeNavTriggeredForUrl && nextUrl.indexOf("watch") !== -1 && nextUrl !== crossfadeSourceUrl) {
        crossfadeFadeInActive = crossfadeEnabled && backgroundPlayEnabled;
        crossfadePhase = crossfadeFadeInActive ? "FADING_IN" : "IDLE";
        crossfadeNavTriggeredForUrl = "";
        postCrossfadeState(crossfadePhase, nextUrl, "");
      } else if (nextUrl !== crossfadeSourceUrl) {
        resetCrossfade("navigation");
      }
      initListeners();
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

    function isFullscreenToggleClick(target) {
      if (!target || typeof target.closest !== "function") return false;
      var btn = target.closest(
        ".ytp-fullscreen-button, button.fullscreen-icon, [aria-label*='Exit full screen' i], [aria-label*='Exit fullscreen' i]"
      );
      if (btn) return true;
      if (doc.fullscreenElement || doc.webkitFullscreenElement) {
        var anyFsBtn = target.closest(
          "button[aria-label*='Full screen' i], button[aria-label*='Fullscreen' i], .player-control-fullscreen-button"
        );
        if (anyFsBtn) return true;
      }
      return false;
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
      reportOverlayState();
    }, true);

    function handleYoutubeFullscreenChange() {
      if (!doc.fullscreenElement && !doc.webkitFullscreenElement) {
        reportOverlayState(false);
      }
    }
    doc.addEventListener("fullscreenchange", handleYoutubeFullscreenChange, { passive: true });
    doc.addEventListener("webkitfullscreenchange", handleYoutubeFullscreenChange, { passive: true });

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
      if (!video) return;
      try {
        if (Math.abs((video.volume || 1) - 1) > 0.005) {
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
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("disabled");
        return;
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

    function bindActiveVideoListeners() {
      var video = findMainVideo();
      if (!video || video === boundVideoEl) return;
      boundVideoEl = video;
      video.addEventListener("timeupdate", function () {
        handleCrossfadeTick(video);
      }, { passive: true });
      video.addEventListener("pause", function () {
        if (!video.ended && crossfadePhase === "FADING_OUT") {
          resetCrossfade("paused");
        }
      }, { passive: true });
      video.addEventListener("seeked", function () {
        if (crossfadePhase === "FADING_OUT" || crossfadePhase === "FADING_IN") {
          resetCrossfade("seeked");
        }
      }, { passive: true });
      video.addEventListener("ended", function () {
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
      }, { passive: true });
      video.addEventListener("error", function () {
        restoreVolume(video);
        resetCrossfade("media_error");
      }, { passive: true });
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
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
      try {
        browser.runtime.sendMessage({ type: "get_media_config" }).then(function (resp) {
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
          if (msg.action === "close_player_overlay") {
            closeOpenOverlaySafely();
            return;
          }
          if (msg.action === "cancel_crossfade") {
            resetCrossfade(msg.reason || "manual_cancel");
            return;
          }
          if (msg.action !== "video_command") return;
          if (msg.command !== "recover_video" && msg.command !== "restore_time") return;
          var video = findMainVideo();
          if (!video) {
            sendProbe(null);
            return;
          }
          bindActiveVideoListeners();
          var targetSec = (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value > 0) ? msg.value : -1;
          var wantPlaying = (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : null;

          var applyState = function () {
            try {
              restoreVolume(video);
              if (targetSec > 0 && Math.abs((video.currentTime || 0) - targetSec) > 1.0) {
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
          } else if (targetSec > 0 || wantPlaying !== null) {
            video.addEventListener("loadedmetadata", applyState, { once: true });
          }

          sendProbe(video);
        } catch (_) {}
      });
    }
  } catch (_) {}
})();
