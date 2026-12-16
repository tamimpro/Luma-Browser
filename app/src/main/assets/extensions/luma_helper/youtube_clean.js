// Hides YouTube mobile "Open App" upsell banners and ad slots via static CSS (zero polling)
// and exports page-safe visibility getters for background playback in GeckoView.
(function () {
  try {
    function injectStyle() {
      var target = document.head || document.documentElement;
      if (!target || document.getElementById("luma-yt-clean-style")) return;
      var style = document.createElement("style");
      style.id = "luma-yt-clean-style";
      style.textContent =
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, " +
        ".mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer, " +
        "ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, " +
        "ytm-companion-ad-renderer, .ytp-ad-overlay-container, .ytp-ad-text-overlay " +
        "{ display: none !important; }";
      target.appendChild(style);
    }

    if (document.documentElement) {
      injectStyle();
    } else {
      window.addEventListener("DOMContentLoaded", injectStyle, { once: true });
    }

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
  } catch (_) {}
})();
