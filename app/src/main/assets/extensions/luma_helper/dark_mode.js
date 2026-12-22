// LumaBrowser AMOLED Website Dark Theme content script (v1.1.22).
// - When any dark browser theme is active, applies native dark mode where supported
//   (never double-darkens natively dark sites).
// - For light sites without native dark support, applies smart luminance-based AMOLED
//   remapping (#000000 background, lifted #0E1117/#161B26 surfaces, high-contrast text,
//   preserved brand/link hues, crisp borders/inputs/dropdowns/modals).
// - Never uses crude global CSS inversion or hue rotation and never filters photos, video,
//   canvas, SVG artwork, or maps.
// - Persists host dark config in localStorage for instant zero-flash first paint on new
//   and restored tabs, and cleanly restores original inline styles on per-site OFF.
(function () {
  "use strict";

  const INIT_STYLE_ID = "luma-dark-init-style";
  const SMART_STYLE_ID = "luma-dark-smart-style";
  const NATIVE_SIGNAL_STYLE_ID = "luma-dark-native-signal";
  const CACHE_KEY_PREFIX = "__luma_dark_cfg_v4:";
  const GLOBAL_CACHE_KEY = "__luma_dark_global_v4";

  const ATTR_BG = "data-luma-dark-bg";
  const ATTR_FG = "data-luma-dark-fg";
  const ATTR_BORDER = "data-luma-dark-bd";
  const ATTR_NATIVE = "data-luma-dark";

  let darkEnabled = false;
  let hostMode = "auto"; // "auto" | "native" | "off"
  let activeEffectiveMode = "off"; // "off" | "native" | "smart"
  let smartObserver = null;
  let observerActive = false;
  let pendingNodes = [];
  let scanTimer = null;
  let spaHooksInstalled = false;

  const originalStyles = new WeakMap();
  const pageHost = (location.hostname || "").toLowerCase().replace(/^(www\.|m\.)/, "");

  const SKIP_TAGS = new Set([
    "SCRIPT", "STYLE", "LINK", "META", "NOSCRIPT", "IMG", "PICTURE", "SOURCE",
    "VIDEO", "AUDIO", "CANVAS", "OBJECT", "EMBED", "TRACK", "BR", "HR"
  ]);

  const SMART_BASE_CSS = [
    ":root, html {",
    "  color-scheme: dark !important;",
    "  background-color: #000000 !important;",
    "}",
    "body {",
    "  background-color: #000000 !important;",
    "  color: #F1F5F9 !important;",
    "}",
    "html, body, main, article, section, aside {",
    "  scrollbar-color: #2A3447 #000000;",
    "}",
    "input:not([type='checkbox']):not([type='radio']):not([type='range']):not([type='color']):not([type='image']),",
    "textarea, select {",
    "  background-color: #111620 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #2B364A !important;",
    "  caret-color: #6EA8FE !important;",
    "}",
    "input::placeholder, textarea::placeholder {",
    "  color: #7E8DA4 !important;",
    "  opacity: 1 !important;",
    "}",
    "input:disabled, textarea:disabled, select:disabled, button:disabled {",
    "  color: #738096 !important;",
    "  border-color: #1E2634 !important;",
    "  opacity: 0.72 !important;",
    "}",
    "option, optgroup {",
    "  background-color: #141A24 !important;",
    "  color: #F1F5F9 !important;",
    "}",
    "table, thead, tbody, tfoot, tr {",
    "  border-color: #232C3D !important;",
    "}",
    "th {",
    "  background-color: #121822 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #293448 !important;",
    "}",
    "td {",
    "  border-color: #1E2635 !important;",
    "}",
    "dialog, [role='dialog'], [role='menu'], [role='listbox'] {",
    "  background-color: #131823 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #2B364A !important;",
    "}",
    "pre, code, kbd, samp {",
    "  background-color: #0D121A !important;",
    "  color: #E2E8F0 !important;",
    "  border-color: #222B3B !important;",
    "}",
    "hr {",
    "  border-color: #222B3B !important;",
    "}",
    "a:not([class*='btn']):not([class*='button']) {",
    "  text-decoration-color: rgba(110, 168, 254, 0.55);",
    "}",
    "::selection {",
    "  background: rgba(110, 168, 254, 0.35) !important;",
    "  color: #FFFFFF !important;",
    "}",
    /* Strictly protect all photographic media, video, canvas, and interactive maps */
    "img, picture, video, canvas, .leaflet-container, .gm-style, .mapboxgl-map, [class*='mapbox'], svg image {",
    "  filter: none !important;",
    "}"
  ].join("\n");

  const FIRST_PAINT_CSS = [
    ":root, html, body {",
    "  color-scheme: dark !important;",
    "  background-color: #000000 !important;",
    "}"
  ].join("\n");

  function normalizeSiteMode(value) {
    const v = String(value || "").toLowerCase();
    if (v === "native" || v === "off") return v;
    // Legacy "forced" migrates safely to "auto".
    return "auto";
  }

  function removeStyleById(id) {
    try {
      const el = document.getElementById(id);
      if (el && el.parentNode) {
        el.parentNode.removeChild(el);
      }
    } catch (_) {}
  }

  function ensureStyle(id, cssText) {
    try {
      const parent = document.head || document.documentElement;
      if (!parent) return;
      let el = document.getElementById(id);
      if (!el) {
        el = document.createElement("style");
        el.id = id;
        el.textContent = cssText;
        parent.appendChild(el);
      } else if (el.textContent !== cssText) {
        el.textContent = cssText;
      }
    } catch (_) {}
  }

  function ensureFirstPaintBlack() {
    ensureStyle(INIT_STYLE_ID, FIRST_PAINT_CSS);
  }

  function ensureNativeSignalStyle() {
    ensureStyle(NATIVE_SIGNAL_STYLE_ID, ":root, html { color-scheme: dark; }");
  }

  function ensureSmartStyle() {
    ensureStyle(SMART_STYLE_ID, SMART_BASE_CSS);
  }

  function parseColorRgba(value) {
    if (!value || typeof value !== "string") return null;
    const s = value.trim().toLowerCase();
    if (!s || s === "transparent" || s === "none" || s === "inherit" || s === "initial") return null;
    const m = s.match(/^rgba?\(\s*([\d.]+)\s*,\s*([\d.]+)\s*,\s*([\d.]+)(?:\s*,\s*([\d.]+))?\s*\)$/);
    if (m) {
      const a = m[4] === undefined ? 1 : parseFloat(m[4]);
      if (isNaN(a) || a <= 0.04) return null;
      return {
        r: Math.max(0, Math.min(255, Math.round(parseFloat(m[1])))),
        g: Math.max(0, Math.min(255, Math.round(parseFloat(m[2])))),
        b: Math.max(0, Math.min(255, Math.round(parseFloat(m[3])))),
        a: Math.max(0, Math.min(1, a))
      };
    }
    return null;
  }

  function relativeLuminance(rgb) {
    const sr = rgb.r / 255;
    const sg = rgb.g / 255;
    const sb = rgb.b / 255;
    const lin = (c) => (c <= 0.03928 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4));
    return 0.2126 * lin(sr) + 0.7152 * lin(sg) + 0.0722 * lin(sb);
  }

  function rgbToHsl(r, g, b) {
    const rn = r / 255;
    const gn = g / 255;
    const bn = b / 255;
    const max = Math.max(rn, gn, bn);
    const min = Math.min(rn, gn, bn);
    const d = max - min;
    let h = 0;
    let s = 0;
    const l = (max + min) / 2;
    if (d !== 0) {
      s = l > 0.5 ? d / (2 - max - min) : d / (max + min);
      if (max === rn) h = ((gn - bn) / d) + (gn < bn ? 6 : 0);
      else if (max === gn) h = ((bn - rn) / d) + 2;
      else h = ((rn - gn) / d) + 4;
      h /= 6;
    }
    return { h: h * 360, s, l };
  }

  function isLikelyMapOrMediaContainer(el) {
    if (!el || el.nodeType !== 1) return true;
    const cls = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || "")).toLowerCase();
    if (!cls) return false;
    return /(?:leaflet|gm-style|mapbox|map-container|video-js|jwplayer|plyr__video|shaka-video)/.test(cls);
  }

  function detectNativeDarkSupport() {
    try {
      const root = document.documentElement;
      const body = document.body;

      // 1. Explicit HTML dark theme attributes or classes
      const checkAttrs = (el) => {
        if (!el) return false;
        const dt = (el.getAttribute("data-theme") || el.getAttribute("data-color-mode") || el.getAttribute("data-bs-theme") || "").toLowerCase();
        if (dt === "dark" || dt === "night" || dt === "amoled" || dt === "midnight") return true;
        if (el.hasAttribute("dark")) return true;
        const cls = typeof el.className === "string" ? el.className.toLowerCase() : "";
        if (/(?:^|\s)(dark|dark-theme|theme-dark|dark-mode|night-mode)(?:\s|$)/.test(cls)) return true;
        return false;
      };
      if (checkAttrs(root) || checkAttrs(body)) return true;

      // 2. Meta color-scheme explicitly advertising dark
      const metas = document.querySelectorAll("meta[name='color-scheme']");
      for (let i = 0; i < metas.length; i++) {
        const content = (metas[i].getAttribute("content") || "").toLowerCase();
        if (/\bdark\b/.test(content)) {
          // Verify rendered surface is actually dark when body exists
          if (body) {
            const bBg = parseColorRgba(getComputedStyle(body).backgroundColor);
            if (bBg && relativeLuminance(bBg) < 0.24) return true;
            const rBg = parseColorRgba(getComputedStyle(root).backgroundColor);
            if (rBg && relativeLuminance(rBg) < 0.24) return true;
          } else {
            return true;
          }
        }
      }

      // 3. Computed root or body background is already dark
      if (body && !document.getElementById(SMART_STYLE_ID) && !document.getElementById(INIT_STYLE_ID)) {
        const bStyle = getComputedStyle(body);
        const bBg = parseColorRgba(bStyle.backgroundColor);
        if (bBg && relativeLuminance(bBg) < 0.24) return true;
        const rBg = parseColorRgba(getComputedStyle(root).backgroundColor);
        if (rBg && relativeLuminance(rBg) < 0.24) return true;
      }

      // 4. Same-origin stylesheets containing @media (prefers-color-scheme: dark)
      const sheets = document.styleSheets;
      const limit = Math.min(sheets.length, 16);
      for (let s = 0; s < limit; s++) {
        let rules;
        try {
          rules = sheets[s].cssRules;
        } catch (_) {
          continue;
        }
        if (!rules) continue;
        const rLimit = Math.min(rules.length, 120);
        for (let r = 0; r < rLimit; r++) {
          const rule = rules[r];
          if (rule && rule.media && rule.media.mediaText && /prefers-color-scheme\s*:\s*dark/i.test(rule.media.mediaText)) {
            if (rule.cssRules && rule.cssRules.length >= 2) {
              return true;
            }
          }
        }
      }
    } catch (_) {}
    return false;
  }

  function rememberInline(el) {
    if (originalStyles.has(el)) return;
    originalStyles.set(el, {
      bg: el.style.getPropertyValue("background-color"),
      bgPrio: el.style.getPropertyPriority("background-color"),
      fg: el.style.getPropertyValue("color"),
      fgPrio: el.style.getPropertyPriority("color"),
      bd: el.style.getPropertyValue("border-color"),
      bdPrio: el.style.getPropertyPriority("border-color")
    });
  }

  function restoreProp(el, prop, val, prio) {
    if (val) el.style.setProperty(prop, val, prio || "");
    else el.style.removeProperty(prop);
  }

  function restoreSmartDarkArtifacts() {
    removeStyleById(INIT_STYLE_ID);
    removeStyleById(SMART_STYLE_ID);
    try {
      const marked = document.querySelectorAll(
        `[${ATTR_BG}],[${ATTR_FG}],[${ATTR_BORDER}],[data-luma-surface],[data-luma-text],[data-luma-btn],[data-luma-border]`
      );
      for (let i = 0; i < marked.length; i++) {
        const el = marked[i];
        const orig = originalStyles.get(el);
        if (orig) {
          restoreProp(el, "background-color", orig.bg, orig.bgPrio);
          restoreProp(el, "color", orig.fg, orig.fgPrio);
          restoreProp(el, "border-color", orig.bd, orig.bdPrio);
        } else {
          if (el.hasAttribute(ATTR_BG)) el.style.removeProperty("background-color");
          if (el.hasAttribute(ATTR_FG)) el.style.removeProperty("color");
          if (el.hasAttribute(ATTR_BORDER)) el.style.removeProperty("border-color");
        }
        el.removeAttribute(ATTR_BG);
        el.removeAttribute(ATTR_FG);
        el.removeAttribute(ATTR_BORDER);
        el.removeAttribute("data-luma-surface");
        el.removeAttribute("data-luma-text");
        el.removeAttribute("data-luma-btn");
        el.removeAttribute("data-luma-border");
      }
    } catch (_) {}
  }

  function chooseSurfaceHex(el, style, lum) {
    const tag = el.tagName;
    if (tag === "HTML" || tag === "BODY") return "#000000";
    const pos = style.position;
    const role = (el.getAttribute("role") || "").toLowerCase();
    if (role === "dialog" || role === "menu" || role === "listbox" || tag === "DIALOG") {
      return "#151B26";
    }
    if (pos === "fixed" || pos === "sticky" || tag === "HEADER" || tag === "NAV") {
      return "#0B0E14";
    }
    if (tag === "INPUT" || tag === "TEXTAREA" || tag === "SELECT") {
      return "#111620";
    }
    const rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
    const vw = window.innerWidth || 360;
    const vh = window.innerHeight || 640;
    if (rect && rect.width >= vw * 0.9 && rect.height >= vh * 0.45 && (tag === "MAIN" || tag === "DIV" || tag === "SECTION")) {
      return "#000000";
    }
    if (tag === "ARTICLE" || tag === "ASIDE" || tag === "FOOTER" || tag === "TABLE" || tag === "TH") {
      return "#0E1117";
    }
    if (tag === "BUTTON" || role === "button") {
      return "#19202D";
    }
    // Slight stepped lift based on original lightness so cards stay distinguishable from #000000 canvas
    return lum >= 0.93 ? "#0D1117" : "#141923";
  }

  function liftHuePreservingColor(rgb) {
    const hsl = rgbToHsl(rgb.r, rgb.g, rgb.b);
    // Preserve vivid brand/link hues while lifting lightness for sharp contrast on AMOLED dark
    if (hsl.s >= 0.28) {
      const targetL = Math.max(66, Math.min(78, Math.round(hsl.l * 100) + 28));
      const sat = Math.max(52, Math.min(92, Math.round(hsl.s * 100)));
      return `hsl(${Math.round(hsl.h)}, ${sat}%, ${targetL}%)`;
    }
    // Neutral dark text -> crisp high-contrast light ink
    return hsl.l < 0.22 ? "#F1F5F9" : "#C4CFDE";
  }

  function remapElement(el) {
    if (!el || el.nodeType !== 1 || activeEffectiveMode !== "smart") return;
    if (SKIP_TAGS.has(el.tagName)) return;
    if (el.namespaceURI === "http://www.w3.org/2000/svg") return;
    if (isLikelyMapOrMediaContainer(el)) return;

    let style;
    try {
      style = getComputedStyle(el);
    } catch (_) {
      return;
    }
    if (!style || style.display === "none" || style.visibility === "hidden") return;

    // 1. Background luminance remap (only light, non-vivid surfaces)
    const bg = parseColorRgba(style.backgroundColor);
    if (bg) {
      const bgLum = relativeLuminance(bg);
      const bgHsl = rgbToHsl(bg.r, bg.g, bg.b);
      const isVividBrandBg = bgHsl.s >= 0.36 && bgLum < 0.78;
      if (!isVividBrandBg && bgLum > 0.62) {
        const nextBg = chooseSurfaceHex(el, style, bgLum);
        rememberInline(el);
        el.setAttribute(ATTR_BG, "1");
        if (bg.a < 0.96 && (style.position === "fixed" || style.position === "sticky")) {
          el.style.setProperty("background-color", "rgba(11, 14, 20, 0.94)", "important");
        } else {
          el.style.setProperty("background-color", nextBg, "important");
        }
      }
    }

    // 2. Text luminance remap (only dark/low-contrast text; preserve vivid brand hues lifted for contrast)
    const fg = parseColorRgba(style.color);
    if (fg) {
      const fgLum = relativeLuminance(fg);
      if (fgLum < 0.34) {
        rememberInline(el);
        el.setAttribute(ATTR_FG, "1");
        el.style.setProperty("color", liftHuePreservingColor(fg), "important");
      }
    }

    // 3. Harsh bright borders -> crisp muted slate hairline
    const bt = parseColorRgba(style.borderTopColor);
    const hasVisibleBorder =
      parseFloat(style.borderTopWidth) > 0 ||
      parseFloat(style.borderRightWidth) > 0 ||
      parseFloat(style.borderBottomWidth) > 0 ||
      parseFloat(style.borderLeftWidth) > 0;
    if (hasVisibleBorder && bt && relativeLuminance(bt) > 0.65) {
      const bHsl = rgbToHsl(bt.r, bt.g, bt.b);
      if (bHsl.s < 0.42) {
        rememberInline(el);
        el.setAttribute(ATTR_BORDER, "1");
        el.style.setProperty("border-color", "#273142", "important");
      }
    }
  }

  function scanRoot(root) {
    if (activeEffectiveMode !== "smart" || !root) return;
    try {
      if (root.nodeType === 1) remapElement(root);
      const list = root.querySelectorAll ? root.querySelectorAll("*") : [];
      const limit = Math.min(list.length, 900);
      for (let i = 0; i < limit; i++) {
        remapElement(list[i]);
      }
    } catch (_) {}
  }

  function disconnectObserver() {
    if (scanTimer !== null) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
    pendingNodes = [];
    if (smartObserver && observerActive) {
      try {
        smartObserver.disconnect();
      } catch (_) {}
      observerActive = false;
    }
  }

  function flushPendingNodes() {
    scanTimer = null;
    if (activeEffectiveMode !== "smart" || pendingNodes.length === 0) {
      pendingNodes = [];
      return;
    }
    const batch = pendingNodes.splice(0, 60);
    for (let i = 0; i < batch.length; i++) {
      const node = batch[i];
      if (!node || !node.isConnected) continue;
      remapElement(node);
      if (node.querySelectorAll) {
        const children = node.querySelectorAll("*");
        const lim = Math.min(children.length, 80);
        for (let j = 0; j < lim; j++) {
          remapElement(children[j]);
        }
      }
    }
    if (pendingNodes.length > 0 && scanTimer === null) {
      scanTimer = setTimeout(flushPendingNodes, 120);
    }
  }

  function startObserver() {
    if (!window.MutationObserver || !document.body || observerActive) return;
    if (!smartObserver) {
      smartObserver = new MutationObserver((mutations) => {
        if (activeEffectiveMode !== "smart") return;
        for (let i = 0; i < mutations.length; i++) {
          const added = mutations[i].addedNodes;
          if (!added) continue;
          for (let j = 0; j < added.length; j++) {
            const n = added[j];
            if (n && n.nodeType === 1 && !SKIP_TAGS.has(n.tagName)) {
              pendingNodes.push(n);
            }
          }
        }
        if (pendingNodes.length > 0 && scanTimer === null) {
          scanTimer = setTimeout(flushPendingNodes, 140);
        }
      });
    }
    try {
      smartObserver.observe(document.body, { childList: true, subtree: true });
      observerActive = true;
    } catch (_) {}
  }

  function resolveEffectiveMode(globalDarkEnabled, siteMode, hasNativeDark) {
    const mode = normalizeSiteMode(siteMode);
    if (mode === "off") return "off";
    if (mode === "native") return "native";
    if (!globalDarkEnabled) return "off";
    return hasNativeDark ? "native" : "smart";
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

  function applyCurrentPolicy() {
    const hasNativeDark = detectNativeDarkSupport();
    const effective = resolveEffectiveMode(darkEnabled, hostMode, hasNativeDark);
    activeEffectiveMode = effective;

    if (effective === "smart") {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      ensureSmartStyle();
      removeStyleById(INIT_STYLE_ID);
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "smart");
      }
      if (document.body) {
        scanRoot(document.documentElement);
        startObserver();
      }
      return;
    }

    disconnectObserver();
    restoreSmartDarkArtifacts();

    if (effective === "native") {
      ensureNativeSignalStyle();
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "native");
      }
    } else {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      if (document.documentElement) {
        document.documentElement.removeAttribute(ATTR_NATIVE);
      }
    }
  }

  function readCachedHint() {
    try {
      const rawHost = localStorage.getItem(CACHE_KEY_PREFIX + pageHost) ||
        sessionStorage.getItem(CACHE_KEY_PREFIX + pageHost);
      if (rawHost) return JSON.parse(rawHost);
      const rawGlobal = localStorage.getItem(GLOBAL_CACHE_KEY);
      if (rawGlobal) return JSON.parse(rawGlobal);
    } catch (_) {}
    return null;
  }

  function writeCachedHint(enabled, mode) {
    const normMode = normalizeSiteMode(mode);
    try {
      localStorage.setItem(
        CACHE_KEY_PREFIX + pageHost,
        JSON.stringify({ enabled: !!enabled, hostMode: normMode })
      );
      localStorage.setItem(
        GLOBAL_CACHE_KEY,
        JSON.stringify({ enabled: !!enabled, hostMode: "auto" })
      );
    } catch (_) {}
    try {
      sessionStorage.setItem(
        CACHE_KEY_PREFIX + pageHost,
        JSON.stringify({ enabled: !!enabled, hostMode: normMode })
      );
    } catch (_) {}
  }

  function installSpaHooks() {
    if (spaHooksInstalled) return;
    spaHooksInstalled = true;
    const triggerReapply = () => {
      setTimeout(() => {
        applyCurrentPolicy();
      }, 60);
      setTimeout(() => {
        if (activeEffectiveMode === "smart" && document.body) {
          scanRoot(document.body);
        }
      }, 380);
    };
    try {
      const origPush = history.pushState;
      if (typeof origPush === "function") {
        history.pushState = function () {
          const res = origPush.apply(this, arguments);
          triggerReapply();
          return res;
        };
      }
      const origReplace = history.replaceState;
      if (typeof origReplace === "function") {
        history.replaceState = function () {
          const res = origReplace.apply(this, arguments);
          triggerReapply();
          return res;
        };
      }
    } catch (_) {}
    window.addEventListener("popstate", triggerReapply, { passive: true });
    window.addEventListener("hashchange", triggerReapply, { passive: true });
  }

  if (typeof module !== "undefined" && module.exports) {
    module.exports = {
      normalizeSiteMode,
      resolveEffectiveMode,
      resolveModeFromMessage,
      relativeLuminance,
      liftHuePreservingColor
    };
  }

  // Synchronous first-paint dark guard so new and restored tabs never flash white.
  const cached = readCachedHint();
  if (cached) {
    darkEnabled = !!cached.enabled;
    hostMode = normalizeSiteMode(cached.hostMode);
    if (darkEnabled && hostMode !== "off") {
      ensureFirstPaintBlack();
    }
    applyCurrentPolicy();
  }

  function fetchDarkConfig() {
    try {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      browser.runtime.sendMessage({
        type: "get_dark_mode_config",
        pageUrl: location.href
      }).then((resp) => {
        if (!resp) return;
        darkEnabled = !!resp.darkEnabled;
        hostMode = resolveModeFromMessage(resp);
        writeCachedHint(darkEnabled, hostMode);
        applyCurrentPolicy();
      }).catch(() => {});
    } catch (_) {}
  }

  fetchDarkConfig();
  installSpaHooks();

  document.addEventListener("DOMContentLoaded", () => {
    applyCurrentPolicy();
  }, { once: true });

  window.addEventListener("load", () => {
    applyCurrentPolicy();
  }, { once: true });

  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((msg) => {
        if (!msg || msg.action !== "apply_dark_mode") return;
        darkEnabled = !!msg.darkEnabled;
        hostMode = resolveModeFromMessage(msg);
        writeCachedHint(darkEnabled, hostMode);
        applyCurrentPolicy();
      });
    }
  } catch (_) {}
})();
