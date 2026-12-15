// Hides YouTube mobile "Open App" upsell banners safely in isolated content script world.
(function () {
  try {
    const styleId = "luma-yt-clean-style";
    if (!document.getElementById(styleId)) {
      const style = document.createElement("style");
      style.id = styleId;
      style.textContent = `
        ytm-app-install-banner,
        ytm-smart-app-banner,
        .ytm-app-install-banner,
        .mobile-topbar-header-open-app-button,
        ytm-upsell-dialog-renderer {
          display: none !important;
        }
      `;
      (document.head || document.documentElement).appendChild(style);
    }
  } catch (_) {}
})();
