// Session-only video buffer continuity helper (inline & fullscreen).
// Keeps already-buffered playback running smoothly across brief network drops, pauses cleanly
// at the end of cached buffer with a waiting-for-network status, and auto-resumes when online.
// Never bypasses DRM, never downloads whole videos beyond normal playback buffering, never stores
// permanent offline files.
(function () {
  "use strict";

  const attached = new WeakSet();
  let lastPostMs = 0;
  let resumePendingOnOnline = false;
  let statusPill = null;
  let lastBannerText = "";
  let scanTimer = null;
  let seekReportTimer = null;
  let rootObserver = null;
  let cleanedUp = false;

  function collectBufferedRanges(video) {
    const ranges = [];
    try {
      const b = video.buffered;
      if (b && b.length) {
        for (let i = 0; i < b.length && i < 16; i++) {
          ranges.push([Number(b.start(i).toFixed(2)), Number(b.end(i).toFixed(2))]);
        }
      }
    } catch (_) {}
    return ranges;
  }

  function hasRemainingBuffer(video) {
    const t = Number(video.currentTime || 0);
    const ranges = collectBufferedRanges(video);
    for (let i = 0; i < ranges.length; i++) {
      if (t >= ranges[i][0] - 0.25 && t < ranges[i][1] - 0.35) {
        return true;
      }
    }
    return false;
  }

  function isPositionBuffered(video, targetTime) {
    const ranges = collectBufferedRanges(video);
    for (let i = 0; i < ranges.length; i++) {
      if (targetTime >= ranges[i][0] - 0.1 && targetTime <= ranges[i][1] + 0.1) {
        return true;
      }
    }
    return false;
  }

  function isDrmProtected(video) {
    try {
      return !!(video && video.mediaKeys);
    } catch (_) {
      return false;
    }
  }

  function showOrUpdateBanner(text) {
    try {
      const next = text || "";
      if (next === lastBannerText) return;
      lastBannerText = next;
      if (!next) {
        if (statusPill) {
          statusPill.style.opacity = "0";
          statusPill.style.pointerEvents = "none";
        }
        return;
      }
      if (!statusPill) {
        statusPill = document.createElement("div");
        statusPill.setAttribute("data-luma-buffer-pill", "1");
        statusPill.style.cssText =
          "position:fixed;top:14px;left:50%;transform:translateX(-50%);z-index:2147483640;" +
          "padding:6px 14px;border-radius:999px;background:rgba(16,18,26,0.88);" +
          "color:#F4F6FB;font:500 12px/1.3 system-ui,-apple-system,sans-serif;" +
          "border:1px solid rgba(255,255,255,0.16);box-shadow:0 4px 16px rgba(0,0,0,0.35);" +
          "transition:opacity 180ms ease;pointer-events:none;white-space:nowrap;";
        (document.fullscreenElement || document.documentElement || document.body).appendChild(statusPill);
      } else {
        const host = document.fullscreenElement || document.documentElement || document.body;
        if (statusPill.parentElement !== host) host.appendChild(statusPill);
      }
      statusPill.textContent = next;
      statusPill.style.opacity = "1";
    } catch (_) {}
  }

  function reportState(video, reason, force) {
    try {
      const now = Date.now();
      if (!force && now - lastPostMs < 1200) return;
      lastPostMs = now;
      const ranges = collectBufferedRanges(video);
      const bufferedEnd = ranges.length ? ranges[ranges.length - 1][1] : 0;
      const isOnline = navigator.onLine !== false;
      const waitingForNet = !isOnline && !hasRemainingBuffer(video);
      const isLive = video.duration === Infinity;
      const drm = isDrmProtected(video);

      if (waitingForNet) {
        showOrUpdateBanner("Waiting for network...");
      } else if (!isOnline && hasRemainingBuffer(video)) {
        showOrUpdateBanner("Offline: playing cached buffer");
      } else {
        showOrUpdateBanner("");
      }

      if (browser && browser.runtime && browser.runtime.sendMessage) {
        browser.runtime.sendMessage({
          type: "video_buffer_state",
          pageUrl: location.href,
          mediaSrc: (video.currentSrc || video.src || "").slice(0, 512),
          reason: reason || "tick",
          isOnline: isOnline,
          currentTimeSec: Number((video.currentTime || 0).toFixed(2)),
          durationSec: Number.isFinite(video.duration) ? Number(video.duration.toFixed(2)) : -1,
          bufferedEndSec: bufferedEnd,
          bufferedRanges: ranges,
          isPlaying: !video.paused && !video.ended,
          isFullscreen: !!(document.fullscreenElement || document.webkitFullscreenElement),
          isWaitingForNetwork: waitingForNet,
          isDrmLimited: drm,
          isLiveStream: isLive
        }).catch(() => {});
      }
    } catch (_) {}
  }

  function attachToVideo(video) {
    if (!video || attached.has(video)) return;
    attached.add(video);

    video.addEventListener("waiting", () => {
      if (navigator.onLine === false) {
        if (!hasRemainingBuffer(video)) {
          resumePendingOnOnline = true;
          try { if (!video.paused) video.pause(); } catch (_) {}
        }
        reportState(video, "waiting_offline", true);
      }
    }, { passive: true });

    video.addEventListener("stalled", () => {
      if (navigator.onLine === false) {
        if (!hasRemainingBuffer(video)) {
          resumePendingOnOnline = true;
        }
        reportState(video, "stalled_offline", true);
      }
    }, { passive: true });

    video.addEventListener("error", (ev) => {
      // Do not surface a fatal player disruption when buffered media still remains during network drop.
      if (navigator.onLine === false && hasRemainingBuffer(video)) {
        try { ev.stopImmediatePropagation(); } catch (_) {}
        reportState(video, "error_suppressed_with_buffer", true);
      } else if (navigator.onLine === false) {
        resumePendingOnOnline = true;
        reportState(video, "error_offline_no_buffer", true);
      }
    }, true);

    video.addEventListener("seeking", () => {
      if (navigator.onLine === false && !isPositionBuffered(video, Number(video.currentTime || 0))) {
        resumePendingOnOnline = true;
        if (seekReportTimer !== null) clearTimeout(seekReportTimer);
        seekReportTimer = setTimeout(() => {
          seekReportTimer = null;
          if (!cleanedUp) reportState(video, "seek_outside_buffer_offline", true);
        }, 0);
      }
    }, { passive: true });

    video.addEventListener("timeupdate", () => {
      if (navigator.onLine === false) {
        reportState(video, "offline_timeupdate", false);
      }
    }, { passive: true });
  }

  function scanVideos() {
    try {
      const vids = document.querySelectorAll("video");
      for (let i = 0; i < vids.length; i++) attachToVideo(vids[i]);
    } catch (_) {}
  }

  window.addEventListener("offline", () => {
    scanVideos();
    const vids = document.querySelectorAll("video");
    vids.forEach((v) => {
      if (!v.paused && !hasRemainingBuffer(v)) {
        resumePendingOnOnline = true;
      }
      reportState(v, "network_offline", true);
    });
  }, { passive: true });

  window.addEventListener("online", () => {
    showOrUpdateBanner("");
    scanVideos();
    const vids = document.querySelectorAll("video");
    vids.forEach((v) => {
      if (resumePendingOnOnline && v.paused && !v.ended) {
        resumePendingOnOnline = false;
        try { v.play().catch(() => {}); } catch (_) {}
      }
      reportState(v, "network_online", true);
    });
  }, { passive: true });

  document.addEventListener("fullscreenchange", () => {
    const vids = document.querySelectorAll("video");
    vids.forEach((v) => reportState(v, "fullscreen_change", true));
  }, { passive: true });

  function scheduleScanVideos(delayMs) {
    if (cleanedUp || scanTimer !== null) return;
    scanTimer = setTimeout(() => {
      scanTimer = null;
      if (!cleanedUp) scanVideos();
    }, delayMs);
  }

  function cleanupBufferHelper() {
    cleanedUp = true;
    if (scanTimer !== null) {
      clearTimeout(scanTimer);
      scanTimer = null;
    }
    if (seekReportTimer !== null) {
      clearTimeout(seekReportTimer);
      seekReportTimer = null;
    }
    if (rootObserver) {
      try { rootObserver.disconnect(); } catch (_) {}
      rootObserver = null;
    }
    if (statusPill && statusPill.parentElement) {
      try { statusPill.parentElement.removeChild(statusPill); } catch (_) {}
    }
    statusPill = null;
    lastBannerText = "";
  }

  function mutationMayContainVideo(mutation) {
    const added = mutation && mutation.addedNodes;
    if (!added || added.length === 0) return false;
    for (let j = 0; j < added.length; j++) {
      const node = added[j];
      if (!node || node.nodeType !== 1) continue;
      if (node.tagName === "VIDEO") return true;
      if (node.childElementCount > 0 && typeof node.querySelector === "function") {
        // Avoid deep querySelector scans on huge containers during active online playback.
        if (navigator.onLine === false || node.childElementCount <= 32) {
          if (node.querySelector("video")) return true;
        }
      }
    }
    return false;
  }

  const isYtMusicHost = /(?:^|\.)music\.youtube\.com$/i.test(String(location.hostname || ""));

  function ensureObserver() {
    if (cleanedUp || rootObserver) return;
    if (isYtMusicHost && navigator.onLine !== false) return;
    try {
      rootObserver = new MutationObserver((mutations) => {
        if (cleanedUp) return;
        for (let i = 0; i < mutations.length; i++) {
          if (mutationMayContainVideo(mutations[i])) {
            scheduleScanVideos(navigator.onLine === false ? 250 : 900);
            return;
          }
        }
      });
      rootObserver.observe(document.documentElement || document, { childList: true, subtree: true });
    } catch (_) {}
  }

  scanVideos();
  ensureObserver();
  window.addEventListener("yt-navigate-finish", scanVideos, { passive: true });
  window.addEventListener("offline", ensureObserver, { passive: true });

  window.addEventListener("pagehide", cleanupBufferHelper, { passive: true });
  window.addEventListener("beforeunload", cleanupBufferHelper, { passive: true });
})();
