// Lightweight passive tap-target inspector for LumaBrowser popup blocker.
// Runs on non-YouTube pages only (YouTube is excluded in manifest.json).
// Purely event-driven on trusted user taps, never mutates page globals.
(function () {
  try {
    function isInvisibleOverlay(el) {
      if (!el || el === document.body || el === document.documentElement) return false;
      try {
        var style = window.getComputedStyle(el);
        if (!style) return false;
        var opacity = parseFloat(style.opacity);
        if (!isNaN(opacity) && opacity < 0.08) return true;
        if (style.visibility === "hidden" || style.display === "none") return true;

        var rect = el.getBoundingClientRect();
        var vw = window.innerWidth || 1;
        var vh = window.innerHeight || 1;
        if (rect.width <= 2 || rect.height <= 2) return true;

        var pos = style.position;
        var coversMost = (rect.width >= vw * 0.72 && rect.height >= vh * 0.62);
        if ((pos === "fixed" || pos === "absolute") && coversMost) {
          var z = parseInt(style.zIndex, 10);
          var text = (el.textContent || "").trim();
          var hasVisibleMedia = !!el.querySelector("img, video, svg, picture");
          if ((!isNaN(z) && z >= 999) || (!text && !hasVisibleMedia)) {
            return true;
          }
        }
      } catch (_) {}
      return false;
    }

    function findAnchor(startEl) {
      var cur = startEl;
      var depth = 0;
      while (cur && cur.nodeType === 1 && depth < 12) {
        if (cur.tagName === "A" && cur.hasAttribute("href")) {
          return cur;
        }
        cur = cur.parentElement;
        depth++;
      }
      return null;
    }

    function findInteractiveButton(startEl) {
      var cur = startEl;
      var depth = 0;
      while (cur && cur.nodeType === 1 && depth < 8) {
        var tag = cur.tagName;
        var role = (cur.getAttribute && cur.getAttribute("role")) || "";
        if (
          tag === "BUTTON" ||
          (tag === "INPUT" && (cur.type === "submit" || cur.type === "button")) ||
          role === "button" ||
          role === "link"
        ) {
          return cur;
        }
        cur = cur.parentElement;
        depth++;
      }
      return null;
    }

    function reportTrustedTap(event) {
      try {
        if (!event || !event.isTrusted) return;
        var target = event.target;
        if (!target || target.nodeType !== 1) return;

        var anchor = findAnchor(target);
        var button = findInteractiveButton(target);
        var overlay = isInvisibleOverlay(target) || (anchor ? isInvisibleOverlay(anchor) : false);

        var rawHref = "";
        var isVisibleLink = false;
        if (anchor) {
          var attrHref = (anchor.getAttribute("href") || "").trim();
          if (attrHref && !/^javascript:/i.test(attrHref) && attrHref !== "#") {
            rawHref = anchor.href || attrHref;
            if (!overlay) {
              var aRect = anchor.getBoundingClientRect();
              var aText = (anchor.textContent || "").trim();
              var aMedia = !!anchor.querySelector("img, svg, picture, canvas");
              isVisibleLink = aRect.width > 4 && aRect.height > 4 && (aText.length > 0 || aMedia);
            }
          }
        }

        var isButton = false;
        if (button && !overlay) {
          var bRect = button.getBoundingClientRect();
          isButton = bRect.width > 4 && bRect.height > 4;
        }

        browser.runtime.sendMessage({
          type: "user_tap_context",
          pageUrl: window.location.href || "",
          href: rawHref,
          isVisibleLink: isVisibleLink,
          isOverlayTrap: overlay,
          isInteractiveButton: isButton,
          timestampMs: Date.now()
        }).catch(function () {});
      } catch (_) {}
    }

    window.addEventListener("pointerdown", reportTrustedTap, { capture: true, passive: true });
    window.addEventListener("click", reportTrustedTap, { capture: true, passive: true });
  } catch (_) {}
})();
