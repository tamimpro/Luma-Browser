// Hides YouTube mobile "Open App" upsell banners and ad slots via static CSS (zero polling),
// applies a strictly cosmetic YouTube Premium header logo swap (pure CSS, light/dark,
// desktop/mobile, no layout shift), exports page-safe visibility getters for background
// playback in GeckoView, emits passive scroll metrics, handles overlay-safe fullscreen
// settings dismissal, and runs event-driven single-session crossfade + recovery probes.
(function () {
  try {
    var doc = window.document;
    var OVERLAY_SELECTORS = [
      ".ytp-settings-menu",
      "ytm-bottom-sheet-renderer",
      ".ytm-menu-popup-renderer",
      "tp-yt-paper-dialog",
      "ytm-player-settings-dialog"
    ];
    var OPEN_APP_TEXT_RE = /^(?:open\s+app|use\s+app|get\s+app)$/i;
    var PROTECTED_TOPBAR_RE = /\b(sign\s*in|log\s*in|account|profile|avatar|search|menu|more|settings|home|back|cast|notification|notifications|create|upload|lyrics|related|up\s*next|comments|song|video|shuffle|repeat|like|dislike|playlist|save|share|minimize|expand|queue|player)\b/i;
    var adSavedMediaState = new WeakMap();
    var MAX_SKIPPABLE_AD_DURATION_SEC = 180;
    var SKIP_BUTTON_SEL = ".ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button, .ytp-ad-skip-button-slot button, [class*='skip-ad-button']";
    var PREMIUM_SVG_LIGHT =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%230F0F0F' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";
    var PREMIUM_SVG_DARK =
      "url(\"data:image/svg+xml;utf8,%3Csvg xmlns='http://www.w3.org/2000/svg' viewBox='0 0 116 20'%3E%3Crect x='0' y='0' width='28.57' height='20' rx='5.2' fill='%23FF0033'/%3E%3Cpath d='M11.43 14.29L18.86 10L11.43 5.71V14.29Z' fill='%23FFFFFF'/%3E%3Ctext x='33' y='15.4' fill='%23FFFFFF' font-family='Roboto,Arial,Helvetica,sans-serif' font-size='16.2' font-weight='700' letter-spacing='-0.65'%3EPremium%3C/text%3E%3C/svg%3E\")";

    var backgroundPlayEnabled = true;
    var crossfadeEnabled = true;
    var crossfadeSeconds = 5;
    var crossfadePhase = "IDLE";
    var crossfadePrefetchedUrl = "";
    var crossfadeTargetUrl = "";
    var crossfadeTargetTitle = "";
    var crossfadeSourceUrl = "";
    var crossfadeFadeInActive = false;
    var crossfadeNavTriggeredForUrl = "";
    var lastScrollEmitTs = 0;
    var scrollRafPending = false;
    var lastCrossfadePostTs = 0;
    var boundVideoEl = null;
    var boundVideoHandlers = null;
    var duckBaseVolume = 1;
    var isDucked = false;
    var lastAdCheckTs = 0;
    var lastAdSeekedSrc = "";

    var standaloneAppMode = false;
    var openAppSweepRafPending = false;
    var overlayReportRafPending = false;
    var ytmBarSyncRafPending = false;
    var YTM_MINI_HEIGHT_PX = 68;
    var YTM_MINI_THUMB_PX = 48;
    var YTM_MINI_INFO_GAP_PX = 12;
    var YTM_MINI_INFO_RIGHT_GAP_PX = 6;
    var YTM_MINI_PAD_LEFT_PX = 8;
    var YTM_MINI_PAD_RIGHT_PX = 4;
    var YTM_MINI_CONTENT_PAD_PX = 84;
    var pendingAvSwitch = null;
    var YTM_AV_SWITCH_WINDOW_MS = 10000;
    var YTM_AV_SWITCH_MIN_SAVED_SEC = 3.0;
    var YTM_AV_SWITCH_RESET_THRESHOLD_SEC = 1.5;
    var ytmAdSessionActive = false;
    var nativeMiniPlayerActive = false;
    var lastYtmUiEmitTs = 0;
    var lastYtmBarSyncTs = 0;
    var ytmPostClickDeadlineTs = 0;
    var ytmPostClickLastStepTs = 0;
    var ytmPostClickRafActive = false;
    var lastYtmPageOpenVal = "";
    var lastAdSkipClickTs = 0;
    var lastAdSkipBtnRef = null;
    var lastYoutubeVideoKey = "";
    var YTM_MAX_AD_DURATION_SEC = 120;
    var YTM_SKIP_BUTTON_SEL = "button.ytp-ad-skip-button, button.ytp-ad-skip-button-modern, button.ytp-skip-ad-button, .ytp-ad-skip-button-slot button, [class*='ytp-skip-ad'], .ytp-ad-survey button";
    var YTM_AD_UI_MARKER_SEL = ".ytp-ad-player-overlay, .ytp-ad-preview-container, .ytp-ad-text, .ytp-ad-duration-remaining, .ytp-ad-skip-button-slot, .ytp-ad-badge, .ytp-ad-skip-button, .ytp-ad-skip-button-modern, .ytp-skip-ad-button";

    function isMusicYoutubeHost() {
      try {
        return /(?:^|\.)music\.youtube\.com$/i.test(String(window.location.hostname || ""));
      } catch (_) {
        return false;
      }
    }

    function detectDisplayModeStandalone() {
      try {
        if (window.navigator && window.navigator.standalone === true) return true;
        if (window.matchMedia) {
          if (window.matchMedia("(display-mode: standalone)").matches) return true;
          if (window.matchMedia("(display-mode: fullscreen)").matches) return true;
        }
      } catch (_) {}
      return false;
    }

    function applyStandaloneFlag(active) {
      standaloneAppMode = !!active || detectDisplayModeStandalone();
      try {
        var root = doc.documentElement;
        if (!root) return;
        if (standaloneAppMode) {
          root.setAttribute("data-luma-standalone-yt", "1");
          scheduleOpenAppSweep();
        } else {
          root.removeAttribute("data-luma-standalone-yt");
        }
      } catch (_) {}
    }

    function buildStyleCss() {
      return (
        "ytm-app-install-banner, ytm-smart-app-banner, .ytm-app-install-banner, " +
        ".mobile-topbar-header-open-app-button, ytm-upsell-dialog-renderer, " +
        "ytmusic-upsell-dialog-renderer, ytmusic-mealbar-promo-renderer, " +
        "ytm-promoted-sparkles-web-renderer, ytm-promoted-video-renderer, " +
        "ytm-companion-ad-renderer, .ytp-ad-overlay-container, .ytp-ad-text-overlay, " +
        "ytd-ad-slot-renderer, ytm-ad-slot-renderer, " +
        "ytd-in-feed-ad-layout-renderer, ytm-in-feed-ad-layout-renderer, " +
        "ytd-display-ad-renderer, ytm-display-ad-renderer, " +
        "ytd-banner-promo-renderer, ytm-banner-promo-renderer, " +
        "ytd-statement-banner-renderer, ytm-statement-banner-renderer, " +
        "ytd-promoted-sparkles-web-renderer, ytd-promoted-sparkles-text-search-renderer, " +
        "ytd-promoted-video-renderer, ytd-compact-promoted-item-renderer, ytm-compact-promoted-item-renderer, " +
        "ytd-search-pyv-renderer, ytm-search-pyv-renderer, " +
        "ytd-companion-slot-renderer, ytd-action-companion-ad-renderer, ytm-action-companion-ad-renderer, " +
        "ytd-video-masthead-ad-v3-renderer, ytm-video-masthead-ad-renderer, " +
        "ytd-primetime-promo-renderer, ytd-brand-video-shelf-renderer, ytd-brand-video-singleton-renderer, " +
        "ytd-engagement-panel-section-list-renderer[target-id='engagement-panel-ads'], " +
        "ytm-engagement-panel-section-list-renderer[target-id='engagement-panel-ads'], " +
        "ytd-reel-video-renderer[is-ad]:not([is-ad='false']), ytm-reel-video-renderer[is-ad]:not([is-ad='false']), " +
        "ytd-reel-player-overlay-renderer[is-ad]:not([is-ad='false']), ytm-reel-player-overlay-renderer[is-ad]:not([is-ad='false']), " +
        "ytm-reel-video-renderer:not([is-ad='false']):has(ytm-ad-badge-view-model:not([hidden]):not([aria-hidden='true'])), " +
        "ytd-reel-video-renderer:not([is-ad='false']):has(ad-badge-view-model:not([hidden]):not([aria-hidden='true'])), " +
        "ytm-reel-video-renderer:not([is-ad='false']) > ytm-promoted-sparkles-web-renderer:not([hidden]), " +
        "ytd-reel-video-renderer:not([is-ad='false']) > ytd-promoted-sparkles-web-renderer:not([hidden]), " +
        "#player-ads, #masthead-ad, .video-ads, .ytp-ad-module, " +
        ".ytp-ad-player-overlay, .ytp-ad-player-overlay-instream-info, " +
        ".ytp-ad-image-overlay, .ytp-ad-action-interstitial, " +
        ".ytp-ad-preview-container, .ytp-ad-overlay-slot, " +
        "ytd-banner-promo-renderer-background, " +
        "ytd-rich-item-renderer:has(ytd-ad-slot-renderer), ytm-rich-item-renderer:has(ytm-ad-slot-renderer), " +
        "ytd-rich-section-renderer:has(ytd-statement-banner-renderer), ytd-rich-section-renderer:has(ytd-brand-video-shelf-renderer), " +
        "ytm-carousel-shelf-renderer:has(ytm-promoted-sparkles-web-renderer), ytm-promoted-sparkles-text-search-renderer, " +
        "ytmusic-player-bar-ad, ytmusic-ad-slot-renderer, ytmusic-statement-banner-renderer, " +
        "ytmusic-brand-video-shelf-renderer, ytmusic-in-feed-ad-layout-renderer, ytmusic-player-ads, " +
        "ytmusic-interstitial-promo-renderer, ytmusic-you-there-renderer, " +
        "ytd-popup-container:has(ytd-mealbar-promo-renderer), " +
        "ytmusic-popup-container:has(ytmusic-mealbar-promo-renderer), " +
        "ytmusic-popup-container:has(ytmusic-upsell-dialog-renderer), " +
        "ytd-merch-shelf-renderer, ytd-paid-content-overlay-renderer, " +
        ".ytp-paid-content-overlay, .ytp-ad-survey, .ytp-suggested-action, " +
        ".ytp-ad-visit-advertiser-button, .ytp-ad-progress-list, " +
        ".ytp-ad-action-interstitial-background-container, .ytp-ad-skip-button-text-centered, " +
        ".ytp-cards-teaser, .ytp-ce-covering-overlay, .ytp-ce-element-shadow, ytd-info-card-teaser-renderer " +
        "{ display: none !important; }" +
        // Scoped strictly to standalone shortcut app mode: remove top-right Open App pill cleanly.
        "html[data-luma-standalone-yt='1'] ytm-open-app-button, " +
        "html[data-luma-standalone-yt='1'] .open-app-button, " +
        "html[data-luma-standalone-yt='1'] .mobile-topbar-header-open-app-button, " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href*='applink'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href^='intent://'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer a[href*='play.google.com/store/apps'], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Use app' i], " +
        "html[data-luma-standalone-yt='1'] ytm-mobile-topbar-renderer [aria-label='Get app' i], " +
        "html[data-luma-standalone-yt='1'] ytmusic-nav-bar [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] ytmusic-mobile-topbar-renderer [aria-label='Open app' i], " +
        "html[data-luma-standalone-yt='1'] [data-luma-open-app-hidden='1'] " +
        "{ display: none !important; width: 0 !important; min-width: 0 !important; margin: 0 !important; padding: 0 !important; border: 0 !important; overflow: hidden !important; pointer-events: none !important; }" +
        // Cosmetic YouTube Premium header logo (desktop, mobile & YouTube Music) - pure CSS, preserves
        // exact element dimensions, hitbox, href, country code, and home-tap behavior.
        ":root { --luma-yt-premium-logo: " + PREMIUM_SVG_LIGHT + "; }" +
        "html[dark], ytd-app[dark], body[dark], html.dark-theme, ytm-app[dark], ytmusic-app, " +
        "ytm-mobile-topbar-renderer[data-mode='watch'], [data-theme='dark'] " +
        "{ --luma-yt-premium-logo: " + PREMIUM_SVG_DARK + "; }" +
        "@media (prefers-color-scheme: dark) { " +
        ":root { --luma-yt-premium-logo: " + PREMIUM_SVG_DARK + "; } " +
        "html[light], body[data-theme='light'], html.light-theme, ytd-app:not([dark]) " +
        "{ --luma-yt-premium-logo: " + PREMIUM_SVG_LIGHT + "; } " +
        "}" +
        // Desktop header logo
        "ytd-topbar-logo-renderer #logo-icon, ytd-masthead #logo-icon { " +
        "background-image: var(--luma-yt-premium-logo) !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: contain !important; " +
        "width: 116px !important; " +
        "min-width: 116px !important; " +
        "height: 20px !important; " +
        "display: inline-block !important; " +
        "}" +
        "ytd-topbar-logo-renderer #logo-icon > svg, " +
        "ytd-topbar-logo-renderer #logo-icon .yt-icon-shape, " +
        "ytd-masthead #logo-icon > svg, " +
        "ytd-masthead #logo-icon .yt-icon-shape { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}" +
        // Mobile header logo - never forces display on ytm-home-logo so search/watch hide works
        "ytm-home-logo a, ytm-home-logo button, ytm-home-logo .mobile-topbar-header-endpoint { " +
        "background-image: var(--luma-yt-premium-logo) !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: auto 20px !important; " +
        "min-width: 116px !important; " +
        "box-sizing: border-box !important; " +
        "}" +
        "ytm-home-logo a svg, ytm-home-logo button svg, ytm-home-logo .mobile-topbar-header-endpoint svg, " +
        "ytm-home-logo a c3-icon, ytm-home-logo button c3-icon, ytm-home-logo .mobile-topbar-header-endpoint c3-icon, " +
        "ytm-home-logo a yt-icon, ytm-home-logo button yt-icon, " +
        "ytm-home-logo a .yt-icon-shape, ytm-home-logo button .yt-icon-shape, " +
        "ytm-home-logo .mobile-topbar-header-endpoint .yt-icon-shape { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}" +
        // YouTube Music cosmetic Premium wordmark swap (preserves home-tap hitbox and dark theme)
        "ytmusic-nav-bar .left-content a[href='/'], " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] { " +
        "background-image: " + PREMIUM_SVG_DARK + " !important; " +
        "background-repeat: no-repeat !important; " +
        "background-position: left center !important; " +
        "background-size: auto 22px !important; " +
        "min-width: 122px !important; " +
        "min-height: 24px !important; " +
        "display: inline-flex !important; " +
        "align-items: center !important; " +
        "box-sizing: border-box !important; " +
        "}" +
        "ytmusic-nav-bar .left-content a[href='/'] img, " +
        "ytmusic-nav-bar .left-content a[href='/'] svg, " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo img, " +
        "ytmusic-nav-bar a.yt-simple-endpoint.logo svg, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar img, " +
        "ytmusic-nav-bar .logo.ytmusic-nav-bar svg, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] img, " +
        "ytmusic-mobile-topbar-renderer a[href='/'] svg { " +
        "opacity: 0 !important; pointer-events: none !important; " +
        "}" +
        // Invisible mid-song ad visuals: hide ad video frames during confirmed YouTube Music ad breaks
        // so there is zero ad flash on screen; cleared immediately when main song resumes.
        "html[data-luma-ytm-ad='1'] .html5-video-player.ad-showing video, " +
        "html[data-luma-ytm-ad='1'] .html5-video-player.ad-interrupting video, " +
        "html[data-luma-ytm-ad='1'] .ad-showing .html5-video-container, " +
        "html[data-luma-ytm-ad='1'] .ad-interrupting .html5-video-container " +
        "{ opacity: 0 !important; visibility: hidden !important; }" +
        // Scoped opaque video surface + stale poster/thumbnail suppression ONLY inside the player box
        // so previous video thumbnails never bleed through behind or above the active video.
        "ytm-player, #player-container-id, #movie_player, .html5-video-player:not(.ytp-embed-error) { " +
        "background-color: #000000 !important; isolation: isolate; " +
        "}" +
        ".html5-video-container, video.html5-main-video, #movie_player video, ytm-player video { " +
        "background-color: #000000 !important; " +
        "}" +
        ".html5-video-player.playing-mode .ytp-cued-thumbnail-overlay, " +
        ".html5-video-player.playing-mode .ytp-cued-thumbnail-overlay-image, " +
        ".html5-video-player.playing-mode .ytp-thumbnail-overlay, " +
        ".html5-video-player.buffering-mode .ytp-cued-thumbnail-overlay, " +
        ".html5-video-player.buffering-mode .ytp-cued-thumbnail-overlay-image, " +
        ".html5-video-player.buffering-mode .ytp-thumbnail-overlay, " +
        ".html5-video-player[data-luma-video-started='1'] .ytp-cued-thumbnail-overlay, " +
        ".html5-video-player[data-luma-video-started='1'] .ytp-cued-thumbnail-overlay-image, " +
        ".html5-video-player[data-luma-video-started='1'] .ytp-thumbnail-overlay, " +
        ".html5-video-player[data-luma-video-started='1'] .ytp-thumbnail-overlay-image, " +
        "ytm-player[data-luma-video-started='1'] .player-poster, " +
        "ytm-player[data-luma-video-started='1'] .video-thumbnail-overlay, " +
        "ytm-player[data-luma-video-started='1'] .player-thumbnail-overlay, " +
        "ytm-player[data-luma-video-started='1'] .ytm-media-item-thumbnail " +
        "{ display: none !important; opacity: 0 !important; visibility: hidden !important; background-image: none !important; }" +
        // Suppressed upsell dialogs and orphaned backdrops must never remain as invisible touch blockers.
        "tp-yt-iron-overlay-backdrop[data-luma-dismissed-backdrop='1'], " +
        "tp-yt-paper-dialog[data-luma-dismissed-upsell='1'] " +
        "{ display: none !important; pointer-events: none !important; }" +
        // Narrow music.youtube.com player UI protection: keep Up next, Lyrics, Comments, Related,
        // lyrics/related/comments renderers, and Song/Video (ytmusic-av-toggle) unobstructed and tappable
        // while strictly respecting YouTube Music's own [hidden] and collapsed panel states.
        "ytmusic-player-page[player-page-open_]:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] #tabs:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] #tabsContent:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] tp-yt-paper-tabs:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] tp-yt-paper-tab:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-player-queue:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-description-shelf-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-lyrics-shelf-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-section-list-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-comment-thread-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-comments-section-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] ytmusic-message-renderer:not([hidden]), " +
        "ytmusic-player-page[player-page-open_] #av-id:not([hidden]), " +
        "ytmusic-av-toggle:not([hidden]), " +
        "ytmusic-av-toggle .song-button:not([hidden]), " +
        "ytmusic-av-toggle .video-button:not([hidden]), " +
        "ytmusic-player-bar:not([hidden]), " +
        "ytmusic-player-bar .left-controls:not([hidden]), " +
        "ytmusic-player-bar .middle-controls:not([hidden]), " +
        "ytmusic-player-bar .right-controls:not([hidden]), " +
        "ytmusic-player-bar ytmusic-like-button-renderer:not([hidden]), " +
        "ytmusic-player-bar ytmusic-menu-renderer:not([hidden]), " +
        "ytmusic-responsive-list-item-renderer ytmusic-menu-renderer:not([hidden]) " +
        "{ pointer-events: auto; }" +
        "ytmusic-av-toggle[disabled], ytmusic-av-toggle .song-button[disabled], ytmusic-av-toggle .video-button[disabled], " +
        "ytmusic-av-toggle [aria-disabled='true'] { pointer-events: none; }" +
        // Premium-feel touch responsiveness and smooth contained scrolling on YouTube Music.
        // Do not attach transitions to high-volume list rows so scrolling/tapping never triggers transitionend loops.
        "ytmusic-player-bar button, ytmusic-player-bar tp-yt-paper-icon-button, " +
        "ytmusic-player-page tp-yt-paper-tab, ytmusic-av-toggle button, " +
        "ytmusic-responsive-list-item-renderer, ytmusic-player-queue-item, " +
        "ytmusic-menu-renderer tp-yt-paper-icon-button, " +
        "ytm-video-with-context-renderer, ytm-compact-video-renderer, ytm-rich-item-renderer, " +
        "ytm-media-item, .ytp-button, ytm-pivot-bar-item-renderer, ytm-reel-player-overlay-renderer button " +
        "{ touch-action: manipulation; -webkit-tap-highlight-color: transparent; }" +
        "ytmusic-player-page .content.ytmusic-player-page, " +
        "ytmusic-player-page ytmusic-player-queue, " +
        "ytmusic-player-page ytmusic-description-shelf-renderer, " +
        "ytmusic-player-page ytmusic-lyrics-shelf-renderer, " +
        "ytmusic-player-page ytmusic-section-list-renderer " +
        "{ -webkit-overflow-scrolling: touch; overscroll-behavior: contain; scrollbar-width: none; }" +
        // Always respect YouTube Music's own [hidden] state and deduplicated control markers.
        "ytmusic-player-bar[hidden], ytmusic-player-bar [hidden], " +
        "ytmusic-player-bar [data-luma-dup-control='1'] " +
        "{ display: none !important; pointer-events: none !important; }" +
        // Keep desktop-class YouTube Music player layout and ALL player-bar buttons crisp on phone-width screens.
        "@media (max-width: 720px) { " +
        "ytmusic-player-page .content.ytmusic-player-page { " +
        "display: flex !important; flex-direction: column !important; " +
        "padding: 12px 12px 136px 12px !important; box-sizing: border-box !important; overflow-y: auto !important; " +
        "} " +
        "ytmusic-player-page .main-panel.ytmusic-player-page { " +
        "width: 100% !important; max-width: 100% !important; margin: 0 !important; padding: 0 !important; " +
        "} " +
        "ytmusic-player-page .side-panel.ytmusic-player-page { " +
        "width: 100% !important; max-width: 100% !important; min-width: 0 !important; " +
        "margin: 12px 0 0 0 !important; padding: 0 !important; height: auto !important; " +
        "} " +
        "ytmusic-player-page #av-id, ytmusic-av-toggle { " +
        "margin: 8px auto !important; max-width: 100% !important; " +
        "} " +
        "ytmusic-player-page tp-yt-paper-tabs.tab-header-container, " +
        "ytmusic-player-page #tabsContent { " +
        "width: 100% !important; max-width: 100% !important; overflow-x: auto !important; " +
        "} " +
        "ytmusic-player-page tp-yt-paper-tab { " +
        "flex: 1 0 auto !important; min-width: 0 !important; padding: 0 10px !important; " +
        "white-space: nowrap !important; font-size: 13px !important; " +
        "} " +
        "ytmusic-player-page ytmusic-description-shelf-renderer, " +
        "ytmusic-player-page ytmusic-lyrics-shelf-renderer, " +
        "ytmusic-player-page ytmusic-player-queue, " +
        "ytmusic-player-page ytmusic-section-list-renderer { " +
        "max-width: 100% !important; overflow-x: hidden !important; " +
        "} " +
        // Never allow duplicate transport buttons inside middle-controls or right-controls in either mode.
        "ytmusic-player-bar .middle-controls .play-pause-button, " +
        "ytmusic-player-bar .middle-controls .next-button, " +
        "ytmusic-player-bar .middle-controls .previous-button, " +
        "ytmusic-player-bar .right-controls .play-pause-button, " +
        "ytmusic-player-bar .right-controls .next-button, " +
        "ytmusic-player-bar .right-controls .previous-button { " +
        "display: none !important; pointer-events: none !important; " +
        "} " +
        // Keep floating mini-video container above the 68px player bar so it never covers bottom-left text.
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player[player-ui-state='MINIPLAYER'], " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-page:not([player-page-open_]) #song-image { " +
        "bottom: " + (YTM_MINI_HEIGHT_PX + 4) + "px !important; " +
        "} " +
        // Bottom content clearance so the last list item is never hidden behind the mini player bar.
        "html:not([data-luma-ytm-player-open='1']) ytmusic-browse-response, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-search-page, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-tabbed-search-results-renderer, " +
        "html:not([data-luma-ytm-player-open='1']) #contents.ytmusic-section-list-renderer { " +
        "padding-bottom: " + YTM_MINI_CONTENT_PAD_PX + "px !important; box-sizing: border-box !important; " +
        "} " +
        // Clean single-source-of-truth thumbnail slot: strictly in-flow 48x48 square, zero overlap, z-index 0.
        "ytmusic-player-bar .thumbnail-image-wrapper, " +
        "ytmusic-player-bar .middle-controls .thumbnail-image-wrapper, " +
        "ytmusic-player-bar [data-luma-mini-thumb='1'] { " +
        "order: 0 !important; position: relative !important; inset: auto !important; float: none !important; " +
        "transform: none !important; flex: 0 0 " + YTM_MINI_THUMB_PX + "px !important; flex-shrink: 0 !important; " +
        "width: " + YTM_MINI_THUMB_PX + "px !important; height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "min-width: " + YTM_MINI_THUMB_PX + "px !important; min-height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "max-width: " + YTM_MINI_THUMB_PX + "px !important; max-height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "margin: 0 !important; padding: 0 !important; border-radius: 4px !important; " +
        "overflow: hidden !important; z-index: 0 !important; align-self: center !important; " +
        "} " +
        "ytmusic-player-bar .thumbnail-image-wrapper img, " +
        "ytmusic-player-bar .middle-controls img.image, " +
        "ytmusic-player-bar [data-luma-mini-thumb='1'] img { " +
        "position: static !important; inset: auto !important; float: none !important; transform: none !important; " +
        "width: " + YTM_MINI_THUMB_PX + "px !important; height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "min-width: " + YTM_MINI_THUMB_PX + "px !important; min-height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "max-width: " + YTM_MINI_THUMB_PX + "px !important; max-height: " + YTM_MINI_THUMB_PX + "px !important; " +
        "object-fit: cover !important; display: block !important; margin: 0 !important; padding: 0 !important; " +
        "z-index: 0 !important; " +
        "} " +
        // Clean reserved-space title+artist column: flex 1, min-width 0, explicit 12px gap after thumbnail, z-index 1.
        "ytmusic-player-bar .content-info-wrapper, " +
        "ytmusic-player-bar .middle-controls .content-info-wrapper, " +
        "ytmusic-player-bar [data-luma-mini-info='1'] { " +
        "order: 1 !important; position: relative !important; inset: auto !important; float: none !important; " +
        "transform: none !important; flex: 1 1 0 !important; min-width: 0 !important; " +
        "width: auto !important; max-width: 100% !important; " +
        "margin: 0 " + YTM_MINI_INFO_RIGHT_GAP_PX + "px 0 " + YTM_MINI_INFO_GAP_PX + "px !important; " +
        "padding: 0 !important; display: flex !important; flex-direction: column !important; " +
        "justify-content: center !important; align-items: flex-start !important; " +
        "overflow: hidden !important; z-index: 1 !important; " +
        "} " +
        "ytmusic-player-bar .content-info-wrapper .title, " +
        "ytmusic-player-bar .content-info-wrapper .byline-wrapper, " +
        "ytmusic-player-bar .content-info-wrapper .byline, " +
        "ytmusic-player-bar .content-info-wrapper .subtitle, " +
        "ytmusic-player-bar .content-info-wrapper yt-formatted-string, " +
        "ytmusic-player-bar [data-luma-mini-info='1'] yt-formatted-string { " +
        "position: static !important; inset: auto !important; transform: none !important; " +
        "display: block !important; width: 100% !important; max-width: 100% !important; min-width: 0 !important; " +
        "white-space: nowrap !important; overflow: hidden !important; text-overflow: ellipsis !important; " +
        "text-align: left !important; margin: 0 !important; padding: 0 !important; line-height: 1.25 !important; " +
        "} " +
        "ytmusic-player-bar .volume-slider, ytmusic-player-bar .expand-volume-slider { " +
        "display: none !important; " +
        "} " +
        // MINI PLAYER MODE: strictly ONE clean 68px row: [48px Thumbnail] [12px gap + Title/Artist] [Prev] [Play/Pause] [Next] [Expand].
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([hidden]):not([player-page-open_]) { " +
        "display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; " +
        "align-items: center !important; justify-content: flex-start !important; " +
        "height: " + YTM_MINI_HEIGHT_PX + "px !important; min-height: " + YTM_MINI_HEIGHT_PX + "px !important; " +
        "max-height: " + YTM_MINI_HEIGHT_PX + "px !important; " +
        "width: 100% !important; max-width: 100vw !important; " +
        "padding: 0 " + YTM_MINI_PAD_RIGHT_PX + "px 0 " + YTM_MINI_PAD_LEFT_PX + "px !important; " +
        "margin: 0 !important; gap: 0 !important; " +
        "box-sizing: border-box !important; overflow: hidden !important; " +
        "grid-template-areas: none !important; grid-template-columns: none !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) #progress-bar { " +
        "position: absolute !important; top: 0 !important; left: 0 !important; right: 0 !important; " +
        "width: 100% !important; height: 2px !important; min-height: 2px !important; max-height: 2px !important; " +
        "--paper-slider-height: 2px !important; margin: 0 !important; padding: 0 !important; " +
        "overflow: hidden !important; pointer-events: none !important; z-index: 2 !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .middle-controls, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) [data-luma-mini-row='1'] { " +
        "order: 1 !important; position: relative !important; inset: auto !important; transform: none !important; " +
        "flex: 1 1 0 !important; width: auto !important; max-width: none !important; " +
        "min-width: 0 !important; height: 56px !important; margin: 0 !important; padding: 0 !important; gap: 0 !important; " +
        "display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; " +
        "align-items: center !important; justify-content: flex-start !important; overflow: hidden !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .middle-controls-buttons { " +
        "display: none !important; pointer-events: none !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .left-controls { " +
        "order: 2 !important; flex: 0 0 auto !important; width: auto !important; min-width: 0 !important; " +
        "height: 56px !important; margin: 0 !important; padding: 0 !important; " +
        "display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; " +
        "align-items: center !important; gap: 0 !important; overflow: hidden !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .left-controls-buttons:not([hidden]) { " +
        "display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; " +
        "align-items: center !important; gap: 0 !important; margin: 0 !important; padding: 0 !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .left-controls-buttons .previous-button, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .left-controls-buttons .next-button { " +
        "flex: 0 0 32px !important; width: 32px !important; height: 40px !important; min-width: 32px !important; padding: 4px !important; margin: 0 !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .left-controls-buttons .play-pause-button { " +
        "flex: 0 0 36px !important; width: 36px !important; height: 40px !important; min-width: 36px !important; padding: 4px !important; margin: 0 !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .time-info, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .spinner { " +
        "display: none !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls { " +
        "order: 3 !important; flex: 0 0 auto !important; width: auto !important; min-width: 0 !important; " +
        "height: 56px !important; margin: 0 !important; padding: 0 !important; " +
        "display: flex !important; flex-direction: row !important; flex-wrap: nowrap !important; " +
        "align-items: center !important; justify-content: flex-end !important; overflow: hidden !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls .volume, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls .repeat, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls .shuffle, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls .expand-repeat, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls .expand-shuffle, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls ytmusic-cast-button, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls ytmusic-like-button-renderer, " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .right-controls ytmusic-menu-renderer { " +
        "display: none !important; " +
        "} " +
        "html:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) .toggle-player-page-button { " +
        "flex: 0 0 32px !important; width: 32px !important; height: 40px !important; min-width: 32px !important; padding: 4px !important; margin: 0 !important; flex-shrink: 0 !important; " +
        "} " +
        // When Luma's single native Compose mini player is active on narrow viewports, collapse the web bar
        // invisibly while keeping it mounted so media commands and expand button continue working cleanly.
        "html[data-luma-native-mini='1']:not([data-luma-ytm-player-open='1']) ytmusic-player-bar:not([player-page-open_]) { " +
        "opacity: 0 !important; pointer-events: none !important; visibility: hidden !important; " +
        "height: 0 !important; min-height: 0 !important; max-height: 0 !important; " +
        "padding: 0 !important; margin: 0 !important; overflow: hidden !important; border: none !important; " +
        "} " +
        "html[data-luma-native-mini='1']:not([data-luma-ytm-player-open='1']) ytmusic-browse-response, " +
        "html[data-luma-native-mini='1']:not([data-luma-ytm-player-open='1']) ytmusic-search-page { " +
        "padding-bottom: 108px !important; box-sizing: border-box !important; " +
        "} " +
        "#luma-ytm-save-offline-btn { " +
        "display: inline-flex !important; align-items: center !important; justify-content: center !important; " +
        "gap: 6px !important; min-height: 36px !important; padding: 6px 14px !important; margin: 8px auto 4px auto !important; " +
        "border-radius: 999px !important; border: 1px solid rgba(255,255,255,0.22) !important; " +
        "background: rgba(255,255,255,0.10) !important; color: #FFFFFF !important; " +
        "font-family: Roboto, Arial, sans-serif !important; font-size: 13px !important; font-weight: 500 !important; " +
        "line-height: 1.2 !important; cursor: pointer !important; z-index: 4 !important; " +
        "} " +
        // FULL PLAYER MODE: clean non-overlapping transport bar preserving ALL required controls.
        // Reserve top 24px strictly for #progress-bar so the slider hitbox never covers control buttons.
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar:not([hidden]), " +
        "ytmusic-player-bar[player-page-open_]:not([hidden]) { " +
        "display: flex !important; flex-wrap: wrap !important; align-items: center !important; " +
        "justify-content: space-between !important; height: auto !important; min-height: 88px !important; " +
        "max-width: 100vw !important; padding: 24px 8px 8px 8px !important; box-sizing: border-box !important; " +
        "overflow: visible !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar #progress-bar, " +
        "ytmusic-player-bar[player-page-open_] #progress-bar { " +
        "height: 20px !important; min-height: 20px !important; max-height: 20px !important; " +
        "top: 0 !important; left: 0 !important; right: 0 !important; z-index: 2 !important; " +
        "touch-action: none !important; pointer-events: auto !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .middle-controls, " +
        "ytmusic-player-bar[player-page-open_] .middle-controls { " +
        "order: 1 !important; position: relative !important; z-index: 3 !important; " +
        "width: 100% !important; max-width: 100% !important; " +
        "min-width: 0 !important; margin: 0 0 4px 0 !important; padding: 0 !important; " +
        "display: flex !important; flex-wrap: nowrap !important; align-items: center !important; " +
        "justify-content: space-between !important; overflow: hidden !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .middle-controls-buttons:not([hidden]), " +
        "ytmusic-player-bar[player-page-open_] .middle-controls-buttons:not([hidden]) { " +
        "display: flex !important; align-items: center !important; flex-shrink: 0 !important; " +
        "overflow: visible !important; margin-left: 6px !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .left-controls, " +
        "ytmusic-player-bar[player-page-open_] .left-controls { " +
        "order: 2 !important; position: relative !important; z-index: 3 !important; " +
        "flex: 0 1 auto !important; width: auto !important; min-width: 0 !important; " +
        "display: flex !important; align-items: center !important; gap: 2px !important; overflow: visible !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .right-controls, " +
        "ytmusic-player-bar[player-page-open_] .right-controls { " +
        "order: 3 !important; position: relative !important; z-index: 3 !important; " +
        "flex: 0 1 auto !important; width: auto !important; min-width: 0 !important; " +
        "display: flex !important; align-items: center !important; gap: 2px !important; overflow: visible !important; " +
        "} " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .left-controls-buttons:not([hidden]), " +
        "html[data-luma-ytm-player-open='1'] ytmusic-player-bar .right-controls-buttons:not([hidden]), " +
        "ytmusic-player-bar[player-page-open_] .left-controls-buttons:not([hidden]), " +
        "ytmusic-player-bar[player-page-open_] .right-controls-buttons:not([hidden]) { " +
        "display: flex !important; align-items: center !important; gap: 0 !important; " +
        "overflow: visible !important; flex-wrap: nowrap !important; " +
        "} " +
        "ytmusic-player-bar .time-info { " +
        "font-size: 11px !important; white-space: nowrap !important; margin: 0 4px !important; " +
        "} " +
        "ytmusic-player-bar .shuffle, ytmusic-player-bar .repeat, " +
        "ytmusic-player-bar .toggle-player-page-button, ytmusic-player-bar ytmusic-cast-button, " +
        "ytmusic-player-bar ytmusic-like-button-renderer, ytmusic-player-bar ytmusic-menu-renderer { " +
        "flex-shrink: 0 !important; overflow: visible !important; " +
        "} " +
        "ytmusic-responsive-list-item-renderer { " +
        "max-width: 100% !important; box-sizing: border-box !important; " +
        "} " +
        "ytmusic-responsive-list-item-renderer ytmusic-menu-renderer, " +
        "ytmusic-responsive-list-item-renderer .menu { " +
        "flex-shrink: 0 !important; overflow: visible !important; " +
        "} " +
        "}"
      );
    }

    function safeSend(payload) {
      if (typeof browser === "undefined" || !browser.runtime || !browser.runtime.sendMessage) return;
      try {
        browser.runtime.sendMessage(payload).catch(function () {});
      } catch (_) {}
    }

    function injectStyle() {
      var target = document.head || document.documentElement;
      if (!target) return;
      var existing = document.getElementById("luma-yt-clean-style");
      if (existing) {
        if (existing.parentElement !== target) {
          target.appendChild(existing);
        }
        return;
      }
      var style = document.createElement("style");
      style.id = "luma-yt-clean-style";
      style.textContent = buildStyleCss();
      target.appendChild(style);
    }

    var isDraggingMediaTarget = false;
    function isMediaDragTarget(target) {
      if (!target || typeof target.closest !== "function") return false;
      try {
        var sel = "video, input[type='range'], [role='slider'], .progress-bar, .player-controls-content, " +
          ".ytp-progress-bar-container, ytm-custom-control, .ytmusic-player-bar, #player-control-container";
        if (isMusicYoutubeHost()) {
          sel += ", ytmusic-player-page, ytmusic-tab-renderer, ytmusic-player-queue, " +
            "ytmusic-description-shelf-renderer, ytmusic-lyrics-shelf-renderer, " +
            "ytmusic-section-list-renderer, ytmusic-av-toggle, tp-yt-paper-tabs, " +
            "ytmusic-player-bar, ytmusic-menu-renderer, ytmusic-like-button-renderer, " +
            "ytmusic-responsive-list-item-renderer, ytmusic-player-queue-item";
        }
        return !!target.closest(sel);
      } catch (_) {
        return false;
      }
    }
    function isPopulatedLegitPopup(el) {
      if (!el || !isElementVisible(el)) return false;
      try {
        var rect = el.getBoundingClientRect ? el.getBoundingClientRect() : null;
        if (!rect || rect.width <= 24 || rect.height <= 24) return false;
        if (el.getAttribute && (el.getAttribute("data-luma-dismissed-upsell") === "1" || el.getAttribute("aria-hidden") === "true")) {
          return false;
        }
        var tag = String(el.tagName || "").toUpperCase();
        if (tag === "YTMUSIC-MENU-POPUP-RENDERER") {
          var hasItems = !!(el.querySelector && el.querySelector(
            "ytmusic-menu-service-item-renderer, ytmusic-menu-navigation-item-renderer, tp-yt-paper-item, a, button"
          ));
          if (!hasItems && (!el.textContent || !el.textContent.trim())) return false;
        }
        return true;
      } catch (_) {
        return false;
      }
    }

    function hasPotentialYtmOverlayLock() {
      if (!isMusicYoutubeHost()) return false;
      try {
        var docRef = document;
        if (docRef.querySelector("tp-yt-iron-overlay-backdrop.opened, tp-yt-iron-overlay-backdrop[opened], tp-yt-paper-dialog[opened]")) {
          return true;
        }
        if (docRef.querySelector("ytmusic-app[inert], ytmusic-app-layout[inert], ytmusic-player-page[inert], ytmusic-player-bar[inert], body[inert], html[inert]")) {
          return true;
        }
        if (docRef.body && docRef.body.style && docRef.body.style.pointerEvents === "none") return true;
        if (docRef.documentElement && docRef.documentElement.style && docRef.documentElement.style.pointerEvents === "none") return true;
        var bar = docRef.querySelector("ytmusic-player-bar");
        if (bar && bar.style && bar.style.pointerEvents === "none") return true;
        var page = docRef.querySelector("ytmusic-player-page");
        if (page && page.style && page.style.pointerEvents === "none") return true;
      } catch (_) {}
      return false;
    }

    function releaseStaleInertAndPointerLocks(docRef) {
      var containers = docRef.querySelectorAll("ytmusic-app, ytmusic-app-layout, ytmusic-player-page, ytmusic-player-bar");
      for (var c = 0; c < containers.length; c++) {
        var node = containers[c];
        if (node.hasAttribute && node.hasAttribute("inert")) node.removeAttribute("inert");
        if (node.style && node.style.pointerEvents === "none") {
          node.style.removeProperty("pointer-events");
        }
      }
      if (docRef.body) {
        if (docRef.body.hasAttribute && docRef.body.hasAttribute("inert")) docRef.body.removeAttribute("inert");
        if (docRef.body.style && docRef.body.style.pointerEvents === "none") {
          docRef.body.style.removeProperty("pointer-events");
        }
      }
      if (docRef.documentElement) {
        if (docRef.documentElement.hasAttribute && docRef.documentElement.hasAttribute("inert")) {
          docRef.documentElement.removeAttribute("inert");
        }
        if (docRef.documentElement.style && docRef.documentElement.style.pointerEvents === "none") {
          docRef.documentElement.style.removeProperty("pointer-events");
        }
      }
    }

    function clearStuckYtMusicOverlays(directBackdropTap) {
      if (!isMusicYoutubeHost()) return;
      try {
        var docRef = document;
        // Close suppressed upsell or mealbar dialogs so Polymer releases backdrops & focus locks.
        var dialogs = docRef.querySelectorAll("tp-yt-paper-dialog");
        var closedUpsell = false;
        for (var i = 0; i < dialogs.length; i++) {
          var dlg = dialogs[i];
          var isUpsell = !!(dlg.querySelector && dlg.querySelector("ytmusic-upsell-dialog-renderer, ytmusic-mealbar-promo-renderer, ytmusic-you-there-renderer"));
          if (!isUpsell) continue;
          if (dlg.hasAttribute("opened")) closedUpsell = true;
          dlg.setAttribute("data-luma-dismissed-upsell", "1");
          var closeBtn = dlg.querySelector(
            "button[aria-label*='Close' i], button[aria-label*='Dismiss' i], button[aria-label*='No thanks' i], " +
            "button[aria-label*='Not now' i], .dismiss-button button, yt-button-renderer button"
          );
          if (closeBtn && typeof closeBtn.click === "function" && dlg.hasAttribute("opened")) {
            try { closeBtn.click(); } catch (_) {}
          }
          if (typeof dlg.close === "function" && dlg.hasAttribute("opened")) {
            try { dlg.close(); } catch (_) {}
          }
          try {
            dlg.removeAttribute("opened");
            dlg.setAttribute("aria-hidden", "true");
            dlg.style.setProperty("pointer-events", "none", "important");
          } catch (_) {}
        }

        // Preserve backdrops only for genuinely visible, populated non-upsell dialogs or menus.
        var hasLegitDialog = false;
        for (var j = 0; j < dialogs.length; j++) {
          var d = dialogs[j];
          if (d.getAttribute("data-luma-dismissed-upsell") === "1") continue;
          if (d.hasAttribute("opened") && isPopulatedLegitPopup(d)) {
            hasLegitDialog = true;
            break;
          }
        }
        if (!hasLegitDialog) {
          var openPopups = docRef.querySelectorAll("tp-yt-iron-dropdown[opened], ytmusic-menu-popup-renderer");
          for (var op = 0; op < openPopups.length; op++) {
            if (isPopulatedLegitPopup(openPopups[op])) {
              hasLegitDialog = true;
              break;
            }
          }
        }
        if (hasLegitDialog) {
          // Only release backdrop dismissal when a real user-opened dialog is actively visible.
          var liveBackdrops = docRef.querySelectorAll("tp-yt-iron-overlay-backdrop[data-luma-dismissed-backdrop='1']");
          for (var lb = 0; lb < liveBackdrops.length; lb++) {
            var lbd = liveBackdrops[lb];
            lbd.removeAttribute("data-luma-dismissed-backdrop");
            try {
              lbd.style.removeProperty("pointer-events");
              lbd.style.removeProperty("display");
            } catch (_) {}
          }
        } else {
          // Always clear stale backdrops and inert/pointer-events locks when no legit dialog is open.
          var backdrops = docRef.querySelectorAll("tp-yt-iron-overlay-backdrop");
          for (var b = 0; b < backdrops.length; b++) {
            var bd = backdrops[b];
            var isOpenBd = (bd.classList && bd.classList.contains("opened")) || (bd.hasAttribute && bd.hasAttribute("opened"));
            if (closedUpsell || directBackdropTap || isOpenBd) {
              if (bd.classList) bd.classList.remove("opened");
              if (bd.removeAttribute) bd.removeAttribute("opened");
              if (bd.getAttribute && bd.getAttribute("data-luma-dismissed-backdrop") !== "1") {
                bd.setAttribute("data-luma-dismissed-backdrop", "1");
              }
              try {
                bd.style.setProperty("pointer-events", "none", "important");
                bd.style.setProperty("display", "none", "important");
              } catch (_) {}
            }
          }
          releaseStaleInertAndPointerLocks(docRef);
        }
      } catch (_) {}
    }

    function resetMediaDragState() {
      isDraggingMediaTarget = false;
    }

    window.addEventListener("pointerdown", function (ev) {
      var target = ev && ev.target;
      if (isMusicYoutubeHost()) {
        var el = target && target.nodeType === 1 ? target : (target && target.parentElement);
        var tappedBackdrop = !!(el && (el.tagName === "TP-YT-IRON-OVERLAY-BACKDROP" || (el.closest && el.closest("tp-yt-iron-overlay-backdrop"))));
        var adActive = !!(document.documentElement && document.documentElement.getAttribute("data-luma-ytm-ad") === "1");
        if (tappedBackdrop || adActive || hasPotentialYtmOverlayLock()) {
          clearStuckYtMusicOverlays(tappedBackdrop);
        }
      }
      isDraggingMediaTarget = isMediaDragTarget(target);
    }, { passive: true, capture: true });
    window.addEventListener("pointerup", resetMediaDragState, { passive: true, capture: true });
    window.addEventListener("pointercancel", resetMediaDragState, { passive: true, capture: true });
    window.addEventListener("touchcancel", resetMediaDragState, { passive: true, capture: true });
    window.addEventListener("blur", resetMediaDragState, { passive: true });

    // Emit passive scroll metrics so the browser chrome and shortcut pull-to-refresh work smoothly.
    function emitScrollMetrics(force) {
      try {
        var now = Date.now();
        if (!force && now - lastScrollEmitTs < 65) return;
        lastScrollEmitTs = now;
        var docEl = document.documentElement;
        var body = document.body;
        var scrollY = window.scrollY || (docEl ? docEl.scrollTop : 0) || (body ? body.scrollTop : 0) || 0;
        var scrollHeight = Math.max(
          docEl ? docEl.scrollHeight : 0,
          body ? body.scrollHeight : 0
        );
        var viewportHeight = window.innerHeight || (docEl ? docEl.clientHeight : 0) || 0;
        var roundedY = Math.round(Math.max(0, scrollY));
        var onYtm = isMusicYoutubeHost();
        var ytmPlayerOpen = false;
        if (onYtm) {
          ytmPlayerOpen = !!(doc.querySelector && doc.querySelector("ytmusic-player-page[player-page-open_]"));
        }
        safeSend({
          type: "page_scroll_metrics",
          pageUrl: window.location.href || "",
          scrollHeight: Math.round(scrollHeight),
          viewportHeight: Math.round(viewportHeight),
          scrollY: roundedY,
          atTop: onYtm ? false : (roundedY <= 2),
          isShorts: isShortsPage(),
          isDraggingMedia: isDraggingMediaTarget || ytmPlayerOpen
        });
      } catch (_) {}
    }

    function scheduleScrollMetrics() {
      if (scrollRafPending) return;
      scrollRafPending = true;
      var run = function () {
        scrollRafPending = false;
        emitScrollMetrics(false);
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        scrollRafPending = false;
        emitScrollMetrics(false);
      }
    }

    function isYtMusicControlUsable(el) {
      if (!el) return false;
      try {
        if (el.disabled === true) return false;
        if (el.hasAttribute && (el.hasAttribute("hidden") || el.hasAttribute("disabled"))) return false;
        if (el.getAttribute && (el.getAttribute("aria-hidden") === "true" || el.getAttribute("aria-disabled") === "true")) return false;
      } catch (_) {
        return false;
      }
      return true;
    }

    function dedupeYtMusicPlayerBarControls(bar) {
      if (!bar || !bar.querySelectorAll) return;
      var selectors = [".previous-button", ".play-pause-button", ".next-button", ".toggle-player-page-button"];
      for (var s = 0; s < selectors.length; s++) {
        var sel = selectors[s];
        var nodes = bar.querySelectorAll(sel);
        if (!nodes || nodes.length <= 1) {
          if (nodes && nodes.length === 1 && nodes[0].hasAttribute && nodes[0].hasAttribute("data-luma-dup-control")) {
            nodes[0].removeAttribute("data-luma-dup-control");
          }
          continue;
        }
        var primary = null;
        for (var i = 0; i < nodes.length; i++) {
          var cand = nodes[i];
          if (!isYtMusicControlUsable(cand)) continue;
          if (sel !== ".toggle-player-page-button" && cand.closest && cand.closest(".left-controls-buttons")) {
            primary = cand;
            break;
          }
        }
        if (!primary) {
          for (var j = 0; j < nodes.length; j++) {
            if (isYtMusicControlUsable(nodes[j])) {
              primary = nodes[j];
              break;
            }
          }
        }
        if (!primary) {
          // Never hide every button if YouTube Music is mid-transition swapping controls.
          for (var m = 0; m < nodes.length; m++) {
            if (nodes[m] && nodes[m].hasAttribute && nodes[m].hasAttribute("data-luma-dup-control")) {
              nodes[m].removeAttribute("data-luma-dup-control");
            }
          }
          continue;
        }
        for (var k = 0; k < nodes.length; k++) {
          var el = nodes[k];
          if (!el) continue;
          if (el === primary) {
            if (el.hasAttribute && el.hasAttribute("data-luma-dup-control")) {
              el.removeAttribute("data-luma-dup-control");
            }
          } else {
            if (el.getAttribute && el.getAttribute("data-luma-dup-control") !== "1") {
              el.setAttribute("data-luma-dup-control", "1");
            }
          }
        }
      }
    }

    function clearYtMusicMiniPlayerNormalization(bar) {
      if (!bar || !bar.querySelectorAll) return;
      var tagged = bar.querySelectorAll("[data-luma-mini-thumb], [data-luma-mini-info], [data-luma-mini-row]");
      for (var i = 0; i < tagged.length; i++) {
        var el = tagged[i];
        if (!el) continue;
        el.removeAttribute("data-luma-mini-thumb");
        el.removeAttribute("data-luma-mini-info");
        el.removeAttribute("data-luma-mini-row");
      }
    }

    function normalizeYtMusicMiniPlayer(bar) {
      if (!bar || !bar.querySelector || doc.hidden) return;
      var infoCol = bar.querySelector(".content-info-wrapper");
      if (!infoCol) {
        var titleNode = bar.querySelector(".title, yt-formatted-string.title");
        if (titleNode && titleNode.parentElement && titleNode.parentElement !== bar) {
          infoCol = titleNode.parentElement;
        }
      }
      if (!infoCol) return;

      var imgs = bar.querySelectorAll ? bar.querySelectorAll("img") : [];
      var thumbImg = null;
      for (var i = 0; i < imgs.length; i++) {
        var cand = imgs[i];
        if (!cand || (cand.hasAttribute && cand.hasAttribute("hidden"))) continue;
        if (infoCol.contains && infoCol.contains(cand)) continue;
        if (cand.closest && cand.closest(".left-controls-buttons, .right-controls-buttons, ytmusic-like-button-renderer, ytmusic-menu-renderer")) continue;
        thumbImg = cand;
        break;
      }

      var thumbRoot = null;
      var commonParent = null;
      if (thumbImg) {
        thumbRoot = thumbImg;
        while (thumbRoot.parentElement && thumbRoot.parentElement !== bar && !thumbRoot.parentElement.contains(infoCol)) {
          thumbRoot = thumbRoot.parentElement;
        }
        commonParent = (thumbRoot.parentElement && thumbRoot.parentElement.contains(infoCol))
          ? thumbRoot.parentElement
          : bar.querySelector(".middle-controls");
        if (commonParent === bar) commonParent = null;
      }

      // Idempotent guard: avoid stripping and re-adding attributes when layout targets haven't changed.
      var existingInfo = bar.querySelectorAll("[data-luma-mini-info]");
      var existingThumb = bar.querySelectorAll("[data-luma-mini-thumb]");
      var existingRow = bar.querySelectorAll("[data-luma-mini-row]");
      var alreadySynced = existingInfo.length === 1 && existingInfo[0] === infoCol &&
        ((!thumbRoot && existingThumb.length === 0) || (thumbRoot && existingThumb.length === 1 && existingThumb[0] === thumbRoot)) &&
        ((!commonParent && existingRow.length === 0) || (commonParent && existingRow.length === 1 && existingRow[0] === commonParent));
      if (alreadySynced) return;

      clearYtMusicMiniPlayerNormalization(bar);
      infoCol.setAttribute("data-luma-mini-info", "1");
      if (thumbRoot) thumbRoot.setAttribute("data-luma-mini-thumb", "1");
      if (commonParent) commonParent.setAttribute("data-luma-mini-row", "1");
    }

    function readYtMusicTrackSnapshot() {
      var bar = document.querySelector("ytmusic-player-bar");
      var video = findMainVideo();
      var title = "";
      var artist = "";
      var artworkUrl = "";
      if (bar) {
        var titleEl = bar.querySelector(".title, yt-formatted-string.title");
        var bylineEl = bar.querySelector(".byline, yt-formatted-string.byline");
        var imgEl = bar.querySelector("img.image, .thumbnail-image-wrapper img, img");
        if (titleEl && titleEl.textContent) title = String(titleEl.textContent).trim();
        if (bylineEl && bylineEl.textContent) artist = String(bylineEl.textContent).trim();
        if (imgEl && imgEl.src) artworkUrl = String(imgEl.src).trim();
      }
      if (navigator.mediaSession && navigator.mediaSession.metadata) {
        var md = navigator.mediaSession.metadata;
        if (!title && md.title) title = String(md.title).trim();
        if (!artist && md.artist) artist = String(md.artist).trim();
        if (!artworkUrl && md.artwork && md.artwork.length > 0) {
          var lastArt = md.artwork[md.artwork.length - 1];
          if (lastArt && lastArt.src) artworkUrl = String(lastArt.src).trim();
        }
      }
      var rawSrc = video ? String(video.currentSrc || video.src || "") : "";
      var isDrm = !!(video && (video.mediaKeys || (typeof video.encrypted === "boolean" && video.encrypted)));
      return {
        hasBar: !!bar && !bar.hasAttribute("hidden"),
        title: title,
        artist: artist,
        artworkUrl: artworkUrl,
        currentTime: video && Number.isFinite(video.currentTime) ? video.currentTime : -1,
        duration: video && Number.isFinite(video.duration) ? video.duration : -1,
        paused: video ? !!video.paused : true,
        directAudioUrl: rawSrc,
        isDrm: isDrm,
        isAdPlaying: !!(document.documentElement && document.documentElement.getAttribute("data-luma-ytm-ad") === "1")
      };
    }

    function emitYtMusicPlayerUiState(force) {
      if (!isMusicYoutubeHost()) return;
      var now = Date.now();
      if (!force && now - lastYtmUiEmitTs < 700) return;
      lastYtmUiEmitTs = now;
      try {
        var snap = readYtMusicTrackSnapshot();
        var root = document.documentElement;
        var isOpen = !!(root && root.getAttribute("data-luma-ytm-player-open") === "1");
        safeSend({
          type: "ytm_player_ui_state",
          pageUrl: window.location.href || "",
          isOpen: isOpen,
          hasBar: snap.hasBar,
          title: snap.title,
          artist: snap.artist,
          artworkUrl: snap.artworkUrl,
          currentTime: snap.currentTime,
          duration: snap.duration,
          paused: snap.paused,
          isDrm: snap.isDrm,
          isAdPlaying: snap.isAdPlaying
        });
      } catch (_) {}
    }

    function dispatchSaveOfflineRequest() {
      if (!isMusicYoutubeHost()) return;
      var snap = readYtMusicTrackSnapshot();
      safeSend({
        type: "ytm_save_offline_request",
        pageUrl: window.location.href || "",
        title: snap.title,
        artist: snap.artist,
        artworkUrl: snap.artworkUrl,
        durationMs: snap.duration > 0 ? Math.round(snap.duration * 1000) : -1,
        directAudioUrl: snap.directAudioUrl,
        isDrm: snap.isDrm
      });
    }

    function injectSaveOfflineButton() {
      if (!isMusicYoutubeHost()) return;
      try {
        var page = document.querySelector("ytmusic-player-page");
        if (!page) return;
        if (document.getElementById("luma-ytm-save-offline-btn")) return;
        var anchor = page.querySelector("ytmusic-av-toggle, #song-media-window, .main-panel");
        if (!anchor || !anchor.parentElement) return;
        var btn = document.createElement("button");
        btn.id = "luma-ytm-save-offline-btn";
        btn.type = "button";
        btn.setAttribute("aria-label", "Save for offline");
        btn.textContent = "Save for offline";
        btn.addEventListener("click", function (ev) {
          if (ev && ev.stopPropagation) ev.stopPropagation();
          dispatchSaveOfflineRequest();
        });
        if (anchor.nextSibling) {
          anchor.parentElement.insertBefore(btn, anchor.nextSibling);
        } else {
          anchor.parentElement.appendChild(btn);
        }
      } catch (_) {}
    }

    function isYtMusicPlayerPageOpen() {
      try {
        if (!document.querySelector) return false;
        var page = document.querySelector("ytmusic-player-page");
        if (page) {
          if (page.hasAttribute && page.hasAttribute("hidden")) return false;
          var uiState = page.getAttribute ? String(page.getAttribute("player-ui-state") || "").toUpperCase() : "";
          if (uiState === "MINIPLAYER" || uiState === "INACTIVE") return false;
          if (uiState === "PLAYER_PAGE_OPEN") return true;
          if (page.hasAttribute && page.hasAttribute("player-page-open_")) return true;
          return false;
        }
        return !!document.querySelector(
          "ytmusic-app-layout[player-page-open_], ytmusic-app[player-ui-state='PLAYER_PAGE_OPEN']"
        );
      } catch (_) {
        return false;
      }
    }

    function findYtMusicControl(selectors, requireUsable) {
      var bar = document.querySelector("ytmusic-player-bar");
      if (!bar || !bar.querySelectorAll) return null;
      var fallback = null;
      for (var i = 0; i < selectors.length; i++) {
        var nodes = bar.querySelectorAll(selectors[i]);
        for (var j = 0; j < nodes.length; j++) {
          var el = nodes[j];
          if (!el) continue;
          if (!requireUsable) return el;
          if (isYtMusicControlUsable(el)) {
            if (!el.hasAttribute || !el.hasAttribute("data-luma-dup-control")) {
              return el;
            }
            if (!fallback) fallback = el;
          }
        }
      }
      if (fallback && fallback.removeAttribute) {
        fallback.removeAttribute("data-luma-dup-control");
      }
      return fallback;
    }

    function syncYtMusicPlayerBarState(forceEmit) {
      if (!isMusicYoutubeHost()) return;
      try {
        var root = document.documentElement;
        if (!root) return;
        var pageOpen = isYtMusicPlayerPageOpen();
        var nextVal = pageOpen ? "1" : "0";
        var pageOpenChanged = nextVal !== lastYtmPageOpenVal;
        lastYtmPageOpenVal = nextVal;
        if (root.getAttribute("data-luma-ytm-player-open") !== nextVal) {
          root.setAttribute("data-luma-ytm-player-open", nextVal);
        }
        // Single owner: only collapse the web mini player bar when native confirms its Compose mini player is visible.
        var nativeMiniVal = (!pageOpen && nativeMiniPlayerActive) ? "1" : "0";
        if (root.getAttribute("data-luma-native-mini") !== nativeMiniVal) {
          root.setAttribute("data-luma-native-mini", nativeMiniVal);
        }
        var bars = document.querySelectorAll("ytmusic-player-bar");
        for (var b = 0; b < bars.length; b++) {
          var bar = bars[b];
          dedupeYtMusicPlayerBarControls(bar);
          if (!pageOpen && !nativeMiniPlayerActive) {
            normalizeYtMusicMiniPlayer(bar);
          } else {
            clearYtMusicMiniPlayerNormalization(bar);
          }
        }
        if (pageOpen) {
          injectSaveOfflineButton();
        }
        emitYtMusicPlayerUiState(!!(forceEmit || pageOpenChanged));
      } catch (_) {}
    }

    function scheduleYtMusicPlayerBarSync(forceEmit) {
      if (!isMusicYoutubeHost() || ytmBarSyncRafPending) return;
      var now = Date.now();
      if (!forceEmit && now - lastYtmBarSyncTs < 120) return;
      lastYtmBarSyncTs = now;
      ytmBarSyncRafPending = true;
      var run = function () {
        ytmBarSyncRafPending = false;
        syncYtMusicPlayerBarState(!!forceEmit);
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        run();
      }
    }

    function scheduleYtMusicPostClickSync() {
      if (!isMusicYoutubeHost()) return;
      var now = Date.now();
      ytmPostClickDeadlineTs = now + 900;
      ytmPostClickLastStepTs = now;
      scheduleYtMusicPlayerBarSync(true);
      if (ytmPostClickRafActive || typeof window.requestAnimationFrame !== "function") return;
      ytmPostClickRafActive = true;
      var tick = function () {
        var t = Date.now();
        if (t >= ytmPostClickDeadlineTs) {
          ytmPostClickRafActive = false;
          clearStuckYtMusicOverlays(false);
          syncYtMusicPlayerBarState(true);
          return;
        }
        if (t - ytmPostClickLastStepTs >= 250) {
          ytmPostClickLastStepTs = t;
          clearStuckYtMusicOverlays(false);
          syncYtMusicPlayerBarState(true);
        }
        window.requestAnimationFrame(tick);
      };
      window.requestAnimationFrame(tick);
    }

    function initListeners() {
      injectStyle();
      syncYtMusicPlayerBarState();
      clearStuckYtMusicOverlays();
      bindActiveVideoListeners();
      emitScrollMetrics(true);
      reportOverlayState();
    }

    if (document.documentElement) {
      injectStyle();
    }
    if (document.readyState === "loading") {
      window.addEventListener("DOMContentLoaded", initListeners, { once: true });
    } else {
      initListeners();
    }
    window.addEventListener("pageshow", initListeners, { passive: true });
    function isShortsPage() {
      try {
        var path = String(window.location.pathname || "");
        return /^\/shorts(\/|$)/i.test(path);
      } catch (_) {
        return false;
      }
    }

    function currentYoutubeVideoKey() {
      try {
        var u = new URL(window.location.href || "");
        var v = u.searchParams ? u.searchParams.get("v") : "";
        if (v) return "v:" + v;
        return String(u.pathname || "");
      } catch (_) {
        return String(window.location.href || "");
      }
    }

    function clearStaleVideoPosters(video, resetStarted) {
      if (isMusicYoutubeHost()) return;
      try {
        var players = doc.querySelectorAll(".html5-video-player, ytm-player");
        for (var i = 0; i < players.length; i++) {
          var p = players[i];
          if (!p) continue;
          if (resetStarted) {
            if (p.removeAttribute) p.removeAttribute("data-luma-video-started");
            var overlays = p.querySelectorAll
              ? p.querySelectorAll(".ytp-cued-thumbnail-overlay-image, .ytp-thumbnail-overlay-image, .player-poster")
              : [];
            for (var j = 0; j < overlays.length; j++) {
              var ov = overlays[j];
              if (ov && ov.style && ov.style.backgroundImage) {
                ov.style.backgroundImage = "none";
              }
            }
          }
        }
        var activeVideo = video || findMainVideo();
        if (activeVideo) {
          if (resetStarted || activeVideo.readyState >= 1 || (!activeVideo.paused && !activeVideo.ended)) {
            if (activeVideo.hasAttribute && activeVideo.hasAttribute("poster")) {
              activeVideo.removeAttribute("poster");
            }
          }
          if (!resetStarted && (activeVideo.readyState >= 2 || (!activeVideo.paused && !activeVideo.ended))) {
            var owner = activeVideo.closest ? activeVideo.closest(".html5-video-player, ytm-player") : null;
            if (owner && owner.setAttribute && owner.getAttribute("data-luma-video-started") !== "1") {
              owner.setAttribute("data-luma-video-started", "1");
            }
            var mPlayer = activeVideo.closest ? activeVideo.closest("ytm-player") : null;
            if (mPlayer && mPlayer.setAttribute && mPlayer.getAttribute("data-luma-video-started") !== "1") {
              mPlayer.setAttribute("data-luma-video-started", "1");
            }
            var staleImgs = owner && owner.querySelectorAll
              ? owner.querySelectorAll(".ytp-cued-thumbnail-overlay-image, .ytp-thumbnail-overlay-image, .player-poster")
              : [];
            for (var s = 0; s < staleImgs.length; s++) {
              var si = staleImgs[s];
              if (si && si.style && si.style.backgroundImage && si.style.backgroundImage !== "none") {
                si.style.backgroundImage = "none";
              }
            }
          }
        }
      } catch (_) {}
    }

    window.addEventListener("yt-navigate-finish", function () {
      var nextUrl = window.location.href || "";
      lastAdSeekedSrc = "";
      var nextKey = currentYoutubeVideoKey();
      if (nextKey !== lastYoutubeVideoKey) {
        lastYoutubeVideoKey = nextKey;
        clearStaleVideoPosters(null, true);
      } else {
        clearStaleVideoPosters(null, false);
      }
      if (isShortsPage() || isMusicYoutubeHost()) {
        resetCrossfade(isMusicYoutubeHost() ? "music_native_queue" : "shorts_page");
      } else if (crossfadeNavTriggeredForUrl && nextUrl.indexOf("watch") !== -1 && nextUrl !== crossfadeSourceUrl) {
        crossfadeFadeInActive = crossfadeEnabled && backgroundPlayEnabled;
        crossfadePhase = crossfadeFadeInActive ? "FADING_IN" : "IDLE";
        crossfadeNavTriggeredForUrl = "";
        postCrossfadeState(crossfadePhase, nextUrl, "");
      } else if (nextUrl !== crossfadeSourceUrl) {
        crossfadeNavTriggeredForUrl = "";
        resetCrossfade("navigation");
      }
      initListeners();
      if (isMusicYoutubeHost()) scheduleYtMusicPostClickSync();
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });
    window.addEventListener("scroll", scheduleScrollMetrics, { passive: true, capture: true });
    window.addEventListener("resize", function () {
      scheduleScrollMetrics();
      scheduleYtMusicPlayerBarSync();
    }, { passive: true });
    window.addEventListener("orientationchange", scheduleYtMusicPlayerBarSync, { passive: true });
    window.addEventListener("visibilitychange", function () {
      resetMediaDragState();
      scheduleYtMusicPlayerBarSync(false);
    }, { passive: true });
    window.addEventListener("transitionend", function (ev) {
      var t = ev && ev.target;
      var tag = t && t.tagName ? String(t.tagName).toUpperCase() : "";
      if (tag === "YTMUSIC-PLAYER-PAGE" || tag === "YTMUSIC-PLAYER-BAR" || tag === "YTMUSIC-APP-LAYOUT") {
        scheduleYtMusicPlayerBarSync(false);
      }
    }, { passive: true, capture: true });

    // Export getters into the page compartment via Gecko's exportFunction so YouTube's
    // bootstrap JS never throws Xray "Permission denied" when reading document.hidden
    // or document.visibilityState.
    var targetDoc = doc.wrappedJSObject || doc;
    var origHiddenDesc = null;
    var origStateDesc = null;
    try {
      origHiddenDesc = Object.getOwnPropertyDescriptor(Document.prototype, "hidden");
      origStateDesc = Object.getOwnPropertyDescriptor(Document.prototype, "visibilityState");
    } catch (_) {}

    function isActuallyHidden() {
      try {
        if (origHiddenDesc && origHiddenDesc.get) {
          return !!origHiddenDesc.get.call(doc);
        }
        return false;
      } catch (_) {
        return false;
      }
    }

    if (typeof exportFunction === "function") {
      try {
        var hiddenGetter = exportFunction(function () {
          if (backgroundPlayEnabled) return false;
          return isActuallyHidden();
        }, window);
        var stateGetter = exportFunction(function () {
          if (backgroundPlayEnabled) return "visible";
          try {
            return origStateDesc && origStateDesc.get ? String(origStateDesc.get.call(doc)) : "visible";
          } catch (_) {
            return "visible";
          }
        }, window);
        var focusFn = exportFunction(function () {
          if (backgroundPlayEnabled) return true;
          try {
            return typeof Document.prototype.hasFocus === "function"
              ? !!Document.prototype.hasFocus.call(doc)
              : true;
          } catch (_) {
            return true;
          }
        }, window);
        Object.defineProperty(targetDoc, "hidden", {
          configurable: true,
          get: hiddenGetter
        });
        Object.defineProperty(targetDoc, "visibilityState", {
          configurable: true,
          get: stateGetter
        });
        Object.defineProperty(targetDoc, "webkitHidden", {
          configurable: true,
          get: hiddenGetter
        });
        Object.defineProperty(targetDoc, "webkitVisibilityState", {
          configurable: true,
          get: stateGetter
        });
        Object.defineProperty(targetDoc, "hasFocus", {
          configurable: true,
          value: focusFn
        });
      } catch (_) {}
    }

    // Prevent YouTube from pausing audio/video when background play is enabled.
    function blockBgVisibilityEvent(e) {
      if (backgroundPlayEnabled && isActuallyHidden()) {
        e.stopImmediatePropagation();
      }
    }
    window.addEventListener("visibilitychange", blockBgVisibilityEvent, true);
    doc.addEventListener("visibilitychange", blockBgVisibilityEvent, true);
    window.addEventListener("webkitvisibilitychange", blockBgVisibilityEvent, true);
    doc.addEventListener("webkitvisibilitychange", blockBgVisibilityEvent, true);
    window.addEventListener("pagehide", blockBgVisibilityEvent, true);

    // Fullscreen overlay / settings menu detection & safe dismissal (never exits fullscreen).

    function isElementVisible(el) {
      if (!el) return false;
      try {
        if (el.hasAttribute("hidden") || el.getAttribute("aria-hidden") === "true") {
          return false;
        }
        var style = window.getComputedStyle(el);
        if (!style) return false;
        if (style.display === "none" || style.visibility === "hidden" || parseFloat(style.opacity || "1") <= 0.02) {
          return false;
        }
        var rect = el.getBoundingClientRect();
        return rect.width > 8 && rect.height > 8;
      } catch (_) {
        return false;
      }
    }

    function findOpenOverlay() {
      for (var i = 0; i < OVERLAY_SELECTORS.length; i++) {
        var list = doc.querySelectorAll(OVERLAY_SELECTORS[i]);
        for (var j = 0; j < list.length; j++) {
          if (isElementVisible(list[j])) return list[j];
        }
      }
      return null;
    }

    function isProtectedTopbarControl(el) {
      if (!el) return true;
      try {
        var tag = (el.tagName || "").toUpperCase();
        if (tag === "YTM-SEARCH-BOX" || tag === "YTM-HOME-LOGO") return true;
        var cls = (typeof el.className === "string" ? el.className : "") + " " + (el.id || "");
        var aria = el.getAttribute ? (el.getAttribute("aria-label") || "") : "";
        var txt = (el.textContent || "").trim();
        if (PROTECTED_TOPBAR_RE.test(aria) || PROTECTED_TOPBAR_RE.test(cls)) return true;
        if (txt.length > 0 && PROTECTED_TOPBAR_RE.test(txt) && !OPEN_APP_TEXT_RE.test(txt)) return true;
        if (el.querySelector && el.querySelector("input, img.yt-img-shadow, img.avatar, ytm-profile-icon")) return true;
      } catch (_) {}
      return false;
    }

    function hideOpenAppButtonsInTopbar() {
      if (!standaloneAppMode) return;
      try {
        var topbars = doc.querySelectorAll("ytm-mobile-topbar-renderer, ytmusic-nav-bar, ytmusic-mobile-topbar-renderer, header");
        for (var t = 0; t < topbars.length; t++) {
          var bar = topbars[t];
          var controls = bar.querySelectorAll("a, button, ytm-open-app-button, ytm-button-renderer, yt-button-view-model");
          for (var i = 0; i < controls.length; i++) {
            var el = controls[i];
            if (el.getAttribute && el.getAttribute("data-luma-open-app-hidden") === "1") continue;
            if (isProtectedTopbarControl(el)) continue;
            var tag = (el.tagName || "").toUpperCase();
            var href = el.getAttribute ? (el.getAttribute("href") || "").toLowerCase() : "";
            var aria = el.getAttribute ? (el.getAttribute("aria-label") || "").trim() : "";
            var txt = (el.textContent || "").replace(/\s+/g, " ").trim();
            var matchByTag = tag === "YTM-OPEN-APP-BUTTON";
            var matchByHref = href.indexOf("intent://") === 0 ||
              href.indexOf("applink") !== -1 ||
              href.indexOf("play.google.com/store/apps") !== -1;
            var matchByLabel = OPEN_APP_TEXT_RE.test(aria) || OPEN_APP_TEXT_RE.test(txt);
            if (matchByTag || matchByHref || matchByLabel) {
              el.setAttribute("data-luma-open-app-hidden", "1");
              el.style.setProperty("display", "none", "important");
              var wrap = el.closest ? el.closest("ytm-button-renderer, yt-button-view-model") : null;
              if (wrap && wrap !== el && !isProtectedTopbarControl(wrap)) {
                var wText = (wrap.textContent || "").replace(/\s+/g, " ").trim();
                if (!wText || OPEN_APP_TEXT_RE.test(wText)) {
                  wrap.setAttribute("data-luma-open-app-hidden", "1");
                  wrap.style.setProperty("display", "none", "important");
                }
              }
            }
          }
        }
      } catch (_) {}
    }

    function scheduleOpenAppSweep() {
      if (!standaloneAppMode || openAppSweepRafPending) return;
      openAppSweepRafPending = true;
      var run = function () {
        openAppSweepRafPending = false;
        hideOpenAppButtonsInTopbar();
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        run();
      }
    }

    function scheduleOverlayReport() {
      if (overlayReportRafPending) return;
      overlayReportRafPending = true;
      var run = function () {
        overlayReportRafPending = false;
        reportOverlayState();
      };
      if (typeof window.requestAnimationFrame === "function") {
        window.requestAnimationFrame(run);
      } else {
        run();
      }
    }

    function isFullscreenToggleClick(target) {
      if (!target) return false;
      var el = target.nodeType === 1 ? target : target.parentElement;
      if (!el || typeof el.closest !== "function") return false;
      var btn = el.closest(
        ".ytp-fullscreen-button, button.fullscreen-icon, [aria-label*='Exit full screen' i], [aria-label*='Exit fullscreen' i]"
      );
      if (btn) return true;
      if (doc.fullscreenElement || doc.webkitFullscreenElement) {
        var anyFsBtn = el.closest(
          "button[aria-label*='Full screen' i], button[aria-label*='Fullscreen' i], .player-control-fullscreen-button, .fullscreen-icon"
        );
        if (anyFsBtn) return true;
      }
      return false;
    }

    function isOverlayRelatedClick(target) {
      if (!target) return false;
      var el = target.nodeType === 1 ? target : target.parentElement;
      if (!el || typeof el.closest !== "function") return false;
      return !!el.closest(
        ".ytp-settings-button, .ytp-settings-menu, ytm-bottom-sheet-renderer, .ytm-menu-popup-renderer, tp-yt-paper-dialog, ytm-player-settings-dialog, button[aria-label*='More' i], button[aria-label*='Settings' i], button[aria-label*='Quality' i], button[aria-label*='Caption' i], button[aria-label*='Speed' i]"
      );
    }

    function reportOverlayState(forceOpen) {
      var open = typeof forceOpen === "boolean" ? forceOpen : !!findOpenOverlay();
      safeSend({
        type: "fullscreen_overlay_state",
        pageUrl: window.location.href || "",
        isOpen: open
      });
      return open;
    }

    function closeOpenOverlaySafely() {
      var overlay = findOpenOverlay();
      if (!overlay) {
        reportOverlayState(false);
        return false;
      }
      try {
        var closeBtn = overlay.querySelector(
          "button[aria-label*='Close' i], button[aria-label*='Dismiss' i], button[aria-label*='Back' i], .ytm-bottom-sheet-close-button, .icon-button"
        );
        if (closeBtn && typeof closeBtn.click === "function") {
          closeBtn.click();
        } else {
          // Click backdrop or dispatch Escape scoped strictly to the overlay, never fullscreen exit.
          var backdrop = doc.querySelector("tp-yt-iron-overlay-backdrop.opened, .ytm-bottom-sheet-backdrop, .ytm-dialog-backdrop");
          if (backdrop && typeof backdrop.click === "function") {
            backdrop.click();
          } else {
            var ev = new KeyboardEvent("keydown", { key: "Escape", code: "Escape", keyCode: 27, bubbles: true, cancelable: true });
            overlay.dispatchEvent(ev);
          }
        }
      } catch (_) {}
      reportOverlayState();
      return true;
    }

    function isAvToggleUnavailable(el) {
      if (!el) return true;
      try {
        if (el.disabled === true) return true;
        if (el.hasAttribute && (el.hasAttribute("disabled") || el.getAttribute("aria-disabled") === "true")) {
          return true;
        }
        var toggleHost = el.closest ? el.closest("ytmusic-av-toggle") : null;
        if (toggleHost && toggleHost.hasAttribute && (toggleHost.hasAttribute("disabled") || toggleHost.getAttribute("aria-disabled") === "true")) {
          return true;
        }
      } catch (_) {}
      return false;
    }

    function captureAvSwitchIntentIfApplicable(target) {
      if (!isMusicYoutubeHost() || !target) return;
      try {
        var el = target.nodeType === 1 ? target : target.parentElement;
        if (!el || typeof el.closest !== "function") return;
        var toggleBtn = el.closest("ytmusic-av-toggle .song-button, ytmusic-av-toggle .video-button, ytmusic-av-toggle tp-yt-paper-button, ytmusic-av-toggle button");
        if (toggleBtn) {
          if (isAvToggleUnavailable(toggleBtn)) return;
          var video = findMainVideo();
          var posSec = (video && Number.isFinite(video.currentTime)) ? video.currentTime : 0;
          var wasPlaying = video ? (!video.paused && !video.ended) : true;
          var srcKey = video ? String(video.currentSrc || video.src || "") : "";
          pendingAvSwitch = {
            savedPosSec: posSec,
            wasPlaying: wasPlaying,
            ts: Date.now(),
            srcKey: srcKey,
            sawLoadStart: false
          };
          safeSend({
            type: "ytm_av_switch",
            phase: "start",
            pageUrl: window.location.href || "",
            positionSec: posSec,
            wasPlaying: wasPlaying
          });
          return;
        }
        // Tapping another song in Related/Up next/playlist clears any pending Song/Video snapshot
        // so normal song changes never jump to the previous song's timestamp.
        if (el.closest("ytmusic-responsive-list-item-renderer, ytmusic-player-queue-item, a[href*='/watch']")) {
          pendingAvSwitch = null;
        }
      } catch (_) {}
    }

    function maybeRestoreAfterAvSwitch(video) {
      if (!pendingAvSwitch || !video || !isMusicYoutubeHost()) return;
      var snap = pendingAvSwitch;
      var ageMs = Date.now() - snap.ts;
      if (ageMs < 0 || ageMs > YTM_AV_SWITCH_WINDOW_MS) {
        pendingAvSwitch = null;
        return;
      }
      var curSrc = String(video.currentSrc || video.src || "");
      var sourceChanged = !snap.srcKey || (curSrc && curSrc !== snap.srcKey);
      if (!sourceChanged && !snap.sawLoadStart) return;
      if (video.readyState < 1) return;
      try {
        var newPos = Number.isFinite(video.currentTime) ? video.currentTime : 0;
        var shouldSeek = snap.savedPosSec > YTM_AV_SWITCH_MIN_SAVED_SEC && newPos < YTM_AV_SWITCH_RESET_THRESHOLD_SEC;
        if (shouldSeek) {
          var targetPos = snap.savedPosSec;
          if (Number.isFinite(video.duration) && video.duration > 1.0) {
            targetPos = Math.min(targetPos, Math.max(0, video.duration - 0.5));
          }
          video.currentTime = Math.max(0, targetPos);
        }
        if (snap.wasPlaying && video.paused) {
          var playPromise = video.play();
          if (playPromise && typeof playPromise.catch === "function") playPromise.catch(function () {});
        } else if (!snap.wasPlaying && !video.paused) {
          video.pause();
        }
        pendingAvSwitch = null;
        safeSend({
          type: "ytm_av_switch",
          phase: "complete",
          pageUrl: window.location.href || "",
          restored: shouldSeek
        });
      } catch (_) {
        pendingAvSwitch = null;
      }
    }

    doc.addEventListener("click", function (e) {
      var tgt = e && e.target;
      captureAvSwitchIntentIfApplicable(tgt);
      if (isMusicYoutubeHost() && tgt) {
        var clickEl = tgt.nodeType === 1 ? tgt : tgt.parentElement;
        if (clickEl && clickEl.closest && clickEl.closest(
          "ytmusic-player-bar, .toggle-player-page-button, ytmusic-player-page, " +
          "ytmusic-player-queue-item, ytmusic-responsive-list-item-renderer, " +
          "ytmusic-two-row-item-renderer, ytmusic-play-button-renderer, " +
          "ytmusic-av-toggle, ytmusic-pivot-bar-item-renderer, ytmusic-card-shelf-renderer, a[href*='watch']"
        )) {
          scheduleYtMusicPostClickSync();
        }
      }
      if (isFullscreenToggleClick(tgt)) {
        // Explicit user tap on YouTube's fullscreen button: clear stale overlay flag and signal exit intent.
        safeSend({
          type: "fullscreen_exit_intent",
          pageUrl: window.location.href || ""
        });
        reportOverlayState(false);
        return;
      }
      // Only track overlay state when clicking a settings/menu trigger or when inside fullscreen.
      if ((doc.fullscreenElement || doc.webkitFullscreenElement) && isOverlayRelatedClick(e.target)) {
        scheduleOverlayReport();
      } else if (!doc.fullscreenElement && !doc.webkitFullscreenElement) {
        reportOverlayState(false);
      }
    }, true);

    function emitVideoAspectIfAvailable() {
      try {
        var v = findMainVideo();
        if (!v || !v.videoWidth || !v.videoHeight) return;
        safeSend({
          type: "video_state",
          pageUrl: window.location.href || "",
          hasVideo: true,
          videoWidth: v.videoWidth,
          videoHeight: v.videoHeight,
          duration: Number.isFinite(v.duration) ? v.duration : -1,
          currentTime: Number.isFinite(v.currentTime) ? v.currentTime : 0,
          paused: !!v.paused,
          buffering: v.readyState < 3
        });
      } catch (_) {}
    }

    function handleYoutubeFullscreenChange() {
      if (!doc.fullscreenElement && !doc.webkitFullscreenElement) {
        reportOverlayState(false);
        clearStaleVideoPosters(findMainVideo(), false);
      } else {
        clearStaleVideoPosters(findMainVideo(), false);
        emitVideoAspectIfAvailable();
      }
    }
    doc.addEventListener("fullscreenchange", handleYoutubeFullscreenChange, { passive: true });
    doc.addEventListener("webkitfullscreenchange", handleYoutubeFullscreenChange, { passive: true });
    window.addEventListener("popstate", function () {
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });
    window.addEventListener("load", function () {
      if (standaloneAppMode) scheduleOpenAppSweep();
    }, { passive: true });

    // Event-driven video discovery & Spotify-style single-session crossfade.
    function findMainVideo() {
      var vids = doc.querySelectorAll("video");
      var best = null;
      var bestScore = -1;
      for (var i = 0; i < vids.length; i++) {
        var v = vids[i];
        var score = 0;
        if (!v.paused && !v.ended) score += 1000;
        if (v.readyState >= 2) score += 200;
        if (v.videoWidth > 0) score += 150;
        if (score > bestScore) {
          bestScore = score;
          best = v;
        }
      }
      return best;
    }

    function discoverNextVideo() {
      if (isShortsPage() || isMusicYoutubeHost()) return null;
      var currentUrl = window.location.href || "";
      var selectors = [
        "a.ytp-next-button[href*='/watch']",
        "ytm-autonav-bar a[href*='/watch']",
        "ytm-watch-next-secondary-results-renderer ytm-compact-video-renderer a[href*='/watch']",
        "ytm-compact-video-renderer a.compact-media-item-image[href*='/watch']",
        "ytd-compact-video-renderer a#thumbnail[href*='/watch']",
        "a.media-item-thumbnail-container[href*='/watch']",
        "a[href*='/watch?v=']"
      ];
      for (var i = 0; i < selectors.length; i++) {
        var el = doc.querySelector(selectors[i]);
        if (!el || !el.href) continue;
        var candidate = String(el.href);
        if (candidate === currentUrl) continue;
        if (candidate.indexOf("/watch") === -1) continue;
        var title = "";
        var titleNode = el.closest("ytm-compact-video-renderer, ytd-compact-video-renderer, ytm-video-with-context-renderer");
        if (titleNode) {
          var h = titleNode.querySelector("h3, h4, #video-title, .media-item-headline");
          if (h && h.textContent) title = h.textContent.trim();
        }
        if (!title && el.getAttribute("aria-label")) {
          title = el.getAttribute("aria-label").trim();
        }
        return { url: candidate, title: title.slice(0, 120) };
      }
      return null;
    }

    function prefetchUrl(url) {
      if (!url || crossfadePrefetchedUrl === url) return;
      crossfadePrefetchedUrl = url;
      try {
        var head = doc.head || doc.documentElement;
        if (!head) return;
        var existing = doc.getElementById("luma-next-prefetch");
        if (existing) existing.parentNode.removeChild(existing);
        var link = doc.createElement("link");
        link.id = "luma-next-prefetch";
        link.rel = "prefetch";
        link.as = "document";
        link.href = url;
        head.appendChild(link);
      } catch (_) {}
    }

    function postCrossfadeState(phase, nextUrl, nextTitle) {
      var now = Date.now();
      if (phase === "FADING_OUT" || phase === "FADING_IN") {
        if (now - lastCrossfadePostTs < 450) return;
      }
      lastCrossfadePostTs = now;
      safeSend({
        type: "crossfade_state",
        phase: phase,
        pageUrl: window.location.href || "",
        nextUrl: nextUrl || "",
        nextTitle: nextTitle || ""
      });
    }

    function restoreVolume(video) {
      if (!video || isDucked) return;
      try {
        var currentVol = (typeof video.volume === "number" && Number.isFinite(video.volume)) ? video.volume : 1;
        if (Math.abs(currentVol - 1) > 0.005) {
          video.volume = 1;
        }
      } catch (_) {}
    }

    function resetCrossfade(reason) {
      var v = findMainVideo();
      restoreVolume(v);
      crossfadeFadeInActive = false;
      crossfadeTargetUrl = "";
      crossfadeTargetTitle = "";
      if (crossfadePhase !== "IDLE") {
        crossfadePhase = "IDLE";
        postCrossfadeState("CANCELLED", "", reason || "reset");
      }
    }

    function fadeOutGain(progress) {
      var p = Math.max(0, Math.min(1, progress));
      return Math.cos(p * (Math.PI / 2));
    }

    function fadeInGain(progress) {
      var p = Math.max(0, Math.min(1, progress));
      return Math.sin(p * (Math.PI / 2));
    }

    function isYtMusicRepeatOneActive() {
      try {
        var bar = doc.querySelector("ytmusic-player-bar");
        if (bar && bar.getAttribute && bar.getAttribute("repeat-mode_") === "ONE") return true;
        var repeatBtn = doc.querySelector("ytmusic-player-bar .repeat, ytmusic-player-bar button[aria-label*='repeat one' i]");
        if (repeatBtn && repeatBtn.getAttribute) {
          var lbl = String(repeatBtn.getAttribute("aria-label") || "").toLowerCase();
          if (lbl.indexOf("repeat one") !== -1 && lbl.indexOf("enable") === -1) return true;
        }
      } catch (_) {}
      return false;
    }

    function findYtMusicNextButton() {
      try {
        return findYtMusicControl([
          ".next-button",
          "tp-yt-paper-icon-button.next-button",
          "button[aria-label*='Next' i]"
        ], true);
      } catch (_) {
        return null;
      }
    }

    function prewarmYtMusicNextTrack() {
      try {
        var activeItem = doc.querySelector("ytmusic-player-queue-item[selected], ytmusic-player-queue-item[play-button-state='playing']");
        var nextItem = activeItem && activeItem.nextElementSibling ? activeItem.nextElementSibling : null;
        if (!nextItem) return;
        var link = nextItem.querySelector ? nextItem.querySelector("a[href*='/watch']") : null;
        if (link && link.href && crossfadePrefetchedUrl !== String(link.href)) {
          crossfadePrefetchedUrl = String(link.href);
          var head = doc.head || doc.documentElement;
          if (!head) return;
          var preconnectHosts = [
            { id: "luma-ytm-preconnect", href: "https://music.youtube.com" },
            { id: "luma-ytimg-preconnect", href: "https://i.ytimg.com" },
            { id: "luma-lh3-preconnect", href: "https://lh3.googleusercontent.com" }
          ];
          for (var p = 0; p < preconnectHosts.length; p++) {
            var entry = preconnectHosts[p];
            if (!doc.getElementById(entry.id)) {
              var pc = doc.createElement("link");
              pc.id = entry.id;
              pc.rel = "preconnect";
              pc.href = entry.href;
              pc.crossOrigin = "anonymous";
              head.appendChild(pc);
            }
          }
        }
      } catch (_) {}
    }

    function handleMusicCrossfadeTick(video) {
      if (!video || video.seeking) return;
      if (isProvableAdPlaying(video)) {
        return;
      }
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("disabled");
        return;
      }
      var duration = Number(video.duration);
      var currentTime = Number(video.currentTime);
      if (!Number.isFinite(duration) || duration < 20 || !Number.isFinite(currentTime)) {
        restoreVolume(video);
        return;
      }
      var lead = Math.max(1, Math.min(12, Number(crossfadeSeconds) || 4));
      var curSrc = String(video.currentSrc || video.src || "") + "|" + String(Math.round(duration));

      if (crossfadeNavTriggeredForUrl && curSrc !== crossfadeNavTriggeredForUrl && currentTime < lead + 2) {
        crossfadeFadeInActive = true;
        crossfadeNavTriggeredForUrl = "";
      }

      if (crossfadeFadeInActive) {
        var inProg = Math.max(0, Math.min(1, currentTime / lead));
        try {
          if (!isDucked) video.volume = inProg >= 1 ? 1 : fadeInGain(inProg);
        } catch (_) {}
        if (inProg >= 1) {
          crossfadeFadeInActive = false;
          crossfadePhase = "IDLE";
          restoreVolume(video);
          postCrossfadeState("IDLE", "", "");
        }
        return;
      }

      if (video.paused || video.ended) return;
      if (isYtMusicRepeatOneActive()) {
        restoreVolume(video);
        return;
      }

      var remaining = Math.max(0, duration - currentTime);
      if (remaining > lead + 10) {
        restoreVolume(video);
        return;
      }

      if (remaining <= lead + 10 && remaining > lead) {
        prewarmYtMusicNextTrack();
        restoreVolume(video);
        return;
      }

      if (remaining <= lead && remaining > 0.35) {
        // Keep volume restored on music.youtube.com so native gapless playback never gets stuck muted.
        restoreVolume(video);
        return;
      }

      // Do NOT early-click nextBtn or force video.volume = 0 on music.youtube.com:
      // racing with YouTube Music's own queue advance caused double track skips and muted stalls.
      restoreVolume(video);
    }

    function handleCrossfadeTick(video) {
      if (!video) return;
      if (isShortsPage()) {
        restoreVolume(video);
        return;
      }
      if (isMusicYoutubeHost()) {
        handleMusicCrossfadeTick(video);
        return;
      }
      if (video.seeking) {
        return;
      }
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("disabled");
        return;
      }
      if (crossfadeSourceUrl && window.location.href !== crossfadeSourceUrl && crossfadeNavTriggeredForUrl) {
        crossfadeNavTriggeredForUrl = "";
      }
      var duration = Number(video.duration);
      var currentTime = Number(video.currentTime);
      if (!Number.isFinite(duration) || duration < 15 || !Number.isFinite(currentTime)) {
        restoreVolume(video);
        return;
      }
      var lead = Math.max(1, Math.min(12, Number(crossfadeSeconds) || 5));

      if (crossfadeFadeInActive) {
        var inProg = Math.max(0, Math.min(1, currentTime / lead));
        try {
          video.volume = inProg >= 1 ? 1 : fadeInGain(inProg);
        } catch (_) {}
        if (inProg >= 1) {
          crossfadeFadeInActive = false;
          crossfadePhase = "IDLE";
          postCrossfadeState("IDLE", "", "");
        }
        return;
      }

      if (video.paused || video.ended) return;

      var remaining = Math.max(0, duration - currentTime);
      if (remaining > lead + 10) {
        restoreVolume(video);
        return;
      }

      var next = discoverNextVideo();
      if (!next || !next.url) {
        restoreVolume(video);
        return;
      }
      crossfadeSourceUrl = window.location.href || "";
      crossfadeTargetUrl = next.url;
      crossfadeTargetTitle = next.title || "";

      if (remaining <= lead + 10 && remaining > lead) {
        prefetchUrl(next.url);
        if (crossfadePhase !== "PRELOADING") {
          crossfadePhase = "PRELOADING";
          postCrossfadeState("PRELOADING", next.url, next.title);
        }
        restoreVolume(video);
        return;
      }

      if (remaining <= lead && remaining > 0.35) {
        var outProg = Math.max(0, Math.min(1, 1 - (remaining / lead)));
        try {
          video.volume = fadeOutGain(outProg);
        } catch (_) {}
        if (crossfadePhase !== "FADING_OUT") {
          crossfadePhase = "FADING_OUT";
          postCrossfadeState("FADING_OUT", next.url, next.title);
        }
        return;
      }

      if (remaining <= 0.35 && crossfadeNavTriggeredForUrl !== next.url) {
        crossfadeNavTriggeredForUrl = next.url;
        crossfadePhase = "HANDOFF";
        postCrossfadeState("HANDOFF", next.url, next.title);
        try {
          video.volume = 0;
          window.location.assign(next.url);
        } catch (_) {
          restoreVolume(video);
          resetCrossfade("handoff_error");
        }
      }
    }

    // Event-driven in-player and Shorts ad skipper (no polling loops or observers).

    function hasActiveAdUiMarker(playerEl) {
      if (!playerEl || !playerEl.querySelectorAll) return false;
      try {
        var nodes = playerEl.querySelectorAll(YTM_AD_UI_MARKER_SEL);
        for (var i = 0; i < nodes.length; i++) {
          var n = nodes[i];
          if (n.hasAttribute && n.hasAttribute("hidden")) continue;
          if (n.getAttribute && n.getAttribute("aria-hidden") === "true") continue;
          return true;
        }
      } catch (_) {}
      return false;
    }

    function isProvableAdPlaying(video) {
      if (!video || !video.closest) return false;
      try {
        var reel = video.closest("ytm-reel-video-renderer, ytd-reel-video-renderer");
        if (reel) {
          var isAdAttr = reel.getAttribute("is-ad");
          if (isAdAttr === "false") return false;
          if (reel.hasAttribute("is-ad")) return true;
          var badges = reel.querySelectorAll("ytm-ad-badge-view-model, ad-badge-view-model, ytm-promoted-sparkles-web-renderer");
          for (var i = 0; i < badges.length; i++) {
            if (isElementVisible(badges[i])) return true;
          }
          return false;
        }
        var adPlayer = video.closest(".html5-video-player.ad-showing, .html5-video-player.ad-interrupting, .ad-showing, .ad-interrupting");
        if (adPlayer) {
          var dur = video.duration;
          if (isMusicYoutubeHost()) {
            // Strict mid-song ad guard on YouTube Music: never flag short songs (<= 180s) over a stale .ad-showing class.
            if (Number.isFinite(dur) && dur > YTM_MAX_AD_DURATION_SEC) {
              return false;
            }
            var isInterrupting = !!(adPlayer.classList && adPlayer.classList.contains("ad-interrupting"));
            return isInterrupting || hasActiveAdUiMarker(adPlayer);
          }
          // Guard against stale .ad-showing class lingering after YouTube swaps back to a long main video/song.
          if (Number.isFinite(dur) && dur > MAX_SKIPPABLE_AD_DURATION_SEC) {
            return false;
          }
          return true;
        }
      } catch (_) {}
      return false;
    }

    function restoreAdSavedState(video) {
      try {
        if (doc.documentElement && doc.documentElement.hasAttribute("data-luma-ytm-ad")) {
          doc.documentElement.removeAttribute("data-luma-ytm-ad");
        }
      } catch (_) {}
      lastAdSkipClickTs = 0;
      lastAdSkipBtnRef = null;
      if (ytmAdSessionActive && isMusicYoutubeHost()) {
        ytmAdSessionActive = false;
        safeSend({ type: "ytm_ad_state", phase: "end", pageUrl: window.location.href || "" });
        clearStuckYtMusicOverlays(false);
      }
      if (!video) return;
      if (!adSavedMediaState.has(video)) {
        // Recover swapped <video> elements that inherited a stuck ad playbackRate (>= 8).
        try {
          if (typeof video.playbackRate === "number" && video.playbackRate >= 8) {
            video.playbackRate = 1;
            video.muted = false;
          }
        } catch (_) {}
        return;
      }
      var saved = adSavedMediaState.get(video);
      adSavedMediaState.delete(video);
      try {
        video.muted = saved.muted;
        var currentRate = (typeof video.playbackRate === "number" && Number.isFinite(video.playbackRate)) ? video.playbackRate : 1;
        var targetRate = (Number.isFinite(saved.playbackRate) && saved.playbackRate > 0 && saved.playbackRate < 8) ? saved.playbackRate : 1;
        if (Math.abs(currentRate - targetRate) > 0.01) {
          video.playbackRate = targetRate;
        }
      } catch (_) {}
    }

    function handlePotentialAdVideo(video) {
      if (!video || video.tagName !== "VIDEO") return;
      if (!isProvableAdPlaying(video)) {
        restoreAdSavedState(video);
        return;
      }
      try {
        var onYtMusic = isMusicYoutubeHost();
        if (onYtMusic) {
          if (doc.documentElement && doc.documentElement.getAttribute("data-luma-ytm-ad") !== "1") {
            doc.documentElement.setAttribute("data-luma-ytm-ad", "1");
          }
          if (!ytmAdSessionActive) {
            ytmAdSessionActive = true;
            safeSend({ type: "ytm_ad_state", phase: "start", pageUrl: window.location.href || "" });
          }
        }
        var playerRoot = video.closest(".html5-video-player, ytm-reel-video-renderer, ytd-reel-video-renderer");
        var skipSel = onYtMusic ? YTM_SKIP_BUTTON_SEL : SKIP_BUTTON_SEL;
        var skipBtn = (playerRoot && playerRoot.querySelector) ? playerRoot.querySelector(skipSel) : (!onYtMusic ? doc.querySelector(skipSel) : null);
        if (skipBtn && typeof skipBtn.click === "function" && isYtMusicControlUsable(skipBtn)) {
          var nowSkip = Date.now();
          if (skipBtn !== lastAdSkipBtnRef || nowSkip - lastAdSkipClickTs > 600) {
            lastAdSkipBtnRef = skipBtn;
            lastAdSkipClickTs = nowSkip;
            skipBtn.click();
          }
        }
        if (!adSavedMediaState.has(video)) {
          var safeRate = (Number.isFinite(video.playbackRate) && video.playbackRate > 0 && video.playbackRate < 8)
            ? video.playbackRate
            : 1;
          adSavedMediaState.set(video, {
            muted: !!video.muted,
            playbackRate: safeRate
          });
        }
        video.muted = true;
        if (video.playbackRate < 8) {
          video.playbackRate = 16;
        }
        var srcKey = String(video.currentSrc || video.src || "") + "|" + String(Math.round((Number(video.duration) || 0) * 10));
        // On music.youtube.com, NEVER seek video.currentTime or advance queue during mid-song ads.
        if (!onYtMusic &&
            !video.seeking &&
            video.readyState >= 2 &&
            lastAdSeekedSrc !== srcKey &&
            Number.isFinite(video.duration) &&
            video.duration > 0.3 &&
            video.duration <= MAX_SKIPPABLE_AD_DURATION_SEC &&
            video.currentTime < video.duration - 0.15) {
          lastAdSeekedSrc = srcKey;
          video.currentTime = Math.max(0, video.duration - 0.05);
        }
      } catch (_) {}
    }

    var lastBgEndedKey = "";
    var lastBgEndedAtMs = 0;

    function handleBackgroundMediaEnded(mediaEl) {
      if (!mediaEl || !backgroundPlayEnabled) return;
      if (isProvableAdPlaying(mediaEl) || isShortsPage()) return;
      if (isMusicYoutubeHost() && isYtMusicRepeatOneActive()) return;
      var srcKey = "";
      try { srcKey = String(mediaEl.currentSrc || mediaEl.src || "").slice(0, 180); } catch (_) {}
      var pageUrl = window.location.href || "";
      var dedupeKey = pageUrl + "|" + srcKey;
      var now = Date.now();
      if (dedupeKey === lastBgEndedKey && (now - lastBgEndedAtMs) < 1500) return;
      lastBgEndedKey = dedupeKey;
      lastBgEndedAtMs = now;

      var hiddenNow = isActuallyHidden();
      var nextObj = isMusicYoutubeHost() ? null : discoverNextVideo();
      var nextUrl = (nextObj && nextObj.url) ? nextObj.url : (crossfadeTargetUrl || "");
      var nextTitle = (nextObj && nextObj.title) ? nextObj.title : (crossfadeTargetTitle || "");

      safeSend({
        type: "bg_media_ended",
        pageUrl: pageUrl,
        isMusic: isMusicYoutubeHost(),
        isHidden: hiddenNow,
        nextUrl: nextUrl,
        srcKey: srcKey
      });

      if (!isMusicYoutubeHost() && (hiddenNow || crossfadeEnabled) && nextUrl && crossfadeNavTriggeredForUrl !== nextUrl) {
        crossfadeNavTriggeredForUrl = nextUrl;
        postCrossfadeState("HANDOFF", nextUrl, nextTitle);
        try {
          window.location.assign(nextUrl);
        } catch (_) {
          restoreVolume(mediaEl);
          resetCrossfade("bg_ended_error");
        }
      }
    }

    function triggerBgAdvanceNext() {
      if (!backgroundPlayEnabled || isShortsPage()) return false;
      if (isMusicYoutubeHost()) {
        if (isYtMusicRepeatOneActive()) return false;
        var nextMusicBtn = findYtMusicNextButton();
        if (nextMusicBtn && typeof nextMusicBtn.click === "function") {
          nextMusicBtn.click();
          scheduleYtMusicPostClickSync();
          return true;
        }
        return false;
      }
      var nextBtnYt = doc.querySelector("a.ytp-next-button[href*='/watch'], ytm-autonav-bar a[href*='/watch'], a.autonav-endscreen-link-container[href*='/watch']");
      if (nextBtnYt && typeof nextBtnYt.click === "function") {
        nextBtnYt.click();
        return true;
      }
      var discovered = discoverNextVideo();
      var targetUrl = (discovered && discovered.url) ? discovered.url : crossfadeTargetUrl;
      if (targetUrl && crossfadeNavTriggeredForUrl !== targetUrl) {
        crossfadeNavTriggeredForUrl = targetUrl;
        postCrossfadeState("HANDOFF", targetUrl, (discovered && discovered.title) ? discovered.title : crossfadeTargetTitle);
        try {
          window.location.assign(targetUrl);
          return true;
        } catch (_) {}
      }
      return false;
    }

    function onCaptureMediaEvent(e) {
      var target = e && e.target;
      if (!target) return;
      if (e.type === "ended" && (target.tagName === "VIDEO" || target.tagName === "AUDIO")) {
        restoreAdSavedState(target);
        restoreVolume(target);
        clearStuckYtMusicOverlays(false);
        handleBackgroundMediaEnded(target);
        return;
      }
      if (target.tagName !== "VIDEO") return;
      if (e.type === "loadstart" || e.type === "emptied") {
        lastAdSeekedSrc = "";
        lastBgEndedKey = "";
        if (pendingAvSwitch) {
          pendingAvSwitch.sawLoadStart = true;
        }
        clearStaleVideoPosters(target, true);
        restoreAdSavedState(target);
        if (!crossfadeFadeInActive) {
          restoreVolume(target);
        }
        clearStuckYtMusicOverlays(false);
        scheduleYtMusicPlayerBarSync(true);
        return;
      }
      if (target !== boundVideoEl) {
        bindActiveVideoListeners();
      }
      if (e.type === "timeupdate") {
        var now = Date.now();
        if (now - lastAdCheckTs < 250) return;
        lastAdCheckTs = now;
        if (isMusicYoutubeHost()) emitYtMusicPlayerUiState(false);
        if (!isShortsPage() && !ytmAdSessionActive && !adSavedMediaState.has(target)) {
          var player = doc.querySelector(".ad-showing, .ad-interrupting");
          if (!player) return;
        }
      }
      if (e.type === "play" || e.type === "playing") {
        lastBgEndedKey = "";
      }
      if (e.type === "play" || e.type === "loadedmetadata" || e.type === "canplay" || e.type === "playing") {
        clearStaleVideoPosters(target, false);
        maybeRestoreAfterAvSwitch(target);
        clearStuckYtMusicOverlays(false);
        var forceUi = (e.type === "play" || e.type === "playing" || e.type === "loadedmetadata");
        scheduleYtMusicPlayerBarSync(forceUi);
      }
      handlePotentialAdVideo(target);
    }
    doc.addEventListener("loadstart", onCaptureMediaEvent, true);
    doc.addEventListener("emptied", onCaptureMediaEvent, true);
    doc.addEventListener("play", onCaptureMediaEvent, true);
    doc.addEventListener("playing", onCaptureMediaEvent, true);
    doc.addEventListener("loadedmetadata", onCaptureMediaEvent, true);
    doc.addEventListener("canplay", onCaptureMediaEvent, true);
    doc.addEventListener("durationchange", onCaptureMediaEvent, true);
    doc.addEventListener("timeupdate", onCaptureMediaEvent, true);
    doc.addEventListener("ended", onCaptureMediaEvent, true);

    function detachBoundVideoListeners() {
      if (!boundVideoEl || !boundVideoHandlers) return;
      try {
        boundVideoEl.removeEventListener("timeupdate", boundVideoHandlers.timeupdate);
        boundVideoEl.removeEventListener("pause", boundVideoHandlers.pause);
        boundVideoEl.removeEventListener("seeked", boundVideoHandlers.seeked);
        boundVideoEl.removeEventListener("playing", boundVideoHandlers.playing);
        boundVideoEl.removeEventListener("ended", boundVideoHandlers.ended);
        boundVideoEl.removeEventListener("error", boundVideoHandlers.error);
      } catch (_) {}
      boundVideoHandlers = null;
      boundVideoEl = null;
    }

    function bindActiveVideoListeners() {
      var video = findMainVideo();
      if (!video || video === boundVideoEl) return;
      detachBoundVideoListeners();
      boundVideoEl = video;
      handlePotentialAdVideo(video);
      var handlers = {
        timeupdate: function () {
          handleCrossfadeTick(video);
          if (isMusicYoutubeHost()) emitYtMusicPlayerUiState(false);
        },
        pause: function () {
          if (!video.ended && crossfadePhase === "FADING_OUT") {
            resetCrossfade("paused");
          }
          if (isMusicYoutubeHost()) emitYtMusicPlayerUiState(true);
        },
        seeked: function () {
          if (crossfadePhase === "FADING_OUT" || crossfadePhase === "FADING_IN") {
            resetCrossfade("seeked");
          }
          restoreVolume(video);
          clearStuckYtMusicOverlays();
        },
        playing: function () {
          if (!isProvableAdPlaying(video)) {
            restoreAdSavedState(video);
          }
          if (!crossfadeFadeInActive && crossfadePhase !== "FADING_OUT") {
            restoreVolume(video);
          }
          clearStuckYtMusicOverlays();
        },
        ended: function () {
          restoreAdSavedState(video);
          clearStuckYtMusicOverlays();
          if (isShortsPage() || isMusicYoutubeHost()) {
            restoreVolume(video);
            return;
          }
          if (backgroundPlayEnabled && crossfadeEnabled && crossfadeTargetUrl && crossfadeNavTriggeredForUrl !== crossfadeTargetUrl) {
            crossfadeNavTriggeredForUrl = crossfadeTargetUrl;
            postCrossfadeState("HANDOFF", crossfadeTargetUrl, crossfadeTargetTitle);
            try {
              window.location.assign(crossfadeTargetUrl);
            } catch (_) {
              restoreVolume(video);
              resetCrossfade("ended_error");
            }
          } else {
            restoreVolume(video);
          }
        },
        error: function () {
          restoreAdSavedState(video);
          restoreVolume(video);
          resetCrossfade("media_error");
          clearStuckYtMusicOverlays();
        }
      };
      boundVideoHandlers = handlers;
      video.addEventListener("timeupdate", handlers.timeupdate, { passive: true });
      video.addEventListener("pause", handlers.pause, { passive: true });
      video.addEventListener("seeked", handlers.seeked, { passive: true });
      video.addEventListener("playing", handlers.playing, { passive: true });
      video.addEventListener("ended", handlers.ended, { passive: true });
      video.addEventListener("error", handlers.error, { passive: true });
    }

    function sendProbe(video) {
      safeSend({
        type: "video_probe_result",
        pageUrl: window.location.href || "",
        hasVideo: !!video,
        videoWidth: video ? (Number(video.videoWidth) || 0) : 0,
        readyState: video ? (Number(video.readyState) || 0) : 0,
        hasError: !!(video && video.error),
        currentTime: video && Number.isFinite(video.currentTime) ? video.currentTime : 0,
        paused: video ? !!video.paused : true
      });
    }

    function applyMediaConfig(cfg) {
      if (!cfg) return;
      if (typeof cfg.backgroundPlayEnabled === "boolean") {
        backgroundPlayEnabled = cfg.backgroundPlayEnabled;
      }
      if (typeof cfg.crossfadeEnabled === "boolean") {
        crossfadeEnabled = cfg.crossfadeEnabled;
      }
      if (typeof cfg.crossfadeSeconds === "number" && Number.isFinite(cfg.crossfadeSeconds)) {
        crossfadeSeconds = Math.max(1, Math.min(12, Math.round(cfg.crossfadeSeconds)));
      }
      if (!backgroundPlayEnabled || !crossfadeEnabled) {
        resetCrossfade("settings_disabled");
      }
      if (cfg && typeof cfg.standaloneAppMode === "boolean") {
        applyStandaloneFlag(cfg.standaloneAppMode);
      }
      if (cfg && typeof cfg.ytmNativeMiniActive === "boolean") {
        nativeMiniPlayerActive = cfg.ytmNativeMiniActive;
        syncYtMusicPlayerBarState(true);
      }
    }

    if (detectDisplayModeStandalone()) {
      applyStandaloneFlag(true);
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.sendMessage) {
      try {
        browser.runtime.sendMessage({
          type: "get_media_config",
          pageUrl: window.location.href || ""
        }).then(function (resp) {
          applyMediaConfig(resp);
        }).catch(function () {});
      } catch (_) {}
    }

    if (typeof browser !== "undefined" && browser.runtime && browser.runtime.onMessage) {
      browser.runtime.onMessage.addListener(function (msg) {
        try {
          if (!msg) return;
          if (msg.action === "apply_media_config") {
            applyMediaConfig(msg);
            return;
          }
          if (msg.action === "apply_standalone_mode") {
            applyStandaloneFlag(!!msg.active);
            return;
          }
          if (msg.action === "apply_ytm_native_mini") {
            nativeMiniPlayerActive = !!msg.active;
            syncYtMusicPlayerBarState(false);
            return;
          }
          if (msg.action === "close_player_overlay") {
            closeOpenOverlaySafely();
            return;
          }
          if (msg.action === "cancel_crossfade") {
            resetCrossfade(msg.reason || "manual_cancel");
            return;
          }
          if (msg.action !== "video_command") return;
          if (isMusicYoutubeHost()) {
            clearStuckYtMusicOverlays(false);
          }
          var sendAck = function (cmd, handled) {
            var vAck = findMainVideo();
            safeSend({
              type: "video_command_ack",
              command: cmd || "",
              handled: !!handled,
              pageUrl: window.location.href || "",
              currentTime: vAck && Number.isFinite(vAck.currentTime) ? vAck.currentTime : -1
            });
          };
          if (msg.command === "ytm_open_player") {
            var openHandled = false;
            try {
              var rootOpen = document.documentElement;
              // Clear stuck backdrops/inert locks first and temporarily reveal collapsed bar so Polymer accepts clicks.
              clearStuckYtMusicOverlays(false);
              if (!isYtMusicPlayerPageOpen()) {
                var prevMiniAttr = rootOpen ? rootOpen.getAttribute("data-luma-native-mini") : null;
                if (rootOpen && prevMiniAttr === "1") {
                  rootOpen.setAttribute("data-luma-native-mini", "0");
                }
                var triggerComposedClick = function (el) {
                  if (!el) return false;
                  try {
                    if (typeof el.click === "function") el.click();
                    if (!isYtMusicPlayerPageOpen() && typeof MouseEvent === "function" && typeof el.dispatchEvent === "function") {
                      el.dispatchEvent(new MouseEvent("click", { bubbles: true, cancelable: true, composed: true }));
                    }
                    return true;
                  } catch (_) {
                    return false;
                  }
                };
                var barEl = document.querySelector("ytmusic-player-bar");
                var toggleTargets = [
                  findYtMusicControl([".toggle-player-page-button"], false),
                  findYtMusicControl([".middle-controls .content-info-wrapper"], false),
                  findYtMusicControl([".thumbnail-image-wrapper"], false),
                  findYtMusicControl([".middle-controls"], false),
                  barEl
                ];
                for (var ti = 0; ti < toggleTargets.length; ti++) {
                  var tgtOpen = toggleTargets[ti];
                  if (!tgtOpen) continue;
                  if (triggerComposedClick(tgtOpen)) {
                    openHandled = true;
                  }
                  if (isYtMusicPlayerPageOpen()) break;
                }
                if (!isYtMusicPlayerPageOpen()) {
                  var pageEl = document.querySelector("ytmusic-player-page");
                  var layoutEl = document.querySelector("ytmusic-app-layout");
                  var appEl = document.querySelector("ytmusic-app");
                  var rawBar = barEl && barEl.wrappedJSObject ? barEl.wrappedJSObject : barEl;
                  if (rawBar && typeof rawBar.togglePlayerPage === "function") {
                    try { rawBar.togglePlayerPage(); openHandled = true; } catch (_) {}
                  }
                  if (!isYtMusicPlayerPageOpen() && pageEl) {
                    var rawPage = pageEl.wrappedJSObject ? pageEl.wrappedJSObject : pageEl;
                    try {
                      if (typeof rawPage.open === "function") {
                        rawPage.open();
                        openHandled = true;
                      } else if (typeof rawPage.onTogglePlayerPage_ === "function") {
                        rawPage.onTogglePlayerPage_();
                        openHandled = true;
                      } else {
                        pageEl.removeAttribute("hidden");
                        pageEl.setAttribute("player-page-open_", "");
                        pageEl.setAttribute("player-ui-state", "PLAYER_PAGE_OPEN");
                        if (layoutEl) layoutEl.setAttribute("player-page-open_", "");
                        if (appEl) appEl.setAttribute("player-ui-state", "PLAYER_PAGE_OPEN");
                        if (barEl) barEl.setAttribute("player-page-open_", "");
                        openHandled = true;
                      }
                    } catch (_) {}
                  }
                }
                if (isYtMusicPlayerPageOpen()) {
                  if (rootOpen) {
                    rootOpen.setAttribute("data-luma-ytm-player-open", "1");
                    rootOpen.setAttribute("data-luma-native-mini", "0");
                  }
                } else if (rootOpen && prevMiniAttr === "1") {
                  // Restore native-mini state only if player page genuinely failed to open.
                  rootOpen.setAttribute("data-luma-native-mini", "1");
                }
              } else {
                openHandled = true;
              }
            } catch (_) {}
            syncYtMusicPlayerBarState(true);
            scheduleYtMusicPostClickSync();
            sendAck(msg.command, openHandled);
            return;
          }
          if (msg.command === "ytm_close_player") {
            var closeHandled = false;
            if (isYtMusicPlayerPageOpen()) {
              var toggleClose = findYtMusicControl([".toggle-player-page-button"], true);
              if (toggleClose && typeof toggleClose.click === "function") {
                toggleClose.click();
                closeHandled = true;
              }
            } else {
              closeHandled = true;
            }
            scheduleYtMusicPostClickSync();
            sendAck(msg.command, closeHandled);
            return;
          }
          if (msg.command === "ytm_prev" || msg.command === "prev_track") {
            var prevBtn = findYtMusicControl([".previous-button", "tp-yt-paper-icon-button.previous-button", "button[aria-label*='Previous' i]"], true);
            var prevHandled = !!(prevBtn && typeof prevBtn.click === "function");
            if (prevHandled) prevBtn.click();
            scheduleYtMusicPostClickSync();
            sendAck(msg.command, prevHandled);
            return;
          }
          if (msg.command === "ytm_next" || msg.command === "next_track") {
            var nextBtnCmd = findYtMusicNextButton();
            var nextHandled = !!(nextBtnCmd && typeof nextBtnCmd.click === "function");
            if (nextHandled) nextBtnCmd.click();
            scheduleYtMusicPostClickSync();
            sendAck(msg.command, nextHandled);
            return;
          }
          if (msg.command === "ytm_toggle_play") {
            var playBtn = findYtMusicControl([".play-pause-button", "#play-pause-button"], true);
            if (playBtn && typeof playBtn.click === "function") {
              playBtn.click();
              scheduleYtMusicPostClickSync();
              sendAck(msg.command, true);
              return;
            }
          }
          if (msg.command === "ytm_request_save_offline") {
            dispatchSaveOfflineRequest();
            sendAck(msg.command, true);
            return;
          }
          if (msg.command === "bg_advance_next") {
            var bgAdvHandled = triggerBgAdvanceNext();
            sendAck(msg.command, bgAdvHandled);
            return;
          }
          var video = findMainVideo();
          if (msg.command === "request_state") {
            sendProbe(video);
            return;
          }
          if (!video) {
            sendProbe(null);
            return;
          }
          bindActiveVideoListeners();
          if (msg.command === "set_ducked") {
            var factor = (typeof msg.value === "number" && Number.isFinite(msg.value)) ? Math.max(0.05, Math.min(1, msg.value)) : 0.25;
            if (!isDucked) {
              var curV = (typeof video.volume === "number" && Number.isFinite(video.volume) && video.volume > 0) ? video.volume : 1;
              duckBaseVolume = curV;
              isDucked = true;
            }
            try { video.volume = Math.max(0.05, Math.min(1, duckBaseVolume * factor)); } catch (_) {}
            return;
          }
          if (msg.command === "unduck") {
            isDucked = false;
            try {
              var restoreTo = (Number.isFinite(duckBaseVolume) && duckBaseVolume > 0) ? duckBaseVolume : 1;
              video.volume = Math.max(0.05, Math.min(1, restoreTo));
            } catch (_) {}
            duckBaseVolume = 1;
            return;
          }
          if (msg.command === "seek_to") {
            if (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value >= 0) {
              try {
                var target = Number.isFinite(video.duration) && video.duration > 0
                  ? Math.min(msg.value, Math.max(0, video.duration - 0.1))
                  : msg.value;
                video.currentTime = Math.max(0, target);
              } catch (_) {}
            }
            sendProbe(video);
            return;
          }
          if (msg.command !== "recover_video" && msg.command !== "restore_time") return;
          var targetSec = (typeof msg.value === "number" && Number.isFinite(msg.value) && msg.value >= 0) ? msg.value : -1;
          var wantPlaying = (typeof msg.wasPlaying === "boolean") ? msg.wasPlaying : null;

          var applyState = function () {
            try {
              isDucked = false;
              restoreAdSavedState(video);
              try {
                if (video.muted) video.muted = false;
                if (typeof video.playbackRate === "number" && (video.playbackRate >= 8 || video.playbackRate <= 0)) {
                  video.playbackRate = 1;
                }
              } catch (_) {}
              restoreVolume(video);
              clearStuckYtMusicOverlays(true);
              if (targetSec >= 0 && Math.abs((video.currentTime || 0) - targetSec) > 1.0) {
                if (Number.isFinite(video.duration) && video.duration > 1.0) {
                  video.currentTime = Math.min(targetSec, Math.max(0, video.duration - 0.5));
                } else {
                  video.currentTime = targetSec;
                }
              }
              if (wantPlaying === true && video.paused) {
                var p = video.play();
                if (p && typeof p.catch === "function") p.catch(function () {});
              } else if (wantPlaying === false && !video.paused) {
                video.pause();
              }
            } catch (_) {}
          };

          if (video.readyState >= 1) {
            applyState();
          } else if (targetSec >= 0 || wantPlaying !== null) {
            video.addEventListener("loadedmetadata", applyState, { once: true });
          }

          sendProbe(video);
          if (isMusicYoutubeHost()) emitYtMusicPlayerUiState(true);
        } catch (_) {}
      });
    }
  } catch (_) {}
})();
