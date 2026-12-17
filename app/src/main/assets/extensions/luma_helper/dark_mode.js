// LumaBrowser Smart Dark Websites content script (runs at document_start).
// 1. Eliminates white flashes before first paint when a dark theme is active.
// 2. Respects native dark mode first (sites supporting prefers-color-scheme: dark or dark backgrounds).
// 3. Applies smart, luminance-aware forced dark styling for light sites WITHOUT global invert(),
//    keeping images, videos, canvas, SVG, and logos natural and readable.
// 4. Pauses DOM scanning while fullscreen video plays so playback stays silky smooth.
(function () {
  "use strict";

  const INIT_STYLE_ID = "luma-dark-init-style";
  const SMART_STYLE_ID = "luma-dark-smart-style";
  const CACHE_KEY_PREFIX = "__luma_dark_cfg_v1:";

  let darkEnabled = false;
  let hostDisabled = false;
  let fullscreenPaused = false;
  let currentMode = "off"; // "off" | "native" | "smart"
  let scanTimer = null;
  let observer = null;
  let configLoaded = false;

  const pageHost = (location.hostname || "").toLowerCase().replace(/^(www\.|m\.)/, "");
  const isYoutube = pageHost === "youtube.com" || pageHost.endsWith(".youtube.com") || pageHost === "youtu.be";

  function readCachedHint() {
    try {
      const raw = sessionStorage.getItem(CACHE_KEY_PREFIX + pageHost);
      if (!raw) return null;
      return JSON.parse(raw);
    } catch (_) {
      return null;
    }
  }

  function writeCachedHint(enabled, disabledForHost) {
    try {
      sessionStorage.setItem(
        CACHE_KEY_PREFIX + pageHost,
        JSON.stringify({ enabled: !!enabled, disabledForHost: !!disabledForHost })
      );
    } catch (_) {}
  }

  function getRootParent() {
    return document.head || document.documentElement;
  }

  function removeStyleById(id) {
    const el = document.getElementById(id);
    if (el && el.parentNode) {
      el.parentNode.removeChild(el);
    }
  }

  function ensureInitStyle() {
    if (document.getElementById(INIT_STYLE_ID)) return;
    const parent = getRootParent();
    if (!parent) return;
    const style = document.createElement("style");
    style.id = INIT_STYLE_ID;
    style.textContent = [
      "html { background-color: #0E1322 !important; color-scheme: dark !important; }",
      "body { background-color: #0E1322; color: #E8EDF7; }"
    ].join("\n");
    parent.appendChild(style);
  }

  function parseRgba(colorStr) {
    if (!colorStr || typeof colorStr !== "string") return null;
    if (colorStr === "transparent") return { r: 0, g: 0, b: 0, a: 0 };
    const m = colorStr.match(/rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)/i);
    if (!m) return null;
    return {
      r: Number(m[1]),
      g: Number(m[2]),
      b: Number(m[3]),
      a: m[4] === undefined ? 1 : Number(m[4])
    };
  }

  function relativeLuminance(rgb) {
    if (!rgb || rgb.a < 0.08) return -1;
    const toLin = (c) => {
      const v = c / 255;
      return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    };
    return 0.2126 * toLin(rgb.r) + 0.7152 * toLin(rgb.g) + 0.0722 * toLin(rgb.b);
  }

  function detectNativeDarkSite() {
    try {
      // YouTube already honors prefers-color-scheme: dark natively via GeckoView COLOR_SCHEME_DARK.
      if (isYoutube && window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
        return true;
      }

      const root = document.documentElement;
      const body = document.body;
      if (!root) return false;

      // Temporarily detach our styles while inspecting the page's natural computed palette
      const initEl = document.getElementById(INIT_STYLE_ID);
      const smartEl = document.getElementById(SMART_STYLE_ID);
      if (initEl) initEl.disabled = true;
      if (smartEl) smartEl.disabled = true;

      let isNative = false;
      try {
        const rootStyle = getComputedStyle(root);
        const bodyStyle = body ? getComputedStyle(body) : null;
        const bodyBg = bodyStyle ? parseRgba(bodyStyle.backgroundColor) : null;
        const rootBg = parseRgba(rootStyle.backgroundColor);
        const bodyLum = relativeLuminance(bodyBg);
        const rootLum = relativeLuminance(rootBg);

        // If page's natural background is already dark, respect its native dark design
        if (bodyLum >= 0 && bodyLum < 0.26) {
          isNative = true;
        } else if (bodyLum < 0 && rootLum >= 0 && rootLum < 0.26) {
          isNative = true;
        } else {
          // Check explicit meta color-scheme or CSS color-scheme: dark when background is transparent/browser-default
          const metaCs = document.querySelector('meta[name="color-scheme"]');
          const metaVal = (metaCs && metaCs.getAttribute("content") || "").toLowerCase();
          const cssCs = (rootStyle.colorScheme || "").toLowerCase();
          if ((metaVal.includes("dark") || cssCs.includes("dark")) && bodyLum < 0 && rootLum < 0) {
            isNative = true;
          }
          // Common explicit dark theme attributes on html/body
          const attrText = [
            root.getAttribute("data-theme") || "",
            root.getAttribute("data-color-mode") || "",
            root.getAttribute("theme") || "",
            root.className || "",
            body ? (body.getAttribute("data-theme") || "") : ""
          ].join(" ").toLowerCase();
          if (/\bdark\b/.test(attrText) && bodyLum < 0.34 && rootLum < 0.34) {
            isNative = true;
          }
        }
      } finally {
        if (initEl) initEl.disabled = false;
        if (smartEl) smartEl.disabled = false;
      }
      return isNative;
    } catch (_) {
      return false;
    }
  }

  const SMART_DARK_CSS = `
    :root, html {
      color-scheme: dark !important;
      background-color: #0E1322 !important;
      color: #E8EDF7 !important;
    }
    body {
      background-color: #0E1322 !important;
      color: #E8EDF7 !important;
    }
    /* Light structural containers darkened cleanly without touching media */
    [data-luma-surface="light"] {
      background-color: #151C30 !important;
      color: #E8EDF7 !important;
      border-color: #2A3656 !important;
    }
    [data-luma-surface="elevated"] {
      background-color: #1C2540 !important;
      color: #EEF3FC !important;
      border-color: #324168 !important;
    }
    header, nav, main, article, section, aside, footer, dialog, [role="dialog"], [role="menu"], [role="listbox"] {
      border-color: #2A3656 !important;
    }
    h1, h2, h3, h4, h5, h6, p, li, dt, dd, span, label, legend, blockquote, figcaption, td, th, caption {
      color: inherit;
    }
    [data-luma-text="dark"] {
      color: #E8EDF7 !important;
    }
    [data-luma-text="muted"] {
      color: #B4C1DB !important;
    }
    a, a:link {
      color: #7DB2FF !important;
    }
    a:visited {
      color: #B99BFF !important;
    }
    input, textarea, select, [contenteditable="true"] {
      background-color: #1B233B !important;
      color: #F0F4FC !important;
      border-color: #384973 !important;
      caret-color: #7DB2FF !important;
    }
    input::placeholder, textarea::placeholder {
      color: #8F9EBD !important;
    }
    button, [role="button"], input[type="submit"], input[type="button"], input[type="reset"] {
      border-color: #36466E !important;
    }
    [data-luma-surface="light-btn"] {
      background-color: #222D4A !important;
      color: #F0F4FC !important;
    }
    pre, code, kbd, samp {
      background-color: #12182A !important;
      color: #DDE7FA !important;
      border-color: #2A3656 !important;
    }
    table {
      background-color: #141B2E !important;
      color: #E8EDF7 !important;
      border-color: #2A3656 !important;
    }
    th {
      background-color: #1C2540 !important;
      color: #F2F6FF !important;
      border-color: #2E3C60 !important;
    }
    td {
      border-color: #25314F !important;
    }
    hr {
      border-color: #2A3656 !important;
    }
    /* Strict protection: NEVER invert or wash out images, videos, canvas, SVG, or icons */
    img, picture, video, canvas, svg, iframe, embed, object, [role="img"] {
      filter: none !important;
      background-image: revert;
    }
  `;

  function ensureSmartStyle() {
    if (document.getElementById(SMART_STYLE_ID)) return;
    const parent = getRootParent();
    if (!parent) return;
    const style = document.createElement("style");
    style.id = SMART_STYLE_ID;
    style.textContent = SMART_DARK_CSS;
    parent.appendChild(style);
  }

  function clearSmartMarkers() {
    try {
      const marked = document.querySelectorAll("[data-luma-surface],[data-luma-text]");
      for (let i = 0; i < marked.length; i++) {
        marked[i].removeAttribute("data-luma-surface");
        marked[i].removeAttribute("data-luma-text");
      }
    } catch (_) {}
  }

  function isProtectedMediaTag(tag) {
    return (
      tag === "IMG" ||
      tag === "PICTURE" ||
      tag === "VIDEO" ||
      tag === "AUDIO" ||
      tag === "CANVAS" ||
      tag === "SVG" ||
      tag === "PATH" ||
      tag === "IFRAME" ||
      tag === "SCRIPT" ||
      tag === "STYLE" ||
      tag === "LINK" ||
      tag === "META" ||
      tag === "HEAD"
    );
  }

  function scanLightElements() {
    if (currentMode !== "smart" || fullscreenPaused || !document.body) return;
    try {
      const nodes = document.body.querySelectorAll(
        "div, section, article, main, aside, header, footer, nav, ul, ol, li, dl, form, fieldset, dialog, table, thead, tbody, tr, td, th, button, a, p, span, h1, h2, h3, h4, h5, h6, label"
      );
      const maxCheck = Math.min(nodes.length, 900);
      for (let i = 0; i < maxCheck; i++) {
        const el = nodes[i];
        if (!el || isProtectedMediaTag(el.tagName)) continue;
        if (el.hasAttribute("data-luma-surface") && el.hasAttribute("data-luma-text")) continue;

        const cs = getComputedStyle(el);
        // Never darken elements with photographic/hero background images
        if (cs.backgroundImage && cs.backgroundImage !== "none" && cs.backgroundImage.indexOf("url(") !== -1) {
          continue;
        }

        if (!el.hasAttribute("data-luma-surface")) {
          const bg = parseRgba(cs.backgroundColor);
          const bgLum = relativeLuminance(bg);
          if (bgLum > 0.48) {
            const tag = el.tagName;
            if (tag === "BUTTON" || el.getAttribute("role") === "button") {
              el.setAttribute("data-luma-surface", "light-btn");
            } else if (tag === "HEADER" || tag === "NAV" || tag === "DIALOG" || el.getAttribute("role") === "dialog") {
              el.setAttribute("data-luma-surface", "elevated");
            } else {
              el.setAttribute("data-luma-surface", "light");
            }
          } else if (bgLum >= 0 && bgLum < 0.25) {
            // Preserve already-dark sections as-is
            el.setAttribute("data-luma-surface", "dark");
          }
        }

        if (!el.hasAttribute("data-luma-text")) {
          const fg = parseRgba(cs.color);
          const fgLum = relativeLuminance(fg);
          if (fgLum >= 0 && fgLum < 0.28) {
            el.setAttribute("data-luma-text", fgLum < 0.14 ? "dark" : "muted");
          }
        }
      }
    } catch (_) {}
  }

  function scheduleScan(delayMs) {
    if (currentMode !== "smart" || fullscreenPaused) return;
    if (scanTimer) clearTimeout(scanTimer);
    scanTimer = setTimeout(() => {
      scanTimer = null;
      scanLightElements();
    }, delayMs);
  }

  function stopObserver() {
    if (observer) {
      try { observer.disconnect(); } catch (_) {}
      observer = null;
    }
    if (scanTimer) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
  }

  function startObserver() {
    stopObserver();
    if (currentMode !== "smart" || fullscreenPaused || !document.body) return;
    try {
      observer = new MutationObserver(() => {
        if (!fullscreenPaused && currentMode === "smart") {
          scheduleScan(260);
        }
      });
      observer.observe(document.body, {
        childList: true,
        subtree: true
      });
    } catch (_) {}
  }

  function applyCurrentPolicy() {
    if (!darkEnabled || hostDisabled) {
      currentMode = "off";
      stopObserver();
      removeStyleById(INIT_STYLE_ID);
      removeStyleById(SMART_STYLE_ID);
      clearSmartMarkers();
      if (document.documentElement) {
        document.documentElement.removeAttribute("data-luma-dark");
      }
      return;
    }

    // If DOM is not ready yet, keep anti-white-flash init style in place.
    if (document.readyState === "loading") {
      ensureInitStyle();
      return;
    }

    // Prefer native dark mode whenever the website supports it.
    if (detectNativeDarkSite()) {
      currentMode = "native";
      stopObserver();
      removeStyleById(INIT_STYLE_ID);
      removeStyleById(SMART_STYLE_ID);
      clearSmartMarkers();
      if (document.documentElement) {
        document.documentElement.setAttribute("data-luma-dark", "native");
      }
      return;
    }

    // Light website without native dark: apply smart forced dark.
    currentMode = "smart";
    removeStyleById(INIT_STYLE_ID);
    ensureSmartStyle();
    if (document.documentElement) {
      document.documentElement.setAttribute("data-luma-dark", "smart");
    }
    scanLightElements();
    startObserver();
  }

  // Step 1: Instant zero-white-flash hint at document_start using cached state or prefers-color-scheme
  (function applyEarlyPaintGuard() {
    const cached = readCachedHint();
    if (cached) {
      darkEnabled = !!cached.enabled;
      hostDisabled = !!cached.disabledForHost;
      if (darkEnabled && !hostDisabled) {
        ensureInitStyle();
      }
      return;
    }
    try {
      if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
        darkEnabled = true;
        hostDisabled = false;
        ensureInitStyle();
      }
    } catch (_) {}
  })();

  // Step 2: Query authoritative dark-mode config from background.js
  function fetchDarkConfig() {
    try {
      browser.runtime.sendMessage({
        type: "get_dark_mode_config",
        pageUrl: location.href
      }).then((resp) => {
        if (!resp) return;
        configLoaded = true;
        darkEnabled = !!resp.darkEnabled;
        hostDisabled = !!resp.hostDisabled;
        writeCachedHint(darkEnabled, hostDisabled);
        applyCurrentPolicy();
      }).catch(() => {});
    } catch (_) {}
  }

  fetchDarkConfig();

  // Re-evaluate once DOM is ready and once styles/images finish loading
  document.addEventListener("DOMContentLoaded", () => {
    applyCurrentPolicy();
    if (!configLoaded) fetchDarkConfig();
  }, { once: true });

  window.addEventListener("load", () => {
    // Recheck in case late stylesheets implemented native dark mode or added light sections
    applyCurrentPolicy();
  }, { once: true });

  // Live updates when theme changes or per-site switch is toggled
  try {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg) return;
      if (msg.action === "apply_dark_mode") {
        darkEnabled = !!msg.darkEnabled;
        const list = Array.isArray(msg.disabledHosts) ? msg.disabledHosts : [];
        hostDisabled = list.some((h) => {
          const clean = String(h || "").toLowerCase().replace(/^(www\.|m\.)/, "");
          return clean && (clean === pageHost || pageHost.endsWith("." + clean));
        });
        configLoaded = true;
        writeCachedHint(darkEnabled, hostDisabled);
        applyCurrentPolicy();
      } else if (msg.action === "fullscreen_state") {
        fullscreenPaused = !!msg.active;
        if (fullscreenPaused) {
          stopObserver();
        } else if (currentMode === "smart") {
          startObserver();
        }
      }
    });
  } catch (_) {}
})();
