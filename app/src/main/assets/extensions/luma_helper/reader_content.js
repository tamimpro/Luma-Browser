// Structured readability-style article extractor for LumaBrowser native Reading Mode overlay.
// Leaves the live page completely unmodified and returns structured JSON via native messaging.
(function () {
  if (typeof window === "undefined" || !window.document) return;

  const NEGATIVE_RE = /(?:nav|navbar|footer|header|sidebar|aside|menu|cookie|consent|gdpr|banner|social|share|comment|disqus|related|recommend|promo|advert|sponsor|newsletter|popup|modal|widget|breadcrumb|pagination|login|signup)/i;
  const POSITIVE_RE = /(?:article|content|entry|post|story|main|body|text|prose|blog|news|chapter)/i;
  const SKIP_BLOCK_TAGS = new Set(["NAV", "FOOTER", "ASIDE", "FORM", "SCRIPT", "STYLE", "NOSCRIPT", "SVG", "BUTTON", "SELECT"]);

  function isHidden(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.hidden) return true;
    try {
      const s = window.getComputedStyle(el);
      return s.display === "none" || s.visibility === "hidden" || parseFloat(s.opacity) === 0;
    } catch (_) {
      return false;
    }
  }

  function hasNegativeAncestor(el, root) {
    let cur = el;
    while (cur && cur !== root && cur.nodeType === 1) {
      if (SKIP_BLOCK_TAGS.has(cur.tagName)) return true;
      const sig = ((cur.id || "") + " " + (typeof cur.className === "string" ? cur.className : "")).trim();
      if (NEGATIVE_RE.test(sig) && !POSITIVE_RE.test(cur.tagName)) {
        const len = (cur.innerText || "").trim().length;
        if (len < 400) return true;
      }
      if (isHidden(cur)) return true;
      cur = cur.parentElement;
    }
    return false;
  }

  function resolveMeta(selector, attr) {
    try {
      const el = document.querySelector(selector);
      if (!el) return "";
      return (el.getAttribute(attr || "content") || "").trim();
    } catch (_) {
      return "";
    }
  }

  function pickBestRoot() {
    const direct = document.querySelector("article[itemprop='articleBody'], [itemprop='articleBody'], article, main, [role='main']");
    if (direct && (direct.innerText || "").trim().length >= 220) {
      return direct;
    }
    const candidates = Array.from(document.querySelectorAll("article, main, section, div"));
    let bestEl = document.body;
    let bestScore = -1;
    for (let i = 0; i < candidates.length && i < 300; i++) {
      const el = candidates[i];
      if (!el || SKIP_BLOCK_TAGS.has(el.tagName) || isHidden(el)) continue;
      const sig = (el.id || "") + " " + (typeof el.className === "string" ? el.className : "");
      let score = 0;
      if (POSITIVE_RE.test(sig)) score += 28;
      if (NEGATIVE_RE.test(sig)) score -= 32;
      if (el.tagName === "ARTICLE") score += 40;
      if (el.tagName === "MAIN") score += 25;

      const paragraphs = el.querySelectorAll("p");
      let pChars = 0;
      for (let p = 0; p < paragraphs.length && p < 60; p++) {
        const txt = (paragraphs[p].innerText || "").trim();
        if (txt.length >= 35) pChars += Math.min(txt.length, 600);
      }
      if (pChars < 120) continue;
      score += pChars / 22;

      const links = el.querySelectorAll("a");
      let linkChars = 0;
      for (let l = 0; l < links.length && l < 80; l++) {
        linkChars += ((links[l].innerText || "").trim().length);
      }
      const totalChars = Math.max(1, (el.innerText || "").trim().length);
      const linkDensity = linkChars / totalChars;
      if (linkDensity > 0.5) score -= 45;
      else score *= (1 - linkDensity * 0.6);

      if (score > bestScore) {
        bestScore = score;
        bestEl = el;
      }
    }
    return bestEl || document.body;
  }

  function absolutizeUrl(src) {
    if (!src) return "";
    try {
      const resolved = new URL(src, location.href).href;
      return (resolved.startsWith("https://") || resolved.startsWith("http://")) ? resolved : "";
    } catch (_) {
      return "";
    }
  }

  function extractArticle() {
    const root = pickBestRoot();
    if (!root) {
      return { ok: false, reason: "No readable content found on this page." };
    }

    const ogTitle = resolveMeta("meta[property='og:title']");
    const h1El = root.querySelector("h1") || document.querySelector("h1");
    const h1Text = h1El ? (h1El.innerText || "").trim() : "";
    const title = (h1Text.length >= 4 && h1Text.length <= 180)
      ? h1Text
      : (ogTitle || (document.title || "").trim() || "Reader View");

    const siteName = resolveMeta("meta[property='og:site_name']") ||
      (location.hostname || "").replace(/^www\./, "");
    const author = resolveMeta("meta[name='author']") ||
      resolveMeta("meta[property='article:author']") ||
      ((document.querySelector("[rel='author'], .author, .byline") || {}).innerText || "").trim().slice(0, 80);
    const publishedAt = resolveMeta("meta[property='article:published_time']") ||
      (document.querySelector("time[datetime]") ? (document.querySelector("time[datetime]").getAttribute("datetime") || "") : "") ||
      ((document.querySelector("time") || {}).innerText || "").trim().slice(0, 40);
    const heroImage = absolutizeUrl(resolveMeta("meta[property='og:image']"));

    const blocks = [];
    let wordCount = 0;
    let lastText = "";
    const nodes = root.querySelectorAll("h1, h2, h3, h4, p, li, blockquote, pre, figure, img");
    const seenImg = new Set();
    if (heroImage) seenImg.add(heroImage);

    for (let i = 0; i < nodes.length && blocks.length < 360; i++) {
      const el = nodes[i];
      if (!el || hasNegativeAncestor(el, root)) continue;
      const tag = el.tagName.toLowerCase();

      if (tag === "figure") {
        const img = el.querySelector("img");
        const cap = el.querySelector("figcaption");
        if (img) {
          const src = absolutizeUrl(img.getAttribute("currentSrc") || img.src || img.getAttribute("data-src") || "");
          if (src && !seenImg.has(src)) {
            seenImg.add(src);
            blocks.push({
              type: "image",
              url: src,
              caption: cap ? (cap.innerText || "").trim().slice(0, 200) : (img.alt || "").trim().slice(0, 140)
            });
          }
        }
        continue;
      }

      if (tag === "img") {
        if (el.closest("figure")) continue;
        const w = el.naturalWidth || el.width || 0;
        const h = el.naturalHeight || el.height || 0;
        if ((w > 0 && w < 180) || (h > 0 && h < 100)) continue;
        const src = absolutizeUrl(el.currentSrc || el.src || el.getAttribute("data-src") || "");
        if (src && !seenImg.has(src)) {
          seenImg.add(src);
          blocks.push({
            type: "image",
            url: src,
            caption: (el.alt || "").trim().slice(0, 140)
          });
        }
        continue;
      }

      if (tag === "p" && el.closest("blockquote, li, figure")) continue;
      if (tag === "pre") {
        const code = (el.innerText || "").trim();
        if (code.length >= 4 && code !== lastText) {
          lastText = code;
          blocks.push({ type: "code", text: code.slice(0, 4000) });
          wordCount += code.split(/\s+/).length;
        }
        continue;
      }

      const text = (el.innerText || "").replace(/\s+/g, " ").trim();
      if (!text) continue;
      if (text === lastText) continue;
      if (tag === "h1" && text === title) continue;

      if (tag === "h1" || tag === "h2" || tag === "h3" || tag === "h4") {
        if (text.length < 2 || text.length > 220) continue;
        blocks.push({ type: "heading", level: parseInt(tag.charAt(1), 10) || 2, text: text });
      } else if (tag === "blockquote") {
        if (text.length < 10) continue;
        blocks.push({ type: "quote", text: text });
      } else if (tag === "li") {
        if (text.length < 4) continue;
        blocks.push({ type: "listItem", text: text });
      } else {
        if (text.length < 18) continue;
        blocks.push({ type: "paragraph", text: text });
      }
      lastText = text;
      wordCount += text.split(/\s+/).filter(Boolean).length;
    }

    if (blocks.length === 0 || wordCount < 25) {
      return {
        ok: false,
        reason: "Not enough article text found on this page for Reading Mode."
      };
    }

    return {
      ok: true,
      article: {
        url: location.href,
        title: title,
        siteName: siteName,
        author: author,
        publishedAt: publishedAt,
        heroImageUrl: heroImage,
        wordCount: wordCount,
        readingMinutes: Math.max(1, Math.round(wordCount / 220)),
        blocks: blocks
      }
    };
  }

  try {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg || msg.action !== "toggle_reader") return;
      const result = extractArticle();
      browser.runtime.sendMessage({
        type: "reader_article_extracted",
        ok: !!result.ok,
        reason: result.reason || "",
        article: result.article || null
      }).catch(() => {});
    });
  } catch (_) {}
})();
