package com.example.core

import org.mozilla.geckoview.WebRequestError
import java.util.Locale

data class UnblockRetryPlan(
    val shouldAutoRetry: Boolean,
    val nextAttemptNumber: Int,
    val nextProvider: DohProvider? = null,
    val useWwwVariantUrl: String? = null,
    val delayMs: Long = 0L,
    val reason: String = ""
)

/**
 * Pure policy for first-try DoH/ECH unblocking without requiring manual retries:
 * - Classifies block-style recoverable errors (DNS, TLS/ECH, reset, timeout, refused).
 * - Plans bounded invisible automatic retries across warm DoH providers (max 2 auto retries).
 * - Remembers working DoH providers per host while never caching failed DNS/unblock outcomes.
 */
object UnblockNavigationPolicy {

    const val MAX_AUTO_RETRIES_PER_NAVIGATION = 2
    const val WARMUP_RETRY_DELAY_MS = 220L
    const val PROVIDER_SWITCH_DELAY_MS = 120L

    private val recoverableErrorCodes = setOf(
        WebRequestError.ERROR_UNKNOWN_HOST,
        WebRequestError.ERROR_NET_TIMEOUT,
        WebRequestError.ERROR_CONNECTION_REFUSED,
        WebRequestError.ERROR_NET_RESET,
        WebRequestError.ERROR_NET_INTERRUPT,
        WebRequestError.ERROR_SECURITY_SSL,
        WebRequestError.ERROR_PROXY_CONNECTION_REFUSED
    )

    fun isRecoverableBlockStyleError(errorCode: Int): Boolean {
        return errorCode in recoverableErrorCodes
    }

    /**
     * Builds an ordered list of DoH providers to try for a given settings configuration,
     * starting with the preferred provider (remembered or configured) and followed by
     * distinct DoH-only backups. Never silently falls back to unencrypted ISP DNS.
     */
    fun buildProviderChain(
        settings: BrowserSettings,
        rememberedForHost: DohProvider? = null
    ): List<DohProvider> {
        if (settings.dohProvider == DohProvider.OFF) return emptyList()
        if (settings.dohProvider == DohProvider.CUSTOM && settings.customDohUri.trim().isBlank()) {
            return emptyList()
        }
        val out = LinkedHashSet<DohProvider>()
        if (rememberedForHost != null &&
            rememberedForHost != DohProvider.OFF &&
            (rememberedForHost != DohProvider.CUSTOM || settings.customDohUri.trim().isNotBlank())
        ) {
            out.add(rememberedForHost)
        }
        out.add(settings.dohProvider)
        out.add(settings.dohProvider.alternateProvider())
        for (candidate in listOf(DohProvider.CLOUDFLARE, DohProvider.QUAD9, DohProvider.NEXTDNS)) {
            out.add(candidate)
        }
        out.remove(DohProvider.OFF)
        return out.toList()
    }

    /**
     * Computes the next invisible bounded retry step for a failed load so blocked sites
     * open on the first user attempt instead of needing 2 manual retries.
     */
    fun planNextRetry(
        url: String,
        errorCode: Int,
        attemptsSoFar: Int,
        settings: BrowserSettings,
        triedProviders: Set<DohProvider>,
        dohWarmedUp: Boolean
    ): UnblockRetryPlan {
        if (!UrlUtils.isHttpOrHttps(url)) {
            return UnblockRetryPlan(shouldAutoRetry = false, nextAttemptNumber = attemptsSoFar)
        }
        if (settings.dohProvider == DohProvider.OFF) {
            return UnblockRetryPlan(shouldAutoRetry = false, nextAttemptNumber = attemptsSoFar)
        }
        if (!isRecoverableBlockStyleError(errorCode)) {
            return UnblockRetryPlan(shouldAutoRetry = false, nextAttemptNumber = attemptsSoFar)
        }
        if (attemptsSoFar >= MAX_AUTO_RETRIES_PER_NAVIGATION) {
            return UnblockRetryPlan(shouldAutoRetry = false, nextAttemptNumber = attemptsSoFar)
        }

        val chain = buildProviderChain(settings)
        val nextUnusedProvider = chain.firstOrNull { it !in triedProviders }

        // First failure while DoH was still cold: switch to a warm/ready alternate DoH provider
        // (or retry the active one once after a tiny warmup settle) with cache bypass.
        if (nextUnusedProvider != null) {
            return UnblockRetryPlan(
                shouldAutoRetry = true,
                nextAttemptNumber = attemptsSoFar + 1,
                nextProvider = nextUnusedProvider,
                delayMs = if (!dohWarmedUp && attemptsSoFar == 0) WARMUP_RETRY_DELAY_MS else PROVIDER_SWITCH_DELAY_MS,
                reason = "Switching to ${nextUnusedProvider.displayName} DoH"
            )
        }

        // If all providers in chain were tried and error is UNKNOWN_HOST, try www/non-www once.
        if (errorCode == WebRequestError.ERROR_UNKNOWN_HOST) {
            val variant = buildWwwToggleVariant(url)
            if (!variant.isNullOrBlank()) {
                return UnblockRetryPlan(
                    shouldAutoRetry = true,
                    nextAttemptNumber = attemptsSoFar + 1,
                    useWwwVariantUrl = variant,
                    delayMs = PROVIDER_SWITCH_DELAY_MS,
                    reason = "Retrying host variant"
                )
            }
        }

        return UnblockRetryPlan(shouldAutoRetry = false, nextAttemptNumber = attemptsSoFar)
    }

    fun canonicalHostKey(urlOrHost: String): String {
        return GoogleDomainPolicy.normalizeHost(urlOrHost).lowercase(Locale.US)
    }

    fun buildWwwToggleVariant(url: String): String? {
        return SafeUtils.safeCall("UnblockPolicy", null) {
            val uri = java.net.URI(url)
            val scheme = uri.scheme?.lowercase(Locale.US) ?: return@safeCall null
            if (scheme != "http" && scheme != "https") return@safeCall null
            val host = uri.host?.lowercase(Locale.US)?.takeIf { it.isNotBlank() } ?: return@safeCall null
            val toggledHost = if (host.startsWith("www.")) {
                host.removePrefix("www.")
            } else {
                "www.$host"
            }
            if (toggledHost == host || !toggledHost.contains('.')) return@safeCall null
            java.net.URI(
                uri.scheme,
                uri.userInfo,
                toggledHost,
                uri.port,
                uri.path,
                uri.query,
                uri.fragment
            ).toString()
        }
    }

    fun encodeRememberedProviderMap(map: Map<String, DohProvider>): Set<String> {
        return map.entries
            .filter { it.key.isNotBlank() && it.value != DohProvider.OFF }
            .take(120)
            .map { "${it.key}|${it.value.id}" }
            .toSet()
    }

    fun decodeRememberedProviderMap(entries: Set<String>): Map<String, DohProvider> {
        val out = LinkedHashMap<String, DohProvider>()
        for (raw in entries) {
            val idx = raw.indexOf('|')
            if (idx <= 0 || idx >= raw.lastIndex) continue
            val host = raw.substring(0, idx).trim().lowercase(Locale.US)
            val providerId = raw.substring(idx + 1).trim()
            val provider = DohProvider.entries.firstOrNull { it.id == providerId } ?: continue
            if (host.isNotBlank() && provider != DohProvider.OFF) {
                out[host] = provider
            }
        }
        return out
    }
}
