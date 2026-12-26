// LumaBrowser AMOLED Website Dark Theme content script (v1.1.23).
// Handles BOTH failure modes cleanly:
// - Failure Mode A: Reliably signals native dark mode (color-scheme: dark on :root/html,
//   overrides light-only meta hints when dark is active, handles private tabs, SPA nav,
//   subframes, and reports live matchMedia/documentColorScheme back to native UI).
// - Failure Mode B: Smart luminance-based AMOLED remap with strict media/photo/overlay/
//   vivid-button/chart/QR/icon protection, subtle card/modal boundaries, open Shadow DOM
//   support, and a post-remap WCAG contrast safety gate that rolls back to Original and
//   remembers the learned safe mode per site if readability would be damaged.
// - Never uses blanket CSS inversion or hue rotation. Never calls location.reload().
(function () {
  "use strict";

  const INIT_STYLE_ID = "luma-dark-init-style";
  const SMART_STYLE_ID = "luma-dark-smart-style";
  const NATIVE_SIGNAL_STYLE_ID = "luma-dark-native-signal";
  const CACHE_KEY_PREFIX = "__luma_dark_cfg_v6:";
  const GLOBAL_CACHE_KEY = "__luma_dark_global_v6";
  const LEARNED_FALLBACK_PREFIX = "__luma_dark_learned_orig_v1:";

  const ATTR_BG = "data-luma-dark-bg";
  const ATTR_FG = "data-luma-dark-fg";
  const ATTR_BORDER = "data-luma-dark-bd";
  const ATTR_BGIMG = "data-luma-dark-bgi";
  const ATTR_SHADOW_BD = "data-luma-dark-sbd";
  const ATTR_NATIVE = "data-luma-dark";

  const isIncognitoContext = (() => {
    try {
      return Boolean(typeof browser !== "undefined" && browser.extension && browser.extension.inIncognitoContext);
    } catch (_) {
      return false;
    }
  })();

  let darkEnabled = isIncognitoContext;
  let hostMode = "auto"; // "auto" | "native" | "amoled" | "off"
  let activeEffectiveMode = "off"; // "off" | "native" | "smart" | "original_fallback"
  let lastFallbackReason = "";
  let lastContrastPassRate = -1;
  let learnedOriginalFallback = false;
  let gateCheckedForLoad = false;
  let smartObserver = null;
  let observerActive = false;
  const MAX_PENDING_NODES = 400;
  let pendingNodes = new Set();
  let scanTimer = null;
  let chunkTimer = null;
  let spaHooksInstalled = false;
  let configResolved = false;
  let origRootColorScheme = { val: "", prio: "", saved: false };
  let lastReportedStatusSig = "";

  const originalStyles = new WeakMap();
  const pageHost = (location.hostname || "").toLowerCase().replace(/^(www\.|m\.)/, "");

  const SKIP_TAGS = new Set([
    "SCRIPT", "STYLE", "LINK", "META", "NOSCRIPT", "IMG", "PICTURE", "SOURCE",
    "VIDEO", "AUDIO", "CANVAS", "OBJECT", "EMBED", "TRACK", "BR", "HR", "IFRAME"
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
    "input:not([type='checkbox']):not([type='radio']):not([type='range']):not([type='color']):not([type='image']):not([data-luma-transparent-input='1']),",
    "textarea:not([data-luma-transparent-input='1']), select {",
    "  background-color: #111620 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #2E3A50 !important;",
    "  caret-color: #6EA8FE !important;",
    "}",
    "input[data-luma-transparent-input='1'], textarea[data-luma-transparent-input='1'] {",
    "  background-color: transparent !important;",
    "  color: #F1F5F9 !important;",
    "  -webkit-text-fill-color: #F1F5F9 !important;",
    "  caret-color: #6EA8FE !important;",
    "}",
    "input::placeholder, textarea::placeholder, input::-moz-placeholder, textarea::-moz-placeholder {",
    "  color: #A3B3C9 !important;",
    "  -webkit-text-fill-color: #A3B3C9 !important;",
    "  opacity: 1 !important;",
    "  line-height: normal !important;",
    "  overflow: visible !important;",
    "  text-overflow: clip !important;",
    "}",
    "input:disabled, textarea:disabled, select:disabled, button:disabled {",
    "  color: #7A889E !important;",
    "  border-color: #232C3D !important;",
    "  opacity: 0.72 !important;",
    "}",
    "option, optgroup {",
    "  background-color: #151C28 !important;",
    "  color: #F1F5F9 !important;",
    "}",
    "table, thead, tbody, tfoot, tr {",
    "  border-color: #273247 !important;",
    "}",
    "th {",
    "  background-color: #131925 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #2D3950 !important;",
    "}",
    "td {",
    "  border-color: #222B3C !important;",
    "}",
    "dialog, [role='dialog'], [role='menu'], [role='listbox'] {",
    "  background-color: #151C28 !important;",
    "  color: #F1F5F9 !important;",
    "  border-color: #2F3C54 !important;",
    "}",
    "pre, code, kbd, samp {",
    "  background-color: #0D121A !important;",
    "  color: #E2E8F0 !important;",
    "  border-color: #242E40 !important;",
    "}",
    "hr {",
    "  border-color: #242E40 !important;",
    "}",
    "a:not([class*='btn']):not([class*='button']) {",
    "  text-decoration-color: rgba(110, 168, 254, 0.58);",
    "}",
    "::selection {",
    "  background: rgba(110, 168, 254, 0.35) !important;",
    "  color: #FFFFFF !important;",
    "}",
    "img, picture, video, canvas, .leaflet-container, .gm-style, .mapboxgl-map, [class*='mapbox'], [class*='qr' i], [id*='qr' i], [class*='chart' i], .recharts-wrapper, .apexcharts-canvas, .highcharts-container, svg image {",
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
    if (v === "native") return "native";
    if (v === "amoled" || v === "smart") return "amoled";
    if (v === "off" || v === "original") return "off";
    // Legacy "forced" migrates safely to "auto".
    return "auto";
  }

  function removeStyleById(id, rootNode) {
    try {
      const target = rootNode || document;
      const el = target.getElementById ? target.getElementById(id) : null;
      if (el && el.parentNode) el.parentNode.removeChild(el);
    } catch (_) {}
  }

  function ensureStyle(id, cssText, parentNode) {
    try {
      const parent = parentNode || document.head || document.documentElement;
      if (!parent) return;
      const queryRoot = parentNode || document;
      let el = queryRoot.getElementById ? queryRoot.getElementById(id) : null;
      if (!el && queryRoot.querySelector) {
        el = queryRoot.querySelector("#" + id);
      }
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

  function setRootColorSchemeDark() {
    try {
      const root = document.documentElement;
      if (!root) return;
      if (!origRootColorScheme.saved) {
        origRootColorScheme = {
          val: root.style.getPropertyValue("color-scheme"),
          prio: root.style.getPropertyPriority("color-scheme"),
          saved: true
        };
      }
      root.style.setProperty("color-scheme", "dark", "important");
    } catch (_) {}
  }

  function restoreRootColorScheme() {
    try {
      const root = document.documentElement;
      if (!root || !origRootColorScheme.saved) return;
      if (origRootColorScheme.val) {
        root.style.setProperty("color-scheme", origRootColorScheme.val, origRootColorScheme.prio || "");
      } else {
        root.style.removeProperty("color-scheme");
      }
      origRootColorScheme.saved = false;
    } catch (_) {}
  }

  function ensureFirstPaintBlack() {
    setRootColorSchemeDark();
    ensureStyle(INIT_STYLE_ID, FIRST_PAINT_CSS);
  }

  function ensureNativeSignalStyle() {
    setRootColorSchemeDark();
    ensureStyle(NATIVE_SIGNAL_STYLE_ID, ":root, html { color-scheme: dark !important; }");
  }

  function ensureSmartStyle() {
    setRootColorSchemeDark();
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

  function contrastRatio(rgbA, rgbB) {
    const la = relativeLuminance(rgbA);
    const lb = relativeLuminance(rgbB);
    const lighter = Math.max(la, lb);
    const darker = Math.min(la, lb);
    return (lighter + 0.05) / (darker + 0.05);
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

  const PLAYER_CONTROL_ANCESTOR_SELECTOR = [
    ".video-js", ".vjs-control-bar", ".jwplayer", ".jw-controlbar",
    ".plyr", ".plyr__controls", ".plyr__progress", ".shaka-controls-container",
    ".shaka-video-container", ".fluid_video_wrapper", ".fp_controls", ".fp_progress",
    ".kt-player", ".kt-controls", ".dplayer", ".dplayer-controller",
    ".artplayer-app", ".art-bottom", ".art-controls",
    "[class*='timebar']", "[class*='time-bar']", "[class*='seekbar']",
    "[class*='seek-bar']", "[class*='scrubber']", "[class*='player-controls']",
    "[class*='control-bar']", "[class*='controlbar']"
  ].join(",");

  function isInsidePlayerControl(el) {
    if (!el || el.nodeType !== 1) return false;
    try {
      if (el.closest && el.closest(PLAYER_CONTROL_ANCESTOR_SELECTOR)) return true;
    } catch (_) {}
    return false;
  }

  function isProtectedContainer(el) {
    if (!el || el.nodeType !== 1) return true;
    const cls = ((typeof el.className === "string" ? el.className : "") + " " + (el.id || "")).toLowerCase();
    if (!cls) return false;
    return /(?:leaflet|gm-style|mapbox|map-container|video-js|vjs-control|jwplayer|jw-controlbar|plyr__video|plyr__controls|plyr__progress|shaka-video|shaka-controls|fluid_video_wrapper|fp_controls|fp_progress|kt-player|dplayer|artplayer|timebar|time-bar|seekbar|seek-bar|scrubber|\bqr[-_]?code\b|qrcode|recharts|apexcharts|highcharts|echarts|\bchart[-_]?container\b|\b(?:brand[-_]?logo|site[-_]?logo|logo[-_]?mark|avatar|heatmap|sparkline)\b|captcha|turnstile|hcaptcha|recaptcha)/.test(cls);
  }

  function isFloatingLabelTransparentInput(el, style) {
    if (!el || el.nodeType !== 1) return false;
    const tag = el.tagName;
    if (tag !== "INPUT" && tag !== "TEXTAREA") return false;
    const type = (el.getAttribute("type") || "text").toLowerCase();
    if (type === "checkbox" || type === "radio" || type === "range" || type === "color" || type === "image" || type === "hidden" || type === "submit" || type === "button") {
      return false;
    }
    try {
      const bg = parseColorRgba(style ? style.backgroundColor : getComputedStyle(el).backgroundColor);
      const isTransparent = !bg || bg.a <= 0.12;
      if (!isTransparent) return false;
      const parent = el.parentElement;
      if (!parent) return false;
      const siblingPlaceholder = parent.querySelector("label, [aria-hidden='true'], [class*='placeholder' i], [data-placeholder], [class*='floating' i]");
      if (siblingPlaceholder && siblingPlaceholder !== el) {
        const pTxt = (siblingPlaceholder.textContent || "").trim();
        if (pTxt.length > 0 && pTxt.length <= 80) return true;
      }
      const gp = parent.parentElement;
      if (gp) {
        const gpLabel = gp.querySelector(":scope > label, :scope > span[aria-hidden='true']");
        if (gpLabel && gpLabel !== el) {
          const gpTxt = (gpLabel.textContent || "").trim();
          if (gpTxt.length > 0 && gpTxt.length <= 80) return true;
        }
      }
    } catch (_) {}
    return false;
  }

  function isLegacyLayoutUnsafeForRemap() {
    try {
      const body = document.body;
      if (!body) return false;
      const legacyFontCount = document.querySelectorAll("font[color], [bgcolor], [text], table[border], map[name] area").length;
      const tableCount = document.querySelectorAll("table").length;
      const mediaOrChartCount = document.querySelectorAll("img[usemap], svg, canvas, img[src*='chart' i], img[src*='sky' i], img[src*='map' i], img[src*='plot' i], img[src*='orbit' i]").length;
      const bodyHasLegacyAttrs = body.hasAttribute("bgcolor") || body.hasAttribute("text") || body.hasAttribute("link") || body.hasAttribute("vlink");
      if (bodyHasLegacyAttrs && (legacyFontCount >= 2 || tableCount >= 1)) return true;
      if (legacyFontCount >= 4 && tableCount >= 2) return true;
      if (tableCount >= 2 && mediaOrChartCount >= 1 && !document.querySelector("main, article, [role='main']")) {
        const hasSemanticModernRoot = Boolean(document.querySelector("header nav, [data-theme], [data-color-mode]"));
        if (!hasSemanticModernRoot) return true;
      }
    } catch (_) {}
    return false;
  }

  function isIconFontElement(style) {
    const ff = (style && style.fontFamily ? style.fontFamily : "").toLowerCase();
    return /(?:font\s*awesome|material\s*icons|material\s*symbols|glyphicon|icomoon|remixicon|feather|bootstrap-icons|ionicons|dashicons|octicon)/.test(ff);
  }

  function isLightSolidGradient(bgImage) {
    if (!bgImage || bgImage === "none" || bgImage.indexOf("gradient(") === -1) return false;
    if (bgImage.indexOf("url(") !== -1) return false;
    const matches = bgImage.match(/rgba?\(\s*[\d.]+\s*,\s*[\d.]+\s*,\s*[\d.]+(?:\s*,\s*[\d.]+)?\s*\)/g);
    if (!matches || matches.length === 0) return false;
    let lightCount = 0;
    for (let i = 0; i < matches.length; i++) {
      const c = parseColorRgba(matches[i]);
      if (c && relativeLuminance(c) > 0.72) lightCount++;
    }
    return lightCount === matches.length;
  }

  function hasVisualMediaBackdrop(el) {
    let cur = el;
    let depth = 0;
    while (cur && cur.nodeType === 1 && depth < 5) {
      if (cur.tagName === "HTML" || cur.tagName === "BODY") break;
      let st;
      try {
        st = getComputedStyle(cur);
      } catch (_) {
        break;
      }
      if (st && st.backgroundImage && st.backgroundImage !== "none") {
        if (st.backgroundImage.indexOf("url(") !== -1) return true;
        if (st.backgroundImage.indexOf("gradient(") !== -1 && !isLightSolidGradient(st.backgroundImage)) {
          return true;
        }
      }
      if (depth > 0 && st && (st.position === "relative" || st.position === "absolute")) {
        const directMedia = cur.querySelector ? cur.querySelector(":scope > img, :scope > picture, :scope > video, :scope > canvas") : null;
        if (directMedia && directMedia.getBoundingClientRect) {
          const mr = directMedia.getBoundingClientRect();
          const er = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
          if (er && mr.width >= 60 && mr.height >= 40) {
            const overlaps = !(er.right < mr.left || er.left > mr.right || er.bottom < mr.top || er.top > mr.bottom);
            if (overlaps) return true;
          }
        }
      }
      cur = cur.parentElement;
      depth++;
    }
    return false;
  }

  function getEffectiveBgRgb(el) {
    let cur = el;
    while (cur && cur.nodeType === 1) {
      try {
        const bg = parseColorRgba(getComputedStyle(cur).backgroundColor);
        if (bg && bg.a >= 0.45) return bg;
      } catch (_) {}
      cur = cur.parentElement || (cur.getRootNode && cur.getRootNode().host) || null;
    }
    return activeEffectiveMode === "smart" ? { r: 0, g: 0, b: 0, a: 1 } : { r: 255, g: 255, b: 255, a: 1 };
  }

  function measureOriginalPageLuminance() {
    const root = document.documentElement;
    const body = document.body;
    if (!root || !body) return null;

    const initEl = document.getElementById(INIT_STYLE_ID);
    const smartEl = document.getElementById(SMART_STYLE_ID);
    const prevInitDisabled = initEl ? initEl.disabled : false;
    const prevSmartDisabled = smartEl ? smartEl.disabled : false;
    let prevBodyBg = "";
    let prevBodyPrio = "";
    let prevRootBg = "";
    let prevRootPrio = "";
    const bodyMarked = body.hasAttribute(ATTR_BG);
    const rootMarked = root.hasAttribute(ATTR_BG);
    try {
      if (initEl) initEl.disabled = true;
      if (smartEl) smartEl.disabled = true;
      if (bodyMarked) {
        prevBodyBg = body.style.getPropertyValue("background-color");
        prevBodyPrio = body.style.getPropertyPriority("background-color");
        const origB = originalStyles.get(body);
        restoreProp(body, "background-color", origB ? origB.bg : "", origB ? origB.bgPrio : "");
      }
      if (rootMarked) {
        prevRootBg = root.style.getPropertyValue("background-color");
        prevRootPrio = root.style.getPropertyPriority("background-color");
        const origR = originalStyles.get(root);
        restoreProp(root, "background-color", origR ? origR.bg : "", origR ? origR.bgPrio : "");
      }
      const bBg = parseColorRgba(getComputedStyle(body).backgroundColor);
      if (bBg) return relativeLuminance(bBg);
      const rBg = parseColorRgba(getComputedStyle(root).backgroundColor);
      if (rBg) return relativeLuminance(rBg);
      return 1.0;
    } catch (_) {
      return null;
    } finally {
      if (bodyMarked) restoreProp(body, "background-color", prevBodyBg, prevBodyPrio);
      if (rootMarked) restoreProp(root, "background-color", prevRootBg, prevRootPrio);
      if (initEl) initEl.disabled = prevInitDisabled;
      if (smartEl) smartEl.disabled = prevSmartDisabled;
    }
  }

  function detectNativeDarkSupport() {
    try {
      if (pageHost === "music.youtube.com") {
        return true;
      }
      const root = document.documentElement;
      const body = document.body;

      // Measure actual rendered site background; never skip white pages over partial CSS media rules.
      const trueLum = body ? measureOriginalPageLuminance() : null;
      if (trueLum !== null && trueLum < 0.24) {
        return true;
      }

      const checkAttrs = (el) => {
        if (!el) return false;
        const dt = (el.getAttribute("data-theme") || el.getAttribute("data-color-mode") || el.getAttribute("data-bs-theme") || "").toLowerCase();
        if (dt === "dark" || dt === "night" || dt === "amoled" || dt === "midnight") return true;
        if (el.hasAttribute("dark")) return true;
        const cls = typeof el.className === "string" ? el.className.toLowerCase() : "";
        if (/(?:^|\s)(dark|dark-theme|theme-dark|dark-mode|night-mode)(?:\s|$)/.test(cls)) return true;
        return false;
      };
      if ((checkAttrs(root) || checkAttrs(body)) && (trueLum === null || trueLum < 0.38)) {
        return true;
      }

      const metas = document.querySelectorAll("meta[name='color-scheme']");
      for (let i = 0; i < metas.length; i++) {
        const content = (metas[i].getAttribute("content") || "").toLowerCase();
        if (/\bdark\b/.test(content) && (trueLum === null || trueLum < 0.30)) {
          return true;
        }
      }

      if (root) {
        const rootScheme = (getComputedStyle(root).colorScheme || "").toLowerCase();
        if (/\bdark\b/.test(rootScheme) && (trueLum !== null && trueLum < 0.28)) {
          return true;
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
      bgi: el.style.getPropertyValue("background-image"),
      bgiPrio: el.style.getPropertyPriority("background-image"),
      fg: el.style.getPropertyValue("color"),
      fgPrio: el.style.getPropertyPriority("color"),
      bd: el.style.getPropertyValue("border-color"),
      bdPrio: el.style.getPropertyPriority("border-color"),
      bs: el.style.getPropertyValue("border-style"),
      bsPrio: el.style.getPropertyPriority("border-style"),
      bw: el.style.getPropertyValue("border-width"),
      bwPrio: el.style.getPropertyPriority("border-width")
    });
  }

  function restoreProp(el, prop, val, prio) {
    if (val) el.style.setProperty(prop, val, prio || "");
    else el.style.removeProperty(prop);
  }

  function stopChunkScan() {
    if (chunkTimer !== null) {
      clearTimeout(chunkTimer);
      chunkTimer = null;
    }
  }

  function restoreArtifactsInRoot(rootNode) {
    removeStyleById(INIT_STYLE_ID, rootNode);
    removeStyleById(SMART_STYLE_ID, rootNode);
    try {
      const marked = rootNode.querySelectorAll(
        `[${ATTR_BG}],[${ATTR_FG}],[${ATTR_BORDER}],[${ATTR_BGIMG}],[${ATTR_SHADOW_BD}],[data-luma-surface],[data-luma-text],[data-luma-btn],[data-luma-border]`
      );
      for (let i = 0; i < marked.length; i++) {
        const el = marked[i];
        const orig = originalStyles.get(el);
        if (orig) {
          restoreProp(el, "background-color", orig.bg, orig.bgPrio);
          restoreProp(el, "background-image", orig.bgi, orig.bgiPrio);
          restoreProp(el, "color", orig.fg, orig.fgPrio);
          restoreProp(el, "border-color", orig.bd, orig.bdPrio);
          if (el.hasAttribute(ATTR_SHADOW_BD)) {
            restoreProp(el, "border-style", orig.bs, orig.bsPrio);
            restoreProp(el, "border-width", orig.bw, orig.bwPrio);
          }
        } else {
          if (el.hasAttribute(ATTR_BG)) el.style.removeProperty("background-color");
          if (el.hasAttribute(ATTR_BGIMG)) el.style.removeProperty("background-image");
          if (el.hasAttribute(ATTR_FG)) el.style.removeProperty("color");
          if (el.hasAttribute(ATTR_BORDER)) el.style.removeProperty("border-color");
          if (el.hasAttribute(ATTR_SHADOW_BD)) {
            el.style.removeProperty("border-style");
            el.style.removeProperty("border-width");
          }
        }
        el.removeAttribute(ATTR_BG);
        el.removeAttribute(ATTR_BGIMG);
        el.removeAttribute(ATTR_FG);
        el.removeAttribute(ATTR_BORDER);
        el.removeAttribute(ATTR_SHADOW_BD);
        el.removeAttribute("data-luma-surface");
        el.removeAttribute("data-luma-text");
        el.removeAttribute("data-luma-btn");
        el.removeAttribute("data-luma-border");
        el.removeAttribute("data-luma-transparent-input");
        if (el.shadowRoot && el.shadowRoot.mode === "open") {
          restoreArtifactsInRoot(el.shadowRoot);
        }
      }
    } catch (_) {}
  }

  function restoreSmartDarkArtifacts() {
    stopChunkScan();
    restoreArtifactsInRoot(document);
  }

  function chooseSurfaceHex(el, style, lum) {
    const tag = el.tagName;
    if (tag === "HTML" || tag === "BODY") return "#000000";
    const pos = style.position;
    const role = (el.getAttribute("role") || "").toLowerCase();
    if (role === "dialog" || role === "menu" || role === "listbox" || tag === "DIALOG") {
      return "#161D29";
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
      return "#1B2332";
    }
    return lum >= 0.93 ? "#10151E" : "#151B26";
  }

  function liftHuePreservingColor(rgb) {
    const hsl = rgbToHsl(rgb.r, rgb.g, rgb.b);
    if (hsl.s >= 0.28) {
      const targetL = Math.max(66, Math.min(80, Math.round(hsl.l * 100) + 30));
      const sat = Math.max(54, Math.min(92, Math.round(hsl.s * 100)));
      return `hsl(${Math.round(hsl.h)}, ${sat}%, ${targetL}%)`;
    }
    return hsl.l < 0.22 ? "#F1F5F9" : "#CBD5E1";
  }

  function isLikelyCardWithShadow(el, style) {
    const tag = el.tagName;
    const role = (el.getAttribute("role") || "").toLowerCase();
    if (role === "dialog" || role === "menu" || role === "listbox" || tag === "DIALOG") return true;
    const hasShadow = style.boxShadow && style.boxShadow !== "none";
    if (!hasShadow) return false;
    const cls = (typeof el.className === "string" ? el.className : "").toLowerCase();
    if (/(?:card|modal|dropdown|popover|panel|menu|sheet|toast|badge|chip|btn|button)/.test(cls)) return true;
    return tag === "ARTICLE" || tag === "BUTTON" || role === "button";
  }

  function remapElement(el) {
    if (!el || el.nodeType !== 1 || activeEffectiveMode !== "smart") return;
    if (SKIP_TAGS.has(el.tagName)) return;
    if (el.tagName === "SVG" || el.namespaceURI === "http://www.w3.org/2000/svg") return;
    if (el.closest && el.closest("svg")) return;
    if (isProtectedContainer(el) || isInsidePlayerControl(el)) return;

    let style;
    try {
      style = getComputedStyle(el);
    } catch (_) {
      return;
    }
    if (!style || style.display === "none" || style.visibility === "hidden") return;

    // Preserve transparent floating-label inputs (e.g. Facebook mobile login) so sibling placeholder text is never clipped.
    if (isFloatingLabelTransparentInput(el, style)) {
      el.setAttribute("data-luma-transparent-input", "1");
      if (el.parentElement) {
        try {
          const pStyle = getComputedStyle(el.parentElement);
          const pBg = parseColorRgba(pStyle.backgroundColor);
          if (pBg && relativeLuminance(pBg) > 0.62) {
            rememberInline(el.parentElement);
            el.parentElement.setAttribute(ATTR_BG, "1");
            el.parentElement.style.setProperty("background-color", "#111620", "important");
          }
        } catch (_) {}
      }
      return;
    }

    // Never touch elements sitting on top of photos or colorful non-light gradients.
    if (hasVisualMediaBackdrop(el)) return;

    // 1. Background luminance remap (light, non-vivid surfaces only)
    const bg = parseColorRgba(style.backgroundColor);
    if (bg) {
      const bgLum = relativeLuminance(bg);
      const bgHsl = rgbToHsl(bg.r, bg.g, bg.b);
      const isVividBrandBg = bgHsl.s >= 0.34 && bgLum < 0.82;
      if (!isVividBrandBg && bgLum > 0.62) {
        const nextBg = chooseSurfaceHex(el, style, bgLum);
        rememberInline(el);
        el.setAttribute(ATTR_BG, "1");
        if (bg.a < 0.96 && (style.position === "fixed" || style.position === "sticky")) {
          el.style.setProperty("background-color", "rgba(11, 14, 20, 0.95)", "important");
        } else {
          el.style.setProperty("background-color", nextBg, "important");
        }

        // Preserve card/modal/button separation with a subtle hairline if it relied on box-shadow.
        const hasVisibleBorder =
          parseFloat(style.borderTopWidth) > 0 ||
          parseFloat(style.borderBottomWidth) > 0 ||
          parseFloat(style.borderLeftWidth) > 0 ||
          parseFloat(style.borderRightWidth) > 0;
        if (!hasVisibleBorder && isLikelyCardWithShadow(el, style)) {
          el.setAttribute(ATTR_SHADOW_BD, "1");
          el.style.setProperty("border-style", "solid", "important");
          el.style.setProperty("border-width", "1px", "important");
          el.style.setProperty("border-color", "#253044", "important");
        }
      }
    }

    // 1b. Light solid gradients only (never touches url() photos or dark hero artwork)
    if (style.backgroundImage && isLightSolidGradient(style.backgroundImage)) {
      rememberInline(el);
      el.setAttribute(ATTR_BGIMG, "1");
      el.style.setProperty("background-image", "none", "important");
      if (!el.hasAttribute(ATTR_BG)) {
        el.setAttribute(ATTR_BG, "1");
        el.style.setProperty("background-color", chooseSurfaceHex(el, style, 0.95), "important");
      }
    }

    // 2. Text luminance remap ONLY when the effective background behind this element is dark.
    // Prevents dark text on vivid yellow/cyan/orange buttons or badges from turning unreadable white.
    if (!isIconFontElement(style)) {
      const fg = parseColorRgba(style.color);
      if (fg) {
        const fgLum = relativeLuminance(fg);
        if (fgLum < 0.36) {
          const effBg = getEffectiveBgRgb(el);
          const effBgLum = relativeLuminance(effBg);
          if (effBgLum < 0.36) {
            rememberInline(el);
            el.setAttribute(ATTR_FG, "1");
            el.style.setProperty("color", liftHuePreservingColor(fg), "important");
          }
        }
      }
    }

    // 3. Harsh bright neutral borders -> muted slate hairline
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
        el.style.setProperty("border-color", "#283347", "important");
      }
    }

    // 4. Open shadow root safe remap
    if (el.shadowRoot && el.shadowRoot.mode === "open") {
      ensureStyle(SMART_STYLE_ID, SMART_BASE_CSS, el.shadowRoot);
      const sChildren = el.shadowRoot.querySelectorAll ? el.shadowRoot.querySelectorAll("*") : [];
      const sLim = Math.min(sChildren.length, 200);
      for (let i = 0; i < sLim; i++) {
        remapElement(sChildren[i]);
      }
    }
  }

  function hasDirectVisibleText(el) {
    if (!el || !el.childNodes) return false;
    for (let i = 0; i < el.childNodes.length; i++) {
      const n = el.childNodes[i];
      if (n.nodeType === 3 && n.textContent && n.textContent.trim().length >= 2) return true;
    }
    return false;
  }

  function isElementOnScreen(el) {
    try {
      const st = getComputedStyle(el);
      if (!st || st.display === "none" || st.visibility === "hidden" || parseFloat(st.opacity) < 0.15) return false;
      const r = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
      return Boolean(r && r.width >= 6 && r.height >= 6);
    } catch (_) {
      return false;
    }
  }

  /**
   * Safety / quality gate for Failure Mode B.
   * Samples representative visible body text, headings, links, buttons, inputs, menus, and cards.
   * Returns { pass: boolean, passRate: number, criticalFailures: number, total: number, reason: string }.
   */
  function evaluateRemapReadability() {
    const result = { pass: true, passRate: 1.0, criticalFailures: 0, total: 0, reason: "" };
    if (!document.body) return result;

    if (isLegacyLayoutUnsafeForRemap()) {
      result.pass = false;
      result.passRate = 0.0;
      result.reason = "legacy_layout_unsafe";
      return result;
    }

    const buckets = [
      { selector: "p, li, article, main span, font, b, strong", minRatio: 4.0, critical: true, limit: 18 },
      { selector: "h1, h2, h3, h4", minRatio: 3.0, critical: true, limit: 10 },
      { selector: "a[href], a[href] span", minRatio: 3.5, critical: false, limit: 14 },
      { selector: "button, [role='button'], input[type='submit'], input[type='button']", minRatio: 3.0, critical: true, limit: 12 },
      { selector: "input:not([type='hidden']):not([type='checkbox']):not([type='radio']), textarea, select", minRatio: 3.2, critical: true, limit: 10 },
      { selector: "nav a, [role='menuitem'], dialog, [role='menu'] *", minRatio: 3.2, critical: false, limit: 10 },
      { selector: "th, td, th *, td *", minRatio: 3.2, critical: true, limit: 16 }
    ];

    let passed = 0;
    let total = 0;
    let criticalFailures = 0;

    for (let b = 0; b < buckets.length; b++) {
      const bucket = buckets[b];
      let nodes = [];
      try {
        nodes = document.querySelectorAll(bucket.selector);
      } catch (_) {
        continue;
      }
      let sampled = 0;
      for (let i = 0; i < nodes.length && sampled < bucket.limit; i++) {
        const el = nodes[i];
        if (!el || isProtectedContainer(el) || isInsidePlayerControl(el) || hasVisualMediaBackdrop(el)) continue;
        if (!isElementOnScreen(el)) continue;
        const isInputLike = el.tagName === "INPUT" || el.tagName === "TEXTAREA" || el.tagName === "SELECT";
        if (!isInputLike && !hasDirectVisibleText(el)) continue;
        let st;
        try {
          st = getComputedStyle(el);
        } catch (_) {
          continue;
        }
        if (isIconFontElement(st)) continue;
        const fg = parseColorRgba(st.color);
        if (!fg) continue;
        const bg = getEffectiveBgRgb(el);
        const ratio = contrastRatio(fg, bg);
        total++;
        sampled++;
        if (ratio >= bucket.minRatio) {
          passed++;
        } else if (bucket.critical && ratio < 2.5) {
          criticalFailures++;
        }
      }
    }

    if (total < 4) {
      const bodyTextLen = ((document.body.innerText || "").trim()).length;
      if (bodyTextLen >= 80) {
        result.pass = false;
        result.passRate = 0.0;
        result.reason = "insufficient_contrast_samples";
      }
      return result;
    }
    const passRate = passed / total;
    result.total = total;
    result.passRate = Math.round(passRate * 100) / 100;
    result.criticalFailures = criticalFailures;
    if (criticalFailures >= 2) {
      result.pass = false;
      result.reason = "low_contrast_controls";
    } else if (passRate < 0.85) {
      result.pass = false;
      result.reason = "low_contrast";
    }
    return result;
  }

  function readLearnedOriginalFallback() {
    if (!pageHost) return false;
    try {
      return localStorage.getItem(LEARNED_FALLBACK_PREFIX + pageHost) === "1";
    } catch (_) {
      return false;
    }
  }

  function writeLearnedOriginalFallback(value) {
    if (!pageHost) return;
    try {
      if (value) localStorage.setItem(LEARNED_FALLBACK_PREFIX + pageHost, "1");
      else localStorage.removeItem(LEARNED_FALLBACK_PREFIX + pageHost);
    } catch (_) {}
  }

  function reportDarkStatus() {
    try {
      const matchMediaDark = Boolean(
        window.matchMedia && window.matchMedia("(prefers-color-scheme: dark)").matches
      );
      const docScheme = document.documentElement
        ? (getComputedStyle(document.documentElement).colorScheme || "")
        : "";
      const hasNativeDark = activeEffectiveMode === "native";
      const sig = [
        pageHost, activeEffectiveMode, hasNativeDark ? 1 : 0,
        matchMediaDark ? 1 : 0, docScheme, lastFallbackReason, lastContrastPassRate
      ].join("|");
      if (sig === lastReportedStatusSig) return;
      lastReportedStatusSig = sig;
      if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
        browser.runtime.sendMessage({
          type: "dark_mode_status",
          host: pageHost,
          effectiveMode: activeEffectiveMode,
          hasNativeDark: hasNativeDark,
          matchMediaDark: matchMediaDark,
          documentColorScheme: docScheme,
          fallbackReason: lastFallbackReason,
          contrastPassRate: lastContrastPassRate
        }).catch(() => {});
      }
    } catch (_) {}
  }

  function runReadabilityGateIfNeeded() {
    if (hostMode !== "auto" || activeEffectiveMode !== "smart" || gateCheckedForLoad) return;
    gateCheckedForLoad = true;
    const verdict = evaluateRemapReadability();
    lastContrastPassRate = verdict.passRate;
    if (!verdict.pass) {
      learnedOriginalFallback = true;
      lastFallbackReason = verdict.reason || "low_contrast";
      writeLearnedOriginalFallback(true);
      activeEffectiveMode = "original_fallback";
      disconnectObserver();
      restoreSmartDarkArtifacts();
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      restoreRootColorScheme();
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "original_fallback");
      }
      reportDarkStatus();
    } else {
      reportDarkStatus();
    }
  }

  function scanRoot(root, onComplete) {
    if (activeEffectiveMode !== "smart" || !root) return;
    stopChunkScan();
    try {
      if (root.nodeType === 1) remapElement(root);
      const list = root.querySelectorAll ? root.querySelectorAll("*") : [];
      const total = Math.min(list.length, 4000);
      const firstBatch = Math.min(total, 650);
      for (let i = 0; i < firstBatch; i++) {
        remapElement(list[i]);
      }
      if (total > firstBatch) {
        let cursor = firstBatch;
        const step = () => {
          chunkTimer = null;
          if (activeEffectiveMode !== "smart") return;
          const end = Math.min(cursor + 350, total);
          for (let i = cursor; i < end; i++) {
            remapElement(list[i]);
          }
          cursor = end;
          if (cursor < total) {
            chunkTimer = setTimeout(step, 35);
          } else if (typeof onComplete === "function") {
            onComplete();
          }
        };
        chunkTimer = setTimeout(step, 30);
      } else if (typeof onComplete === "function") {
        onComplete();
      }
    } catch (_) {}
  }

  function disconnectObserver() {
    if (scanTimer !== null) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
    stopChunkScan();
    pendingNodes.clear();
    if (smartObserver && observerActive) {
      try {
        smartObserver.disconnect();
      } catch (_) {}
      observerActive = false;
    }
  }

  let isDarkScrollActive = false;
  let darkScrollTimer = null;
  try {
    window.addEventListener("scroll", () => {
      isDarkScrollActive = true;
      if (darkScrollTimer !== null) clearTimeout(darkScrollTimer);
      darkScrollTimer = setTimeout(() => {
        darkScrollTimer = null;
        isDarkScrollActive = false;
        if (pendingNodes.size > 0 && scanTimer === null && activeEffectiveMode === "smart") {
          scanTimer = setTimeout(flushPendingNodes, 60);
        }
      }, 250);
    }, { passive: true });
  } catch (_) {}

  function flushPendingNodes() {
    scanTimer = null;
    if (activeEffectiveMode !== "smart" || pendingNodes.size === 0) {
      pendingNodes.clear();
      return;
    }
    if (isDarkScrollActive) {
      scanTimer = setTimeout(flushPendingNodes, 250);
      return;
    }
    const batch = [];
    const iter = pendingNodes.values();
    while (batch.length < 60) {
      const next = iter.next();
      if (next.done) break;
      batch.push(next.value);
      pendingNodes.delete(next.value);
    }
    for (let i = 0; i < batch.length; i++) {
      const node = batch[i];
      if (!node || !node.isConnected) continue;
      remapElement(node);
      if (node.querySelectorAll) {
        const children = node.querySelectorAll("*");
        const lim = Math.min(children.length, 100);
        for (let j = 0; j < lim; j++) {
          remapElement(children[j]);
        }
      }
    }
    if (pendingNodes.size > 0 && scanTimer === null) {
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
              if (pendingNodes.size < MAX_PENDING_NODES) {
                pendingNodes.add(n);
              }
            }
          }
        }
        if (pendingNodes.size > 0 && scanTimer === null) {
          scanTimer = setTimeout(flushPendingNodes, 140);
        }
      });
    }
    try {
      smartObserver.observe(document.body, { childList: true, subtree: true });
      observerActive = true;
    } catch (_) {}
  }

  function resolveEffectiveMode(globalDarkEnabled, siteMode, hasNativeDark, learnedFallback) {
    const mode = normalizeSiteMode(siteMode);
    if (mode === "off") return "off";
    if (mode === "native") return "native";
    if (!globalDarkEnabled) return "off";
    if (mode === "amoled") return "smart";
    if (hasNativeDark) return "native";
    if (learnedFallback) return "original_fallback";
    return "smart";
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

  function isHostInLearnedList(msg) {
    if (!msg || !Array.isArray(msg.learnedFallbackHosts) || !pageHost) return false;
    return msg.learnedFallbackHosts.some((h) => {
      const clean = String(h || "").toLowerCase().replace(/^(www\.|m\.)/, "");
      return clean && (clean === pageHost || pageHost.endsWith("." + clean));
    });
  }

  function applyCurrentPolicy(isUserOverrideChange) {
    if (isUserOverrideChange) {
      gateCheckedForLoad = false;
      if (hostMode === "amoled" || hostMode === "native") {
        learnedOriginalFallback = false;
        lastFallbackReason = "";
        writeLearnedOriginalFallback(false);
      } else if (hostMode === "off") {
        lastFallbackReason = "";
      }
    }
    const effectiveGlobalDark = darkEnabled || isIncognitoContext;
    const hasNativeDark = document.body ? detectNativeDarkSupport() : false;
    const effective = resolveEffectiveMode(
      effectiveGlobalDark,
      hostMode,
      hasNativeDark,
      learnedOriginalFallback
    );
    activeEffectiveMode = effective;

    if (effective === "smart") {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      if (!document.body) {
        ensureFirstPaintBlack();
        return;
      }
      if (hostMode === "auto" && isLegacyLayoutUnsafeForRemap()) {
        learnedOriginalFallback = true;
        lastFallbackReason = "legacy_layout_unsafe";
        writeLearnedOriginalFallback(true);
        activeEffectiveMode = "original_fallback";
        disconnectObserver();
        restoreSmartDarkArtifacts();
        removeStyleById(NATIVE_SIGNAL_STYLE_ID);
        restoreRootColorScheme();
        if (document.documentElement) {
          document.documentElement.setAttribute(ATTR_NATIVE, "original_fallback");
        }
        reportDarkStatus();
        return;
      }
      ensureSmartStyle();
      removeStyleById(INIT_STYLE_ID);
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "smart");
      }
      scanRoot(document.documentElement, () => {
        if (document.readyState === "complete" || document.readyState === "interactive") {
          runReadabilityGateIfNeeded();
        }
      });
      startObserver();
      reportDarkStatus();
      return;
    }

    disconnectObserver();
    restoreSmartDarkArtifacts();

    if (effective === "native") {
      ensureNativeSignalStyle();
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "native");
      }
    } else if (effective === "original_fallback") {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      restoreRootColorScheme();
      lastFallbackReason = lastFallbackReason || "learned_original";
      if (document.documentElement) {
        document.documentElement.setAttribute(ATTR_NATIVE, "original_fallback");
      }
    } else {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      restoreRootColorScheme();
      if (document.documentElement) {
        document.documentElement.removeAttribute(ATTR_NATIVE);
      }
    }
    reportDarkStatus();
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
    let lastSpaRouteKey = (location.hostname || "") + (location.pathname || "");
    const triggerReapply = () => {
      const routeKey = (location.hostname || "") + (location.pathname || "");
      if (routeKey === lastSpaRouteKey) return;
      lastSpaRouteKey = routeKey;
      gateCheckedForLoad = false;
      setTimeout(() => {
        applyCurrentPolicy(false);
      }, 60);
      setTimeout(() => {
        if (activeEffectiveMode === "smart" && document.body) {
          scanRoot(document.body, () => runReadabilityGateIfNeeded());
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
      contrastRatio,
      liftHuePreservingColor,
      isLightSolidGradient,
      isProtectedContainer,
      isLegacyLayoutUnsafeForRemap
    };
  }

  // Synchronous first-paint dark guard from cache, incognito, or dynamic boot flag.
  learnedOriginalFallback = readLearnedOriginalFallback();
  const bootHintDark = Boolean(window.__lumaFirstPaintDarkHint) || isIncognitoContext;
  const cached = readCachedHint();
  if (cached) {
    darkEnabled = !!cached.enabled || isIncognitoContext;
    hostMode = normalizeSiteMode(cached.hostMode);
    if (darkEnabled && hostMode !== "off" && !(hostMode === "auto" && learnedOriginalFallback)) {
      ensureFirstPaintBlack();
    }
    applyCurrentPolicy(false);
  } else if (bootHintDark && !learnedOriginalFallback) {
    darkEnabled = true;
    hostMode = "auto";
    ensureFirstPaintBlack();
  }

  function fetchDarkConfig(retryDelays) {
    try {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      browser.runtime.sendMessage({
        type: "get_dark_mode_config",
        pageUrl: location.href
      }).then((resp) => {
        if (!resp) {
          if (retryDelays && retryDelays.length > 0) {
            const next = retryDelays.slice(1);
            setTimeout(() => fetchDarkConfig(next), retryDelays[0]);
          }
          return;
        }
        configResolved = true;
        darkEnabled = !!resp.darkEnabled || isIncognitoContext;
        hostMode = resolveModeFromMessage(resp);
        if (hostMode === "auto" && isHostInLearnedList(resp)) {
          learnedOriginalFallback = true;
          writeLearnedOriginalFallback(true);
        }
        writeCachedHint(darkEnabled, hostMode);
        applyCurrentPolicy(false);
      }).catch(() => {
        if (retryDelays && retryDelays.length > 0) {
          const next = retryDelays.slice(1);
          setTimeout(() => fetchDarkConfig(next), retryDelays[0]);
        }
      });
    } catch (_) {}
  }

  fetchDarkConfig([150, 500, 1500]);
  installSpaHooks();

  try {
    if (window.matchMedia) {
      const mql = window.matchMedia("(prefers-color-scheme: dark)");
      if (typeof mql.addEventListener === "function") {
        mql.addEventListener("change", () => applyCurrentPolicy(false));
      }
    }
  } catch (_) {}

  document.addEventListener("DOMContentLoaded", () => {
    applyCurrentPolicy(false);
    setTimeout(() => runReadabilityGateIfNeeded(), 120);
  }, { once: true });

  window.addEventListener("load", () => {
    if (!configResolved) fetchDarkConfig([300]);
    applyCurrentPolicy(false);
    setTimeout(() => runReadabilityGateIfNeeded(), 220);
  }, { once: true });

  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((msg) => {
        if (!msg || msg.action !== "apply_dark_mode") return;
        const prevHostMode = hostMode;
        const prevDark = darkEnabled;
        configResolved = true;
        darkEnabled = !!msg.darkEnabled || isIncognitoContext;
        hostMode = resolveModeFromMessage(msg);
        if (hostMode === "auto" && isHostInLearnedList(msg)) {
          learnedOriginalFallback = true;
          writeLearnedOriginalFallback(true);
        } else if (hostMode === "amoled" || hostMode === "native") {
          learnedOriginalFallback = false;
          writeLearnedOriginalFallback(false);
        } else if (hostMode === "auto" && Array.isArray(msg.learnedFallbackHosts) && !isHostInLearnedList(msg) && prevHostMode !== "auto") {
          learnedOriginalFallback = false;
          writeLearnedOriginalFallback(false);
        }
        writeCachedHint(darkEnabled, hostMode);
        const userChanged = prevHostMode !== hostMode || prevDark !== darkEnabled;
        applyCurrentPolicy(userChanged);
      });
    }
  } catch (_) {}

  function cleanupDarkMode() {
    if (darkScrollTimer !== null) {
      clearTimeout(darkScrollTimer);
      darkScrollTimer = null;
    }
    disconnectObserver();
  }
  window.addEventListener("pagehide", cleanupDarkMode, { passive: true });
  window.addEventListener("beforeunload", cleanupDarkMode, { passive: true });
})();
