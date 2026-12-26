// Built-in cosmetic filter and safe allowlisted scriptlet applier for LumaBrowser.
// Receives compiled selectors from background.js (cached EasyList/EasyPrivacy/Luma rules).
// Zero eval(), zero dynamic code execution, skipped on YouTube and Google auth/search.
(function () {
  if (typeof window === "undefined" || !window.document) return;
  const initHost = (location.hostname || "").toLowerCase().replace(/\.$/, "");
  if (initHost === "music.youtube.com") return;
  const STYLE_ID = "luma-filter-cosmetic";
  const SAFE_SCRIPTLETS = new Set(["nobab", "noop-adsbygoogle", "nowoif"]);
  let lastEnabled = true;

  function isSafeSelector(sel) {
    if (typeof sel !== "string") return false;
    const t = sel.trim();
    if (!t || t.length > 180) return false;
    if (t.indexOf("{") !== -1 || t.indexOf("}") !== -1 || t.indexOf("<") !== -1 || t.indexOf(";") !== -1) {
      return false;
    }
    return true;
  }

  function applyCosmeticCss(selectors) {
    try {
      const existing = document.getElementById(STYLE_ID);
      if (!lastEnabled || !Array.isArray(selectors) || selectors.length === 0) {
        if (existing && existing.parentNode) existing.parentNode.removeChild(existing);
        return;
      }
      const clean = [];
      const limit = Math.min(selectors.length, 240);
      for (let i = 0; i < limit; i++) {
        if (isSafeSelector(selectors[i])) clean.push(selectors[i].trim());
      }
      if (clean.length === 0) return;
      const css = clean.join(",") + "{display:none!important;visibility:hidden!important;}";
      const root = document.head || document.documentElement;
      if (!root) return;
      if (existing) {
        if (existing.textContent !== css) existing.textContent = css;
      } else {
        const style = document.createElement("style");
        style.id = STYLE_ID;
        style.textContent = css;
        root.appendChild(style);
      }
    } catch (_) {}
  }

  function applySafeScriptlets(names) {
    try {
      if (!lastEnabled || !Array.isArray(names) || names.length === 0) return;
      const w = window.wrappedJSObject || window;
      for (let i = 0; i < names.length; i++) {
        const name = String(names[i] || "").toLowerCase();
        if (!SAFE_SCRIPTLETS.has(name)) continue;
        if (name === "noop-adsbygoogle") {
          try {
            if (!Array.isArray(w.adsbygoogle)) w.adsbygoogle = [];
            w.adsbygoogle.push = function () { return 0; };
          } catch (_) {}
        } else if (name === "nobab") {
          try {
            w.blockAdBlock = { onDetected: function () { return this; }, onNotDetected: function (fn) { if (typeof fn === "function") fn(); return this; }, check: function () {} };
            w.fuckAdBlock = w.blockAdBlock;
          } catch (_) {}
        } else if (name === "nowoif") {
          try {
            const origOpen = window.open;
            window.open = function () {
              if (!navigator.userActivation || !navigator.userActivation.isActive) return null;
              return origOpen.apply(window, arguments);
            };
          } catch (_) {}
        }
      }
    } catch (_) {}
  }

  function resolveFromBroadcast(msg) {
    const host = (location.hostname || "").toLowerCase().replace(/\.$/, "");
    const canon = host.replace(/^(www\.|m\.)/, "");
    const globalList = Array.isArray(msg.cosmeticGlobalSelectors) ? msg.cosmeticGlobalSelectors : [];
    const byHost = msg.cosmeticByHost || {};
    const hostList = Array.isArray(byHost[host]) ? byHost[host]
      : (Array.isArray(byHost[canon]) ? byHost[canon] : []);
    applyCosmeticCss(globalList.concat(hostList));
    const scriptletsMap = msg.scriptletByHost || {};
    const scr = [].concat(
      Array.isArray(scriptletsMap["*"]) ? scriptletsMap["*"] : [],
      Array.isArray(scriptletsMap[host]) ? scriptletsMap[host] : [],
      Array.isArray(scriptletsMap[canon]) ? scriptletsMap[canon] : []
    );
    applySafeScriptlets(scr);
  }

  try {
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
      browser.runtime.sendMessage({
        type: "get_adblock_config",
        pageUrl: location.href
      }).then((resp) => {
        if (!resp) return;
        lastEnabled = resp.enabled !== false;
        applyCosmeticCss(resp.cosmeticSelectors || []);
        applySafeScriptlets(resp.scriptlets || []);
      }).catch(() => {});
    }
    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener((msg) => {
        if (msg && msg.action === "apply_cosmetic_rules") {
          resolveFromBroadcast(msg);
        }
      });
    }
  } catch (_) {}
})();
