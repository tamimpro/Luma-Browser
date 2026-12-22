// Detects Web App Manifest, icons, theme colors, scope, display mode, and service worker availability.
// Runs at document_idle in page frames; reports metadata safely to the extension background script.
(function () {
  "use strict";
  if (window !== window.top) return;

  let lastReportedKey = "";
  let detectTimer = null;

  function pickMetaContent(selector) {
    try {
      const el = document.querySelector(selector);
      return el ? (el.getAttribute("content") || "").trim() : "";
    } catch (_) {
      return "";
    }
  }

  function resolveUrl(base, rel) {
    try {
      if (!rel) return "";
      const u = new URL(rel, base).href;
      return (u.startsWith("https://") || u.startsWith("http://")) ? u : "";
    } catch (_) {
      return "";
    }
  }

  function findFallbackIcon(pageUrl) {
    try {
      const selectors = [
        'link[rel~="apple-touch-icon"][href]',
        'link[rel~="apple-touch-icon-precomposed"][href]',
        'link[rel~="icon"][sizes*="192"][href]',
        'link[rel~="icon"][sizes*="180"][href]',
        'link[rel~="icon"][href]',
        'link[rel~="shortcut"][href]'
      ];
      for (let i = 0; i < selectors.length; i++) {
        const el = document.querySelector(selectors[i]);
        if (el) {
          const resolved = resolveUrl(pageUrl, el.getAttribute("href") || "");
          if (resolved) return resolved;
        }
      }
      return resolveUrl(pageUrl, "/favicon.ico");
    } catch (_) {
      return "";
    }
  }

  async function checkServiceWorker() {
    try {
      if (!("serviceWorker" in navigator) || !navigator.serviceWorker.getRegistrations) {
        return false;
      }
      const regs = await navigator.serviceWorker.getRegistrations();
      return Array.isArray(regs) && regs.length > 0;
    } catch (_) {
      return false;
    }
  }

  async function detectManifestAndReport() {
    try {
      const pageUrl = location.href;
      if (!pageUrl.startsWith("https://") && !pageUrl.startsWith("http://")) return;

      const manifestLink = document.querySelector('link[rel="manifest"][href]');
      const manifestUrl = manifestLink ? resolveUrl(pageUrl, manifestLink.getAttribute("href") || "") : "";
      const themeMeta = pickMetaContent('meta[name="theme-color"]');
      const appNameMeta = pickMetaContent('meta[name="application-name"]') ||
        pickMetaContent('meta[property="og:site_name"]') ||
        pickMetaContent('meta[name="apple-mobile-web-app-title"]');
      const fallbackIconUrl = findFallbackIcon(pageUrl);
      const hasServiceWorker = await checkServiceWorker();

      let payload = {
        type: "pwa_manifest_detected",
        pageUrl: pageUrl,
        manifestUrl: manifestUrl,
        name: appNameMeta || document.title || "",
        shortName: appNameMeta || "",
        startUrl: pageUrl,
        scope: "",
        display: "browser",
        themeColor: themeMeta,
        backgroundColor: "",
        icons: [],
        fallbackIconUrl: fallbackIconUrl,
        hasServiceWorker: hasServiceWorker,
        isSecureContext: !!window.isSecureContext
      };

      if (manifestUrl) {
        try {
          const resp = await fetch(manifestUrl, { credentials: "same-origin", cache: "force-cache" });
          if (resp && resp.ok) {
            const text = await resp.text();
            if (text && text.length < 262144) {
              const m = JSON.parse(text);
              if (m && typeof m === "object") {
                if (typeof m.name === "string" && m.name.trim()) payload.name = m.name.trim();
                if (typeof m.short_name === "string" && m.short_name.trim()) payload.shortName = m.short_name.trim();
                if (typeof m.start_url === "string" && m.start_url.trim()) {
                  payload.startUrl = resolveUrl(manifestUrl, m.start_url.trim()) || pageUrl;
                }
                if (typeof m.scope === "string" && m.scope.trim()) {
                  payload.scope = resolveUrl(manifestUrl, m.scope.trim()) || "";
                }
                if (typeof m.display === "string" && m.display.trim()) {
                  payload.display = m.display.trim().toLowerCase();
                }
                if (typeof m.theme_color === "string" && m.theme_color.trim()) {
                  payload.themeColor = m.theme_color.trim();
                }
                if (typeof m.background_color === "string" && m.background_color.trim()) {
                  payload.backgroundColor = m.background_color.trim();
                }
                if (Array.isArray(m.icons)) {
                  payload.icons = m.icons
                    .slice(0, 16)
                    .map((ic) => ({
                      src: resolveUrl(manifestUrl, (ic && ic.src) ? String(ic.src) : ""),
                      sizes: (ic && ic.sizes) ? String(ic.sizes) : "",
                      type: (ic && ic.type) ? String(ic.type) : "",
                      purpose: (ic && ic.purpose) ? String(ic.purpose) : "any"
                    }))
                    .filter((ic) => !!ic.src);
                }
              }
            }
          }
        } catch (_) {}
      }

      // Special optimization metadata for YouTube mobile web app mode (no ad-blocking change).
      const host = location.hostname.toLowerCase();
      if (host === "m.youtube.com" || host === "www.youtube.com" || host === "youtube.com") {
        if (!payload.shortName) payload.shortName = "YouTube";
        if (!payload.name) payload.name = "YouTube";
        payload.startUrl = "https://m.youtube.com/";
        payload.scope = "https://m.youtube.com/";
        payload.display = "standalone";
        if (!payload.themeColor) payload.themeColor = "#0F0F0F";
        if (!payload.backgroundColor) payload.backgroundColor = "#0F0F0F";
      }

      const key = `${payload.pageUrl}|${payload.manifestUrl}|${payload.shortName}|${payload.display}|${payload.hasServiceWorker}`;
      if (key === lastReportedKey) return;
      lastReportedKey = key;

      if (browser && browser.runtime && browser.runtime.sendMessage) {
        browser.runtime.sendMessage(payload).catch(() => {});
      }
    } catch (_) {}
  }

  function scheduleDetect() {
    if (detectTimer) clearTimeout(detectTimer);
    detectTimer = setTimeout(detectManifestAndReport, 350);
  }

  scheduleDetect();
  window.addEventListener("load", scheduleDetect, { passive: true });
  document.addEventListener("visibilitychange", () => {
    if (!document.hidden) scheduleDetect();
  }, { passive: true });
  // Detect SPA route changes cleanly without polling loops.
  try {
    const origPush = history.pushState;
    if (typeof origPush === "function") {
      history.pushState = function () {
        const res = origPush.apply(this, arguments);
        scheduleDetect();
        return res;
      };
    }
    const origReplace = history.replaceState;
    if (typeof origReplace === "function") {
      history.replaceState = function () {
        const res = origReplace.apply(this, arguments);
        scheduleDetect();
        return res;
      };
    }
    window.addEventListener("popstate", scheduleDetect, { passive: true });
  } catch (_) {}
})();
