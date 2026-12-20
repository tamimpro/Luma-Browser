// Hides YouTube mobile "Open App" upsell banners and ad slots via static CSS (zero polling),
// applies a strictly cosmetic YouTube Premium header logo swap (pure CSS, light/dark,
// desktop/mobile, no layout shift), exports page-safe visibility getters for background
// playback in GeckoView, and handles event-driven video decoder recovery probes.
(function () {
  try {
    var PREMIUM_SVG_LIGHT =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%230F0F0F' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";
    var PREMIUM_SVG_DARK =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%23FFFFFF' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";

    function buildStyleCss() {
      return (
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, " +
        ".mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer, " +
        "ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, " +
        "ytm-companion-ad-renderer, .ytp-ad-overlay-container, .ytp-ad-text-overlay " +
        "{ display: none !important; }" +
        // Cosmetic YouTube Premium header logo (desktop & mobile) — pure CSS, preserves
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
        // Mobile header logo — never forces display on ytm-home-logo so search/watch hide works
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

    if (document.documentElement) {
      injectStyle();
    } else {
      window.addEventListener("DOMContentLoaded", injectStyle, { once: true });
    }
    window.addEventListener("DOMContentLoaded", injectStyle, { once: true });
    window.addEventListener("pageshow", injectStyle, { passive: true });
    window.addEventListener("yt-navigate-finish", injectStyle, { passive: true });

    // Export getters into the page compartment via Gecko's exportFunction so YouTube's
    // bootstrap JS never throws Xray "Permission denied" when reading document.hidden
    // or document.visibilityState.
    var doc = window.document;
    var targetDoc = doc.wrappedJSObject || doc;
    if (typeof exportFunction === "function") {
      try {
        var hiddenGetter = exportFunction(function () { return false; }, window);
        var stateGetter = exportFunction(function () { return "visible"; }, window);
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

    // Prevent YouTube from pausing audio/video when the app moves to the background.
    window.addEventListener("visibilitychange", function (e) {
      if (doc.hidden) {
        e.stopImmediatePropagation();
      }
    }, true);
    doc.addEventListener("visibilitychange", function (e) {
      if (doc.hidden) {
        e.stopImmediatePropagation();
      }
    }, true);

    // Event-driven video recovery probe & position/play-state restore (zero polling/timers).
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

    function sendProbe(video) {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      try {
        browser.runtime.sendMessage({
          type: "video_probe_result",
          pageUrl: window.location.href || "",
          hasVideo: !!video,
          videoWidth: video ? (Number(video.videoWidth) || 0) : 0,
          readyState: video ? (Number(video.readyState) || 0) : 0,
          hasError: !!(video && video.error),
          currentTime: video && Number.isFinite(video.currentTime) ? video.currentTime : 0,
          paused: video ? !!video.paused : true
        }).catch(function () {});
      } catch (_) {}
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener(function (msg) {
        try {
          if (!msg || msg.action !== "video_command") return;
          if (msg.command !== "recover_video" && msg.command !== "restore_time") return;
          var video = findMainVideo();
          if (!video) {
            sendProbe(null);
            return;
          }
          var targetSec = (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value > 0) ? msg.value : -1;
          var wantPlaying = (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : null;

          var applyState = function () {
            try {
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
