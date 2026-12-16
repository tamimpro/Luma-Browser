// Built-in background script for LumaBrowser privacy settings (WebRTC, ECH, Referrer)
// Runs in isolated extension context; never exposed to web pages.

function applyPrivacyConfig(msg) {
  try {
    if (typeof msg.webRtcEnabled === "boolean" && browser.privacy && browser.privacy.network) {
      if (browser.privacy.network.peerConnectionEnabled) {
        browser.privacy.network.peerConnectionEnabled.set({ value: msg.webRtcEnabled });
      }
      if (browser.privacy.network.webRTCIPHandlingPolicy) {
        browser.privacy.network.webRTCIPHandlingPolicy.set({
          value: msg.webRtcEnabled ? "default_public_interface_only" : "disable_non_proxied_udp"
        });
      }
    }
    if (browser.privacy && browser.privacy.websites && browser.privacy.websites.referrersEnabled) {
      browser.privacy.websites.referrersEnabled.set({ value: true });
    }
  } catch (e) {
    // Ignore unsupported privacy APIs gracefully
  }
}

try {
  const port = browser.runtime.connectNative("lumaHelper");
  port.onMessage.addListener((msg) => {
    if (!msg) return;
    if (msg.type === "apply_privacy") {
      applyPrivacyConfig(msg);
    } else if (msg.action === "toggle_reader") {
      try {
        browser.tabs.query({ active: true }).then((tabs) => {
          if (!tabs || tabs.length === 0) return;
          tabs.forEach((tab) => {
            if (typeof tab.id === "number") {
              browser.tabs.sendMessage(tab.id, { action: "toggle_reader" }).catch(() => {});
            }
          });
        }).catch(() => {});
      } catch (_) {}
    }
  });

  browser.runtime.onMessage.addListener((msg) => {
    try {
      if (msg && msg.type === "user_tap_context") {
        port.postMessage(msg);
      }
    } catch (_) {}
  });
} catch (e) {
  // Native messaging unavailable
}
