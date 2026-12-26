package com.example.darkweb

import android.content.Context
import android.os.Looper
import com.example.core.SafeUtils
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.GeckoPreferenceController
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.StorageController

/**
 * Manages the strictly isolated GeckoRuntime running inside the :darkweb OS process.
 * Uses a dedicated profile directory and config YAML that forces SOCKS5 proxy (127.0.0.1:<torPort>)
 * with remote DNS, failover_direct=false, DoH off (trr.mode=5), HTTP/3 off, WebRTC disabled,
 * service workers disabled, and real Tor security levels (Standard / Safer / Safest).
 *
 * Normal and Private tabs NEVER touch this runtime or profile.
 */
object DarkWebGeckoManager {

    private const val TAG = "DarkWebGeckoManager"

    private var runtime: GeckoRuntime? = null
    private var appliedSocksPort: Int = -1
    private var appliedSecurityLevel: TorSecurityLevel = TorSecurityLevel.STANDARD

    fun getOrCreateRuntime(
        context: Context,
        socksPort: Int,
        securityLevel: TorSecurityLevel
    ): GeckoRuntime? {
        val existing = runtime
        if (existing != null) {
            if (socksPort != appliedSocksPort || securityLevel != appliedSecurityLevel) {
                applyTorProxyAndSecurityLive(context, socksPort, securityLevel)
            }
            return existing
        }
        if (Looper.myLooper() != Looper.getMainLooper()) {
            SafeUtils.safeLog(TAG, "DarkWeb GeckoRuntime must be created on main thread.")
            return null
        }
        return SafeUtils.safeCall(TAG, null) {
            val appCtx = context.applicationContext
            val profileDir = DarkWebStore.getDarkWebProfileDir(appCtx)
            val safePort = if (socksPort in 1..65535) socksPort else 9
            val configFile = DarkWebStore.writeGeckoConfigYaml(appCtx, safePort, securityLevel)

            val contentBlocking = ContentBlocking.Settings.Builder()
                .antiTracking(
                    ContentBlocking.AntiTracking.DEFAULT or
                        ContentBlocking.AntiTracking.CRYPTOMINING or
                        ContentBlocking.AntiTracking.FINGERPRINTING
                )
                .cookieBehavior(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                .cookieBehaviorPrivateMode(ContentBlocking.CookieBehavior.ACCEPT_FIRST_PARTY_AND_ISOLATE_OTHERS)
                .enhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.STRICT)
                .enhancedTrackingProtectionCategory(ContentBlocking.EtpCategory.STRICT)
                .strictSocialTrackingProtection(true)
                .queryParameterStrippingEnabled(true)
                .queryParameterStrippingPrivateBrowsingEnabled(true)
                .build()

            val builder = GeckoRuntimeSettings.Builder()
                .arguments(arrayOf("-profile", profileDir.absolutePath))
                .javaScriptEnabled(securityLevel.javaScriptEnabled)
                .webManifest(false)
                .globalPrivacyControlEnabled(true)
                .preferredColorScheme(GeckoRuntimeSettings.COLOR_SCHEME_DARK)
                .contentBlocking(contentBlocking)
                .trustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF)
                .allowInsecureConnections(GeckoRuntimeSettings.ALLOW_ALL)

            if (configFile != null) {
                builder.configFilePath(configFile.absolutePath)
            }

            val created = GeckoRuntime.create(appCtx, builder.build())
            created.settings.setGlobalPrivacyControl(true)
            created.settings.setFingerprintingProtection(true)
            created.settings.setFingerprintingProtectionPrivateBrowsing(true)
            created.settings.setBaselineFingerprintingProtection(true)
            runtime = created
            appliedSocksPort = safePort
            appliedSecurityLevel = securityLevel
            applyGeckoPrefsLive(safePort, securityLevel)
            created
        }
    }

    fun applyTorProxyAndSecurityLive(
        context: Context,
        socksPort: Int,
        securityLevel: TorSecurityLevel
    ) {
        val safePort = if (socksPort in 1..65535) socksPort else 9
        DarkWebStore.writeGeckoConfigYaml(context, safePort, securityLevel)
        appliedSocksPort = safePort
        appliedSecurityLevel = securityLevel
        val rt = runtime ?: return
        SafeUtils.safeRun(TAG) {
            rt.settings.setJavaScriptEnabled(securityLevel.javaScriptEnabled)
            rt.settings.setTrustedRecursiveResolverMode(GeckoRuntimeSettings.TRR_MODE_OFF)
            applyGeckoPrefsLive(safePort, securityLevel)
        }
    }

    private fun applyGeckoPrefsLive(socksPort: Int, level: TorSecurityLevel) {
        val branch = GeckoPreferenceController.PREF_BRANCH_USER
        SafeUtils.safeRun(TAG) {
            GeckoPreferenceController.setGeckoPref("network.proxy.type", 1, branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.socks", "127.0.0.1", branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.socks_port", socksPort, branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.socks_version", 5, branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.socks_remote_dns", true, branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.no_proxies_on", "", branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.failover_direct", false, branch)
            GeckoPreferenceController.setGeckoPref("network.proxy.allow_hijacking_localhost", true, branch)
            GeckoPreferenceController.setGeckoPref("network.trr.mode", 5, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.echconfig.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.http3_echconfig.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.disablePrefetch", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.disablePrefetchFromHTTPS", true, branch)
            GeckoPreferenceController.setGeckoPref("network.dns.disableIPv6", true, branch)
            GeckoPreferenceController.setGeckoPref("network.prefetch-next", false, branch)
            GeckoPreferenceController.setGeckoPref("network.http.speculative-parallel-limit", 0, branch)
            GeckoPreferenceController.setGeckoPref("network.predictor.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("network.connectivity-service.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("network.captive-portal-service.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("network.http.http3.enable", false, branch)
            GeckoPreferenceController.setGeckoPref("media.peerconnection.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("media.peerconnection.ice.default_address_only", true, branch)
            GeckoPreferenceController.setGeckoPref("media.peerconnection.ice.proxy_only", true, branch)
            GeckoPreferenceController.setGeckoPref("media.peerconnection.ice.no_host", true, branch)
            GeckoPreferenceController.setGeckoPref("privacy.resistFingerprinting", true, branch)
            GeckoPreferenceController.setGeckoPref("privacy.firstparty.isolate", true, branch)
            GeckoPreferenceController.setGeckoPref("dom.serviceWorkers.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("dom.push.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("dom.battery.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("geo.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("browser.send_pings", false, branch)
            GeckoPreferenceController.setGeckoPref("beacon.enabled", false, branch)
            GeckoPreferenceController.setGeckoPref("security.mixed_content.block_active_content", true, branch)
            GeckoPreferenceController.setGeckoPref("security.mixed_content.block_display_content", level != TorSecurityLevel.STANDARD, branch)
            GeckoPreferenceController.setGeckoPref("javascript.enabled", level.javaScriptEnabled, branch)
            GeckoPreferenceController.setGeckoPref("javascript.options.ion", level.jitEnabled, branch)
            GeckoPreferenceController.setGeckoPref("javascript.options.baselinejit", level.jitEnabled, branch)
            GeckoPreferenceController.setGeckoPref("javascript.options.wasm", level.webAssemblyEnabled, branch)
            GeckoPreferenceController.setGeckoPref("webgl.disabled", !level.webGlEnabled, branch)
            GeckoPreferenceController.setGeckoPref("gfx.font_rendering.opentype_svg.enabled", level.svgOpenTypeFontsEnabled, branch)
            GeckoPreferenceController.setGeckoPref("media.autoplay.default", if (level.autoPlayMediaBlocked) 5 else 1, branch)
            GeckoPreferenceController.setGeckoPref("media.autoplay.blocking_policy", 2, branch)
            GeckoPreferenceController.setGeckoPref("svg.disabled", level == TorSecurityLevel.SAFEST, branch)
        }
    }

    fun createIsolatedSession(): GeckoSession {
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(true)
            .useTrackingProtection(true)
            .userAgentMode(GeckoSessionSettings.USER_AGENT_MODE_MOBILE)
            .displayMode(GeckoSessionSettings.DISPLAY_MODE_BROWSER)
            .suspendMediaWhenInactive(true)
            .build()
        return GeckoSession(settings)
    }

    fun clearAllDarkWebSiteData(onDone: (() -> Unit)? = null) {
        val rt = runtime ?: run {
            onDone?.invoke()
            return
        }
        SafeUtils.safeRun(TAG) {
            rt.storageController.clearData(StorageController.ClearFlags.ALL).accept(
                { onDone?.invoke() },
                { onDone?.invoke() }
            )
        }
    }
}
