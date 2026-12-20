// LumaBrowser Native Dark Mode Signaling content script (v1.0.14).
// - Forced darkening, color inversion, and DOM style remapping are completely removed.
// - Per-site mode options: "auto" (default) | "native" | "off".
//   Any legacy stored "forced" value migrates safely to "auto" (no forced darkening).
// - Sites with native dark mode use their own dark styling when the browser theme is dark
//   (or when the site is explicitly set to "native").
// - Sites without native dark mode remain untouched in their original appearance.
(function () {
  "use strict";

  const INIT_STYLE_ID = "luma-dark-init-style";
  const SMART_STYLE_ID = "luma-dark-smart-style";
  const NATIVE_SIGNAL_STYLE_ID = "luma-dark-native-signal";
  const CACHE_KEY_PREFIX = "__luma_dark_cfg_v3:";

  let darkEnabled = false;
  let hostMode = "auto"; // "auto" | "native" | "off"

  const pageHost = (location.hostname || "").toLowerCase().replace(/^(www\.|m\.)/, "");

  function normalizeSiteMode(value) {
    const v = String(value || "").toLowerCase();
    if (v === "native" || v === "off") return v;
    // Legacy "forced" safely migrates to "auto" — never force-darken any website.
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

  function cleanupLegacyForcedArtifacts() {
    removeStyleById(INIT_STYLE_ID);
    removeStyleById(SMART_STYLE_ID);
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

  function ensureNativeSignalStyle() {
    try {
      if (document.getElementById(NATIVE_SIGNAL_STYLE_ID)) return;
      const parent = document.head || document.documentElement;
      if (!parent) return;
      const el = document.createElement("style");
      el.id = NATIVE_SIGNAL_STYLE_ID;
      // Only advertise color-scheme preference so native-dark sites use their own dark palette.
      // Never overrides background-color, color, borders, cards, buttons, or images.
      el.textContent = ":root, html { color-scheme: dark; }";
      parent.appendChild(el);
    } catch (_) {}
  }

  function resolveEffectiveMode(globalDarkEnabled, siteMode) {
    const mode = normalizeSiteMode(siteMode);
    if (mode === "off") return "off";
    if (mode === "native") return "native";
    // AUTO: signal native dark preference only when browser theme is dark.
    return globalDarkEnabled ? "native" : "off";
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
    cleanupLegacyForcedArtifacts();
    const effective = resolveEffectiveMode(darkEnabled, hostMode);
    if (effective === "native") {
      ensureNativeSignalStyle();
      if (document.documentElement) {
        document.documentElement.setAttribute("data-luma-dark", "native");
      }
    } else {
      removeStyleById(NATIVE_SIGNAL_STYLE_ID);
      if (document.documentElement) {
        document.documentElement.removeAttribute("data-luma-dark");
      }
    }
  }

  function readCachedHint() {
    try {
      const raw = sessionStorage.getItem(CACHE_KEY_PREFIX + pageHost);
      return raw ? JSON.parse(raw) : null;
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

  if (typeof module !== "undefined" && module.exports) {
    module.exports = {
      normalizeSiteMode,
      resolveEffectiveMode,
      resolveModeFromMessage
    };
  }

  const cached = readCachedHint();
  if (cached) {
    darkEnabled = !!cached.enabled;
    hostMode = normalizeSiteMode(cached.hostMode);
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
  document.addEventListener("DOMContentLoaded", applyCurrentPolicy, { once: true });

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
