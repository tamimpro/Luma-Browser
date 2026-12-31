// In-page DOM text extractor and reversible applier for LumaBrowser built-in Google Translate.
(function () {
  if (typeof window === "undefined" || !window.document) return;

  const SKIP_TAGS = new Set([
    "SCRIPT", "STYLE", "NOSCRIPT", "CODE", "PRE", "TEXTAREA", "INPUT",
    "SELECT", "OPTION", "SVG", "PATH", "CANVAS", "IFRAME", "AUDIO", "VIDEO", "MATH"
  ]);
  const MAX_NODES = 650;
  const BATCH_MAX_ITEMS = 32;
  const BATCH_MAX_CHARS = 3200;

  let trackedNodes = new Map();
  let originalTitle = "";
  let hasSavedTitle = false;
  let activeRequestId = 0;

  function isElementHidden(el) {
    if (!el || el.nodeType !== 1) return false;
    if (el.hidden) return true;
    try {
      const style = window.getComputedStyle(el);
      if (style.display === "none" || style.visibility === "hidden") return true;
    } catch (_) {}
    return false;
  }

  function shouldSkipNode(textNode) {
    if (!textNode || textNode.nodeType !== 3) return true;
    const raw = textNode.nodeValue || "";
    const trimmed = raw.trim();
    if (!trimmed || trimmed.length < 2) return true;
    // Skip pure numbers / punctuation / URLs
    if (!/[\p{L}]/u.test(trimmed)) return true;
    let cur = textNode.parentElement;
    let depth = 0;
    while (cur && depth < 12) {
      if (SKIP_TAGS.has(cur.tagName)) return true;
      if (cur.isContentEditable) return true;
      if (cur.getAttribute && cur.getAttribute("translate") === "no") return true;
      if (cur.classList && cur.classList.contains("notranslate")) return true;
      if (depth < 3 && isElementHidden(cur)) return true;
      cur = cur.parentElement;
      depth++;
    }
    return false;
  }

  function extractLeadingTrailing(raw) {
    const startMatch = raw.match(/^\s*/);
    const endMatch = raw.match(/\s*$/);
    return {
      lead: startMatch ? startMatch[0] : "",
      trail: endMatch ? endMatch[0] : ""
    };
  }

  function restoreOriginal() {
    try {
      trackedNodes.forEach((entry) => {
        if (entry && entry.node && entry.node.isConnected) {
          entry.node.nodeValue = entry.original;
        }
      });
      if (hasSavedTitle) {
        document.title = originalTitle;
      }
      activeRequestId++;
    } catch (_) {}
  }

  function collectAndSendBatches(requestId) {
    activeRequestId = requestId;
    if (trackedNodes.size === 0) {
      if (!hasSavedTitle) {
        originalTitle = document.title || "";
        hasSavedTitle = true;
      }
      let nextId = 1;
      const walker = document.createTreeWalker(
        document.body || document.documentElement,
        NodeFilter.SHOW_TEXT,
        {
          acceptNode: function (node) {
            return shouldSkipNode(node) ? NodeFilter.FILTER_REJECT : NodeFilter.FILTER_ACCEPT;
          }
        }
      );
      let node;
      while ((node = walker.nextNode()) && nextId <= MAX_NODES) {
        const raw = node.nodeValue || "";
        const trimmed = raw.trim();
        const ws = extractLeadingTrailing(raw);
        trackedNodes.set(nextId, {
          node: node,
          original: raw,
          lead: ws.lead,
          trail: ws.trail,
          trimmed: trimmed
        });
        nextId++;
      }
    }

    const entries = [];
    if (hasSavedTitle && originalTitle.trim().length >= 2) {
      entries.push({ id: 0, text: originalTitle.trim() });
    }
    trackedNodes.forEach((entry, id) => {
      if (entry && entry.trimmed && (!entry.node || entry.node.isConnected)) {
        entries.push({ id: id, text: entry.trimmed });
      }
    });

    if (entries.length === 0) {
      browser.runtime.sendMessage({
        type: "translate_nodes_batch",
        requestId: requestId,
        pageUrl: location.href,
        nodes: [],
        totalNodes: 0,
        isLast: true
      }).catch(() => {});
      return;
    }

    const batches = [];
    let current = [];
    let charCount = 0;
    for (let i = 0; i < entries.length; i++) {
      const item = entries[i];
      if (current.length > 0 && (current.length >= BATCH_MAX_ITEMS || charCount + item.text.length > BATCH_MAX_CHARS)) {
        batches.push(current);
        current = [];
        charCount = 0;
      }
      current.push(item);
      charCount += item.text.length + 18;
    }
    if (current.length > 0) batches.push(current);

    for (let b = 0; b < batches.length; b++) {
      browser.runtime.sendMessage({
        type: "translate_nodes_batch",
        requestId: requestId,
        pageUrl: location.href,
        batchIndex: b,
        batchCount: batches.length,
        totalNodes: entries.length,
        nodes: batches[b],
        isLast: b === batches.length - 1
      }).catch(() => {});
    }
  }

  function applyTranslatedNodes(requestId, items) {
    if (requestId !== activeRequestId || !Array.isArray(items)) return;
    for (let i = 0; i < items.length; i++) {
      const item = items[i];
      if (!item || typeof item.id !== "number" || typeof item.text !== "string") continue;
      if (item.id === 0) {
        document.title = item.text;
        continue;
      }
      const entry = trackedNodes.get(item.id);
      if (entry && entry.node && entry.node.isConnected) {
        entry.node.nodeValue = entry.lead + item.text + entry.trail;
      }
    }
  }

  try {
    browser.runtime.onMessage.addListener((msg) => {
      if (!msg || !msg.action) return;
      if (msg.action === "extract_translate_nodes") {
        // Always re-scan if the URL changed or forced
        if (msg.reset) {
          restoreOriginal();
          trackedNodes = new Map();
          hasSavedTitle = false;
        }
        collectAndSendBatches(Number(msg.requestId) || Date.now());
      } else if (msg.action === "apply_translated_nodes") {
        applyTranslatedNodes(Number(msg.requestId) || 0, msg.items);
      } else if (msg.action === "restore_original_nodes") {
        restoreOriginal();
      }
    });
  } catch (_) {}
})();
