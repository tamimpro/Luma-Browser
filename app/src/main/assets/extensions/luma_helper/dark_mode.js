// LumaBrowser Smart Dark Websites content script (runs at document_start).
// 1. Eliminates white flashes before first paint when a dark theme is active.
// 2. Supports per-site mode: "auto" (default) | "native" | "forced" | "off".
// 3. Detects native dark-mode support thoroughly (YouTube, prefers-color-scheme: dark CSS
//    media rules, meta/CSS color-scheme: dark, dark natural backgrounds, and dark attributes).
// 4. Smart contrast-safe forced dark for light sites WITHOUT global invert():
//    - Bright readable primary & muted secondary text (eliminates dim grey-on-black copy)
//    - Consistent dark cards/surfaces (including light gradients & price cards)
//    - Preserves recognizable saturated brand button colors with WCAG-checked text contrast
//    - Readable inputs, selects, options, placeholders, borders, and focus rings
//    - Never inverts images, videos, canvas, SVG, icons, or photographic backgrounds
// 5. Pauses DOM scanning while fullscreen video plays so playback stays silky smooth.
(function () {
  "use strict";

  const INIT_STYLE_ID = "luma-dark-init-style";
  const NATIVE_SIGNAL_STYLE_ID = "luma-dark-native-signal";
  const SMART_STYLE_ID = "luma-dark-smart-style";
  const CACHE_KEY_PREFIX = "__luma_dark_cfg_v2:";

  let darkEnabled = false;
  let hostMode = "auto"; // "auto" | "native" | "forced" | "off"
  let fullscreenPaused = false;
  let currentMode = "off"; // "off" | "native" | "smart"
  let scanTimer = null;
  let scrollRafPending = false;
  let observer = null;
  let configLoaded = false;

  const pageHost = (location.hostname || "").toLowerCase().replace(/^(www\.|m\.)/, "");
  const isYoutube = pageHost === "youtube.com" || pageHost.endsWith(".youtube.com") || pageHost === "youtu.be";

  function normalizeSiteMode(value) {
    const v = String(value || "").toLowerCase();
    if (v === "native" || v === "forced" || v === "off") return v;
    return "auto";
  }

  function readCachedHint() {
    try {
      const raw = sessionStorage.getItem(CACHE_KEY_PREFIX + pageHost);
      if (!raw) return null;
      return JSON.parse(raw);
    } catch (_) {
      return null;
    }
  }

  function writeCachedHint(enabled, mode) {
    try {
      sessionStorage.setItem(
        CACHE_KEY_PREFIX + pageHost,
        JSON.stringify({ enabled: !!enabled, hostMode: normalizeSiteMode(mode) })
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

  function ensureStyle(id, cssText) {
    let el = document.getElementById(id);
    if (el) return el;
    const parent = getRootParent();
    if (!parent) return null;
    el = document.createElement("style");
    el.id = id;
    el.textContent = cssText;
    parent.appendChild(el);
    return el;
  }

  function ensureInitStyle() {
    ensureStyle(
      INIT_STYLE_ID,
      [
        "html { background-color: #0E1322 !important; color-scheme: dark !important; }",
        "body { background-color: #0E1322; color: #F1F5FF; }"
      ].join("\n")
    );
  }

  function ensureNativeSignalStyle() {
    ensureStyle(
      NATIVE_SIGNAL_STYLE_ID,
      ":root, html { color-scheme: dark; }"
    );
  }

  function parseRgba(colorStr) {
    if (!colorStr || typeof colorStr !== "string") return null;
    const s = colorStr.trim().toLowerCase();
    if (s === "transparent") return { r: 0, g: 0, b: 0, a: 0 };
    const m = s.match(/rgba?\(\s*([\d.]+)\s*[, ]\s*([\d.]+)\s*[, ]\s*([\d.]+)(?:\s*[,/]\s*([\d.]+))?\s*\)/i);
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
      const v = Math.max(0, Math.min(255, c)) / 255;
      return v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
    };
    return 0.2126 * toLin(rgb.r) + 0.7152 * toLin(rgb.g) + 0.0722 * toLin(rgb.b);
  }

  function colorChroma(rgb) {
    if (!rgb) return 0;
    const maxC = Math.max(rgb.r, rgb.g, rgb.b) / 255;
    const minC = Math.min(rgb.r, rgb.g, rgb.b) / 255;
    return maxC - minC;
  }

  function contrastRatio(fg, bg) {
    const l1 = Math.max(0, relativeLuminance(fg));
    const l2 = Math.max(0, relativeLuminance(bg));
    return (Math.max(l1, l2) + 0.05) / (Math.min(l1, l2) + 0.05);
  }

  function isBrandColoredButton(bg) {
    if (!bg || bg.a < 0.25) return false;
    const lum = relativeLuminance(bg);
    return colorChroma(bg) >= 0.18 && lum < 0.85;
  }

  function pickReadableButtonTextAttr(bg) {
    const whiteContrast = contrastRatio({ r: 255, g: 255, b: 255, a: 1 }, bg);
    const inkContrast = contrastRatio({ r: 13, g: 17, b: 26, a: 1 }, bg);
    return whiteContrast >= inkContrast ? "brand-light" : "brand-dark";
  }

  function isLightGradientBackground(bgImageStr) {
    if (!bgImageStr || bgImageStr === "none") return false;
    if (bgImageStr.indexOf("url(") !== -1) return false;
    if (bgImageStr.indexOf("gradient(") === -1) return false;
    const matches = bgImageStr.match(/rgba?\([^)]+\)/gi);
    if (!matches || matches.length === 0) return false;
    let lightStops = 0;
    let visibleStops = 0;
    for (let i = 0; i < matches.length; i++) {
      const c = parseRgba(matches[i]);
      const lum = relativeLuminance(c);
      if (lum >= 0) {
        visibleStops++;
        if (lum > 0.48) lightStops++;
      }
    }
    return visibleStops > 0 && lightStops >= Math.ceil(visibleStops / 2);
  }

  function hasStylesheetDarkMediaRules() {
    try {
      // Check <link rel="stylesheet" media="(prefers-color-scheme: dark)">
      const links = document.querySelectorAll('link[rel~="stylesheet"][media*="prefers-color-scheme"]');
      for (let i = 0; i < links.length; i++) {
        const media = (links[i].getAttribute("media") || "").toLowerCase();
        if (media.indexOf("dark") !== -1) return true;
      }

      // Check inline <style> tags and accessible CSSStyleSheets (strict CORS try/catch & budget cap)
      const sheets = document.styleSheets;
      if (!sheets) return false;
      let checkedRules = 0;
      const MAX_RULES = 450;
      for (let s = 0; s < sheets.length && checkedRules < MAX_RULES; s++) {
        const sheet = sheets[s];
        if (!sheet) continue;
        // Skip our own injected styles
        const owner = sheet.ownerNode;
        if (owner && (owner.id === INIT_STYLE_ID || owner.id === SMART_STYLE_ID || owner.id === NATIVE_SIGNAL_STYLE_ID)) {
          continue;
        }
        const sheetMedia = sheet.media && sheet.media.mediaText ? sheet.media.mediaText.toLowerCase() : "";
        if (sheetMedia.indexOf("prefers-color-scheme") !== -1 && sheetMedia.indexOf("dark") !== -1) {
          return true;
        }
        let rules = null;
        try {
          rules = sheet.cssRules;
        } catch (_) {
          continue; // Cross-origin stylesheet
        }
        if (!rules) continue;
        for (let r = 0; r < rules.length && checkedRules < MAX_RULES; r++, checkedRules++) {
          const rule = rules[r];
          if (!rule) continue;
          const conditionText = (rule.conditionText || (rule.media && rule.media.mediaText) || "").toLowerCase();
          if (conditionText.indexOf("prefers-color-scheme") !== -1 && conditionText.indexOf("dark") !== -1) {
            if (rule.cssRules && rule.cssRules.length > 0) {
              return true;
            }
          }
        }
      }
    } catch (_) {}
    return false;
  }

  function detectNativeDarkSite() {
    try {
      // YouTube honors prefers-color-scheme: dark natively via GeckoView COLOR_SCHEME_DARK.
      if (isYoutube) {
        return true;
      }

      const root = document.documentElement;
      const body = document.body;
      if (!root) return false;

      // Temporarily detach our styles while inspecting the page's natural computed palette
      const initEl = document.getElementById(INIT_STYLE_ID);
      const smartEl = document.getElementById(SMART_STYLE_ID);
      const nativeEl = document.getElementById(NATIVE_SIGNAL_STYLE_ID);
      if (initEl) initEl.disabled = true;
      if (smartEl) smartEl.disabled = true;
      if (nativeEl) nativeEl.disabled = true;

      let isNative = false;
      try {
        const rootStyle = getComputedStyle(root);
        const bodyStyle = body ? getComputedStyle(body) : null;
        const bodyBg = bodyStyle ? parseRgba(bodyStyle.backgroundColor) : null;
        const rootBg = parseRgba(rootStyle.backgroundColor);
        const bodyLum = relativeLuminance(bodyBg);
        const rootLum = relativeLuminance(rootBg);

        // 1. Page's natural background is already dark
        if (bodyLum >= 0 && bodyLum < 0.26) {
          isNative = true;
        } else if (bodyLum < 0 && rootLum >= 0 && rootLum < 0.26) {
          isNative = true;
        }

        // 2. Explicit meta color-scheme or CSS color-scheme: dark
        if (!isNative) {
          const metaCs = document.querySelector('meta[name="color-scheme"]');
          const metaVal = ((metaCs && metaCs.getAttribute("content")) || "").toLowerCase();
          const cssCs = (rootStyle.colorScheme || "").toLowerCase();
          if (metaVal.indexOf("dark") !== -1 && (bodyLum < 0.30 || rootLum < 0.30)) {
            isNative = true;
          } else if (cssCs.indexOf("dark") !== -1 && (bodyLum < 0.30 || rootLum < 0.30)) {
            isNative = true;
          }
        }

        // 3. Explicit dark theme attributes/classes on html/body
        if (!isNative) {
          const attrText = [
            root.getAttribute("data-theme") || "",
            root.getAttribute("data-color-mode") || "",
            root.getAttribute("theme") || "",
            root.className || "",
            body ? (body.getAttribute("data-theme") || "") : "",
            body ? (body.className || "") : ""
          ].join(" ").toLowerCase();
          if (/\b(dark|dark-theme|theme-dark|color-scheme-dark)\b/.test(attrText) && bodyLum < 0.34 && rootLum < 0.34) {
            isNative = true;
          }
        }

        // 4. Loaded stylesheets declare @media (prefers-color-scheme: dark) rules
        if (!isNative && hasStylesheetDarkMediaRules()) {
          isNative = true;
        }
      } finally {
        if (initEl) initEl.disabled = false;
        if (smartEl) smartEl.disabled = false;
        if (nativeEl) nativeEl.disabled = false;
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
      color: #F1F5FF !important;
    }
    body {
      background-color: #0E1322 !important;
      color: #F1F5FF !important;
    }
    /* Consistent dark cards, price panels, modals, and toolbars — no harsh white blocks */
    [data-luma-surface="light"] {
      background-color: #161D30 !important;
      background-image: none !important;
      color: #F1F5FF !important;
      border-color: #2D3B60 !important;
    }
    [data-luma-surface="elevated"] {
      background-color: #1E2740 !important;
      background-image: none !important;
      color: #F5F8FF !important;
      border-color: #384973 !important;
    }
    [data-luma-surface="light-gradient"] {
      background-image: none !important;
      background-color: #161D30 !important;
      color: #F1F5FF !important;
      border-color: #2D3B60 !important;
    }
    [data-luma-border="light"] {
      border-color: #2E3D63 !important;
    }
    header, nav, main, article, section, aside, footer, dialog, [role="dialog"], [role="menu"], [role="listbox"] {
      border-color: #2D3B60 !important;
    }
    h1, h2, h3, h4, h5, h6 {
      color: #F5F8FF;
    }
    p, li, dt, dd, span, label, legend, blockquote, figcaption, td, th, caption, small {
      color: inherit;
    }
    /* Bright readable text remapping: eliminates dim grey-on-black text on ticket/news pages */
    [data-luma-text="dark"] {
      color: #F1F5FF !important;
    }
    [data-luma-text="secondary"] {
      color: #D6E1F5 !important;
    }
    [data-luma-text="muted"] {
      color: #B6C3DE !important;
    }
    a, a:link {
      color: #84B8FF !important;
    }
    a:visited {
      color: #C2A6FF !important;
    }
    a:hover, a:focus-visible {
      color: #A8CEFF !important;
    }
    /* Readable forms, selects, options, placeholders, borders, and focus states */
    input, textarea, select, option, [contenteditable="true"] {
      background-color: #1A2238 !important;
      color: #F4F7FF !important;
      border-color: #435687 !important;
      caret-color: #84B8FF !important;
    }
    input:focus, textarea:focus, select:focus,
    input:focus-visible, textarea:focus-visible, select:focus-visible,
    [contenteditable="true"]:focus-visible {
      border-color: #84B8FF !important;
      outline: 2px solid rgba(132, 184, 255, 0.55) !important;
      outline-offset: 1px !important;
    }
    input::placeholder, textarea::placeholder {
      color: #9FB0D1 !important;
      opacity: 1 !important;
    }
    input:disabled, textarea:disabled, select:disabled, button:disabled {
      color: #9AA8C4 !important;
      border-color: #2F3D5E !important;
    }
    /* Neutral light buttons darkened cleanly; saturated brand CTA buttons keep recognizable color */
    button, [role="button"], input[type="submit"], input[type="button"], input[type="reset"] {
      border-color: #3E507C;
    }
    [data-luma-surface="light-btn"] {
      background-color: #25314F !important;
      background-image: none !important;
      color: #F1F5FF !important;
      border-color: #3E507C !important;
    }
    [data-luma-btn="brand-light"],
    [data-luma-btn="brand-light"] * {
      color: #FFFFFF !important;
    }
    [data-luma-btn="brand-dark"],
    [data-luma-btn="brand-dark"] * {
      color: #0D111A !important;
    }
    pre, code, kbd, samp {
      background-color: #12182A !important;
      color: #E2EBFC !important;
      border-color: #2D3B60 !important;
    }
    blockquote {
      background-color: #141B2E !important;
      border-left-color: #4E6BA8 !important;
      color: #DCE6FA !important;
    }
    table {
      background-color: #141B2E !important;
      color: #F1F5FF !important;
      border-color: #2D3B60 !important;
    }
    th {
      background-color: #1E2740 !important;
      color: #F5F8FF !important;
      border-color: #33436B !important;
    }
    td {
      border-color: #273454 !important;
    }
    hr {
      border-color: #2D3B60 !important;
    }
    /* Strict protection: NEVER invert or wash out images, logos, videos, canvas, or SVG */
    img, picture, video, canvas, svg, iframe, embed, object, [role="img"] {
      filter: none !important;
    }
  `;

  function ensureSmartStyle() {
    ensureStyle(SMART_STYLE_ID, SMART_DARK_CSS);
  }

  function clearSmartMarkers() {
    try {
      const marked = document.querySelectorAll(
        "[data-luma-surface],[data-luma-text],[data-luma-btn],[data-luma-border]"
      );
      for (let i = 0; i < marked.length; i++) {
        marked[i].removeAttribute("data-luma-surface");
        marked[i].removeAttribute("data-luma-text");
        marked[i].removeAttribute("data-luma-btn");
        marked[i].removeAttribute("data-luma-border");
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

  function classifyElementForSmartDark(el, cs) {
    if (!el || !cs || isProtectedMediaTag(el.tagName)) return;
    // Never darken elements with photographic/hero url(...) background images
    const bgImg = cs.backgroundImage || "";
    if (bgImg && bgImg !== "none" && bgImg.indexOf("url(") !== -1) {
      return;
    }

    const tag = el.tagName;
    const isBtn =
      tag === "BUTTON" ||
      el.getAttribute("role") === "button" ||
      (tag === "INPUT" && /^(button|submit|reset)$/i.test(el.type || "")) ||
      (tag === "A" && /\bbtn\b|\bbutton\b|\bcta\b/i.test(el.className || ""));

    if (!el.hasAttribute("data-luma-surface") && !el.hasAttribute("data-luma-btn")) {
      const bg = parseRgba(cs.backgroundColor);
      const bgLum = relativeLuminance(bg);
      if (isBtn && isBrandColoredButton(bg)) {
        // Keep recognizable brand button color with WCAG-checked text
        el.setAttribute("data-luma-btn", pickReadableButtonTextAttr(bg));
      } else if (isLightGradientBackground(bgImg)) {
        el.setAttribute("data-luma-surface", isBtn ? "light-btn" : "light-gradient");
      } else if (bgLum > 0.44 || (isBtn && bgLum > 0.30 && colorChroma(bg) < 0.18)) {
        if (isBtn) {
          el.setAttribute("data-luma-surface", "light-btn");
        } else if (
          tag === "HEADER" ||
          tag === "NAV" ||
          tag === "DIALOG" ||
          el.getAttribute("role") === "dialog" ||
          el.getAttribute("role") === "menu"
        ) {
          el.setAttribute("data-luma-surface", "elevated");
        } else {
          el.setAttribute("data-luma-surface", "light");
        }
      } else if (bgLum >= 0 && bgLum < 0.25) {
        el.setAttribute("data-luma-surface", "dark");
      }
    }

    const insideBrandBtn =
      typeof el.closest === "function" && !!el.closest("[data-luma-btn]");
    if (!el.hasAttribute("data-luma-text") && !el.hasAttribute("data-luma-btn") && !insideBrandBtn) {
      const fg = parseRgba(cs.color);
      const fgLum = relativeLuminance(fg);
      const fgChroma = colorChroma(fg);
      // Remap black, dark grey, AND dim mid-grey secondary text (#666/#777/#888/#999)
      // while leaving vibrant colored brand/accent text untouched if already legible.
      if (fgLum >= 0 && fgLum < 0.62) {
        if (fgLum < 0.14) {
          el.setAttribute("data-luma-text", "dark");
        } else if (fgLum < 0.34 && fgChroma < 0.35) {
          el.setAttribute("data-luma-text", "secondary");
        } else if (fgChroma < 0.24) {
          el.setAttribute("data-luma-text", "muted");
        }
      }
    }

    if (!el.hasAttribute("data-luma-border")) {
      const borderWidth = parseFloat(cs.borderTopWidth || "0") || parseFloat(cs.borderBottomWidth || "0");
      if (borderWidth > 0) {
        const bCol = parseRgba(cs.borderTopColor || cs.borderColor);
        const bLum = relativeLuminance(bCol);
        if (bLum > 0.60 && colorChroma(bCol) < 0.20) {
          el.setAttribute("data-luma-border", "light");
        }
      }
    }
  }

  function scanLightElements() {
    if (currentMode !== "smart" || fullscreenPaused || !document.body) return;
    try {
      const nodes = document.body.querySelectorAll(
        "div, section, article, main, aside, header, footer, nav, ul, ol, li, dl, form, fieldset, dialog, table, thead, tbody, tr, td, th, button, a, p, span, small, strong, em, h1, h2, h3, h4, h5, h6, label, blockquote"
      );
      const maxCheck = Math.min(nodes.length, 2600);
      for (let i = 0; i < maxCheck; i++) {
        const el = nodes[i];
        if (!el || isProtectedMediaTag(el.tagName)) continue;
        if (
          el.hasAttribute("data-luma-surface") &&
          el.hasAttribute("data-luma-text") &&
          el.hasAttribute("data-luma-border")
        ) {
          continue;
        }
        classifyElementForSmartDark(el, getComputedStyle(el));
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

  function scheduleScrollScan() {
    if (currentMode !== "smart" || fullscreenPaused || scrollRafPending) return;
    scrollRafPending = true;
    if (typeof window.requestAnimationFrame === "function") {
      window.requestAnimationFrame(() => {
        scrollRafPending = false;
        scanLightElements();
      });
    } else {
      scrollRafPending = false;
      scheduleScan(120);
    }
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
          scheduleScan(220);
        }
      });
      observer.observe(document.body, {
        childList: true,
        subtree: true
      });
    } catch (_) {}
  }

  function resolveEffectiveMode(globalDarkEnabled, siteMode, isNativeDetected) {
    const mode = normalizeSiteMode(siteMode);
    if (mode === "off") return "off";
    if (!globalDarkEnabled && mode !== "forced") return "off";
    if (mode === "forced") return "smart";
    if (mode === "native") return "native";
    // AUTO: native dark if supported (or YouTube), else smart forced dark
    return isNativeDetected ? "native" : "smart";
  }

  function applyCurrentPolicy() {
    if (hostMode === "off" || (!darkEnabled && hostMode !== "forced")) {
      currentMode = "off";
      stopObserver();
      removeStyleById(INIT_STYLE_ID);
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      removeStyleById(SMART_STYLE_ID);
      clearSmartMarkers();
      if (document.documentElement) {
        document.documentElement.removeAttribute("data-luma-dark");
      }
      return;
    }

    // If DOM is not ready yet and not explicitly "native", keep anti-white-flash init style.
    if (document.readyState === "loading" && hostMode !== "native") {
      ensureInitStyle();
      return;
    }

    const effective = resolveEffectiveMode(darkEnabled, hostMode, detectNativeDarkSite());
    if (effective === "native") {
      currentMode = "native";
      stopObserver();
      removeStyleById(INIT_STYLE_ID);
      removeStyleById(SMART_STYLE_ID);
      clearSmartMarkers();
      ensureNativeSignalStyle();
      if (document.documentElement) {
        document.documentElement.setAttribute("data-luma-dark", "native");
      }
      return;
    }

    currentMode = "smart";
    removeStyleById(INIT_STYLE_ID);
    removeStyleById(NATIVE_SIGNAL_STYLE_ID);
    ensureSmartStyle();
    if (document.documentElement) {
      document.documentElement.setAttribute("data-luma-dark", "smart");
    }
    scanLightElements();
    startObserver();
  }

  function resolveModeFromMessage(msg) {
    if (msg && msg.siteDarkModes && typeof msg.siteDarkModes === "object") {
      const modes = msg.siteDarkModes;
      if (modes[pageHost]) return normalizeSiteMode(modes[pageHost]);
      let idx = pageHost.indexOf(".");
      while (idx !== -1) {
        const suffix = pageHost.slice(idx + 1);
        if (modes[suffix]) return normalizeSiteMode(modes[suffix]);
        idx = pageHost.indexOf(".", idx + 1);
      }
    }
    if (msg && msg.hostMode) {
      return normalizeSiteMode(msg.hostMode);
    }
    if (msg && Array.isArray(msg.disabledHosts)) {
      const hit = msg.disabledHosts.some((h) => {
        const clean = String(h || "").toLowerCase().replace(/^(www\.|m\.)/, "");
        return clean && (clean === pageHost || pageHost.endsWith("." + clean));
      });
      if (hit) return "off";
    }
    if (msg && msg.hostDisabled) return "off";
    return "auto";
  }

  // Export pure helpers strictly in CommonJS/Node test environments (never exposed to web pages)
  if (typeof module !== "undefined" && module.exports) {
    module.exports = {
      parseRgba,
      relativeLuminance,
      colorChroma,
      contrastRatio,
      isBrandColoredButton,
      pickReadableButtonTextAttr,
      isLightGradientBackground,
      resolveEffectiveMode,
      classifyElementForSmartDark,
      detectNativeDarkSite,
      normalizeSiteMode
    };
  }

  // Step 1: Instant zero-white-flash hint at document_start
  (function applyEarlyPaintGuard() {
    const cached = readCachedHint();
    if (cached) {
      darkEnabled = !!cached.enabled;
      hostMode = normalizeSiteMode(cached.hostMode);
      if (hostMode === "forced" || (darkEnabled && hostMode !== "off")) {
        if (hostMode === "native") {
          ensureNativeSignalStyle();
        } else {
          ensureInitStyle();
        }
      }
      return;
    }
    try {
      if (window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches) {
        darkEnabled = true;
        hostMode = "auto";
        if (isYoutube) {
          ensureNativeSignalStyle();
        } else {
          ensureInitStyle();
        }
      }
    } catch (_) {}
  })();

  // Step 2: Query authoritative dark-mode config from background.js
  function fetchDarkConfig() {
    try {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      browser.runtime.sendMessage({
        type: "get_dark_mode_config",
        pageUrl: location.href
      }).then((resp) => {
        if (!resp) return;
        configLoaded = true;
        darkEnabled = !!resp.darkEnabled;
        hostMode = resolveModeFromMessage(resp);
        writeCachedHint(darkEnabled, hostMode);
        applyCurrentPolicy();
      }).catch(() => {});
    } catch (_) {}
  }

  fetchDarkConfig();

  document.addEventListener("DOMContentLoaded", () => {
    applyCurrentPolicy();
    if (!configLoaded) fetchDarkConfig();
  }, { once: true });

  window.addEventListener("load", () => {
    applyCurrentPolicy();
  }, { once: true });

  window.addEventListener("scroll", scheduleScrollScan, { passive: true });

  // Live updates when theme changes or per-site Auto/Native/Forced/Off mode is toggled
  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((msg) => {
        if (!msg) return;
        if (msg.action === "apply_dark_mode") {
          darkEnabled = !!msg.darkEnabled;
          hostMode = resolveModeFromMessage(msg);
          configLoaded = true;
          writeCachedHint(darkEnabled, hostMode);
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
    }
  } catch (_) {}
})();
