// Hides YouTube mobile "Open App" upsell banners and preserves background playback cleanly.
(function () {
  try {
    function injectStyle() {
      var target = document.head || document.documentElement;
      if (!target || document.getElementById("luma-yt-clean-style")) return;
      var style = document.createElement("style");
      style.id = "luma-yt-clean-style";
      style.textContent =
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, .mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer { display: none !important; }";
      target.appendChild(style);
    }

    if (document.documentElement) {
      injectStyle();
    } else {
      window.addEventListener("DOMContentLoaded", injectStyle, { once: true });
    }

    var doc = window.document;
    var targetDoc = doc.wrappedJSObject || doc;
    try {
      Object.defineProperty(targetDoc, "hidden", {
        configurable: true,
        get: function () { return false; }
      });
      Object.defineProperty(targetDoc, "visibilityState", {
        configurable: true,
        get: function () { return "visible"; }
      });
    } catch (_) {}

    window.addEventListener("visibilitychange", function (e) {
      e.stopImmediatePropagation();
    }, true);
    doc.addEventListener("visibilitychange", function (e) {
      e.stopImmediatePropagation();
    }, true);
  } catch (_) {}
})();
