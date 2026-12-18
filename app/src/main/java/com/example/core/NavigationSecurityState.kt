package com.example.core

import org.mozilla.geckoview.WebRequestError
import java.net.InetAddress
import java.security.MessageDigest
import java.security.cert.X509Certificate
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Verified TLS certificate metadata belonging strictly to the currently committed page.
 */
data class PageCertificateInfo(
    val host: String,
    val subject: String,
    val issuer: String,
    val notBeforeUtc: String,
    val notAfterUtc: String,
    val sha256Fingerprint: String,
    val isSelfSigned: Boolean = false,
    val validFromEpochMs: Long = 0L,
    val validUntilEpochMs: Long = 0L
)

enum class CertificateErrorKind(val label: String) {
    EXPIRED("Expired certificate"),
    NOT_YET_VALID("Certificate not yet valid"),
    HOSTNAME_MISMATCH("Hostname mismatch"),
    SELF_SIGNED_OR_UNTRUSTED("Self-signed or untrusted certificate"),
    HSTS_FAILURE("Strict HTTPS (HSTS) certificate failure"),
    REVOKED_OR_INVALID("Invalid or untrusted TLS certificate")
}

/**
 * Specific, hard-blocked TLS certificate error report.
 * LumaBrowser never offers a certificate bypass or "proceed anyway" option.
 */
data class CertificateErrorReport(
    val kind: CertificateErrorKind,
    val title: String,
    val detail: String,
    val host: String,
    val canBypass: Boolean = false,
    val certificateInfo: PageCertificateInfo? = null
)

/**
 * Single source of truth ensuring address bar host, lock state, certificate info,
 * and displayed page content ALWAYS belong to the same committed navigation.
 *
 * During slow or pending navigations:
 * - If a previous page is committed, keep showing the previous committed host, lock, and certificate.
 * - If navigating from a blank/home tab, keep a clearly neutral loading state (no host + no lock).
 * - Never display the destination host with a lock icon before the navigation commits and TLS verifies.
 */
data class CommittedNavigationState(
    val committedUrl: String = "",
    val committedHost: String = "",
    val pendingUrl: String? = null,
    val securityState: PageSecurityState = PageSecurityState.LOADING_NEUTRAL,
    val certificateInfo: PageCertificateInfo? = null,
    val hasMixedContentWarning: Boolean = false,
    val isLoading: Boolean = false,
    val navigationId: Long = 0L
) {
    val isSecure: Boolean
        get() = securityState == PageSecurityState.SECURE
}

object NavigationSecurityPolicy {

    fun onNavigationStarted(
        current: CommittedNavigationState,
        requestedUrl: String
    ): CommittedNavigationState {
        val cleanTarget = UrlUtils.stripUserinfo(requestedUrl.trim())
        return current.copy(
            pendingUrl = cleanTarget.ifBlank { null },
            isLoading = true
        )
    }

    fun onNavigationCommitted(
        current: CommittedNavigationState,
        committedUrl: String
    ): CommittedNavigationState {
        val cleanUrl = committedUrl.trim()
        val lower = cleanUrl.lowercase(Locale.US)
        val isDocUrl = lower.startsWith("http://") ||
            lower.startsWith("https://") ||
            lower.startsWith("ftp://") ||
            lower.startsWith("ftps://")
        val sameDocument = current.committedUrl.substringBefore('#')
            .equals(cleanUrl.substringBefore('#'), ignoreCase = true)
        val nextNavId = if (sameDocument && current.navigationId > 0L) {
            current.navigationId
        } else {
            current.navigationId + 1L
        }
        val host = if (isDocUrl) UrlUtils.extractRawHost(cleanUrl) else ""

        // Never pre-grant SECURE before GeckoView confirms TLS via onSecurityChange.
        // Same-document fragment navigations preserve already-verified TLS state for the same document.
        val nextSecurity = when {
            sameDocument && current.committedHost == host -> current.securityState
            lower.startsWith("http://") || lower.startsWith("ftp://") -> PageSecurityState.INSECURE_WARNING
            else -> PageSecurityState.LOADING_NEUTRAL
        }
        val nextCert = if (sameDocument && current.committedHost == host) {
            current.certificateInfo
        } else {
            null
        }
        val nextMixed = if (sameDocument && current.committedHost == host) {
            current.hasMixedContentWarning
        } else {
            false
        }

        return current.copy(
            committedUrl = cleanUrl,
            committedHost = host,
            pendingUrl = null,
            securityState = nextSecurity,
            certificateInfo = nextCert,
            hasMixedContentWarning = nextMixed,
            navigationId = nextNavId
        )
    }

    fun onSecurityChanged(
        current: CommittedNavigationState,
        reportedHost: String?,
        isSecure: Boolean,
        hasMixedActiveContent: Boolean,
        certificateInfo: PageCertificateInfo?
    ): CommittedNavigationState {
        if (current.committedUrl.isBlank() || current.committedHost.isBlank()) {
            return current.copy(
                securityState = PageSecurityState.LOADING_NEUTRAL,
                certificateInfo = null,
                hasMixedContentWarning = false
            )
        }
        val normalizedReported = UrlUtils.extractRawHost(reportedHost.orEmpty())
        if (normalizedReported.isNotBlank() &&
            !hostsMatchForSecurity(current.committedHost, normalizedReported)
        ) {
            // Ignore stale or in-flight security updates belonging to a different host.
            return current
        }

        val lowerUrl = current.committedUrl.lowercase(Locale.US)
        val isHttps = lowerUrl.startsWith("https://") || lowerUrl.startsWith("ftps://")
        val nextSecurity = when {
            !isHttps -> PageSecurityState.INSECURE_WARNING
            hasMixedActiveContent -> PageSecurityState.INSECURE_WARNING
            isSecure -> PageSecurityState.SECURE
            else -> PageSecurityState.INSECURE_WARNING
        }
        val nextCert = if (isHttps && nextSecurity == PageSecurityState.SECURE) {
            certificateInfo ?: current.certificateInfo
        } else if (isHttps && certificateInfo != null) {
            certificateInfo
        } else {
            null
        }
        return current.copy(
            securityState = nextSecurity,
            certificateInfo = nextCert,
            hasMixedContentWarning = hasMixedActiveContent
        )
    }

    fun onNavigationFinished(current: CommittedNavigationState): CommittedNavigationState {
        return current.copy(
            pendingUrl = null,
            isLoading = false
        )
    }

    fun onNavigationAbortedOrFailed(current: CommittedNavigationState): CommittedNavigationState {
        return current.copy(
            pendingUrl = null,
            isLoading = false
        )
    }

    fun hostsMatchForSecurity(committedHost: String, reportedHost: String): Boolean {
        val a = committedHost.trim().lowercase(Locale.US).trimEnd('.')
        val b = reportedHost.trim().lowercase(Locale.US).trimEnd('.')
        if (a.isBlank() || b.isBlank()) return false
        return a == b
    }

    fun formatUtcTimestamp(epochMs: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm 'UTC'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(epochMs))
    }

    fun sha256Fingerprint(encodedCert: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(encodedCert)
        return digest.joinToString(":") { b -> "%02X".format(Locale.US, b) }
    }

    fun extractCertificateInfo(
        cert: X509Certificate,
        hostOverride: String = ""
    ): PageCertificateInfo {
        val subjectDn = cert.subjectX500Principal?.name.orEmpty()
        val issuerDn = cert.issuerX500Principal?.name.orEmpty()
        val resolvedHost = hostOverride.trim().ifBlank {
            extractDnField(subjectDn, "CN").ifBlank { subjectDn }
        }
        val issuerDisplay = formatPrincipalDisplay(issuerDn)
        val subjectDisplay = formatPrincipalDisplay(subjectDn)
        val notBeforeMs = cert.notBefore?.time ?: 0L
        val notAfterMs = cert.notAfter?.time ?: 0L
        val fingerprint = SafeUtils.safeCall("CertFingerprint", "") {
            sha256Fingerprint(cert.encoded)
        }
        val selfSigned = cert.subjectX500Principal != null &&
            cert.issuerX500Principal != null &&
            cert.subjectX500Principal == cert.issuerX500Principal

        return PageCertificateInfo(
            host = resolvedHost,
            subject = subjectDisplay.ifBlank { resolvedHost },
            issuer = issuerDisplay.ifBlank { "Unknown issuer" },
            notBeforeUtc = if (notBeforeMs > 0L) formatUtcTimestamp(notBeforeMs) else "Unknown",
            notAfterUtc = if (notAfterMs > 0L) formatUtcTimestamp(notAfterMs) else "Unknown",
            sha256Fingerprint = fingerprint.ifBlank { "Unavailable" },
            isSelfSigned = selfSigned,
            validFromEpochMs = notBeforeMs,
            validUntilEpochMs = notAfterMs
        )
    }

    fun classifyCertificateError(
        errorCode: Int,
        url: String,
        certificate: X509Certificate?,
        nowMs: Long = System.currentTimeMillis()
    ): CertificateErrorReport {
        val host = UrlUtils.extractRawHost(url).ifBlank { "this site" }
        val extractedCertInfo = certificate?.let { extractCertificateInfo(it, host) }

        if (certificate != null) {
            val notAfter = certificate.notAfter?.time
            if (notAfter != null && notAfter < nowMs) {
                return CertificateErrorReport(
                    kind = CertificateErrorKind.EXPIRED,
                    title = "Expired security certificate",
                    detail = "The TLS certificate for $host expired on ${formatUtcTimestamp(notAfter)}. LumaBrowser hard-blocks expired certificates and does not allow bypassing this error.",
                    host = host,
                    canBypass = false,
                    certificateInfo = extractedCertInfo
                )
            }
            val notBefore = certificate.notBefore?.time
            if (notBefore != null && notBefore > nowMs) {
                return CertificateErrorReport(
                    kind = CertificateErrorKind.NOT_YET_VALID,
                    title = "Security certificate not yet valid",
                    detail = "The TLS certificate for $host is not valid until ${formatUtcTimestamp(notBefore)}. Check your device clock. LumaBrowser hard-blocks invalid certificates with no bypass.",
                    host = host,
                    canBypass = false,
                    certificateInfo = extractedCertInfo
                )
            }
            if (host != "this site" && !certificateMatchesHost(certificate, host)) {
                val certNames = extractCertificateNames(certificate).take(2).joinToString(", ")
                val issuedFor = if (certNames.isNotBlank()) " It was issued for $certNames instead." else ""
                return CertificateErrorReport(
                    kind = CertificateErrorKind.HOSTNAME_MISMATCH,
                    title = "Certificate hostname mismatch",
                    detail = "The TLS certificate does not match $host.$issuedFor This can indicate a misconfigured server or an interception attempt. LumaBrowser hard-blocks hostname mismatches with no bypass.",
                    host = host,
                    canBypass = false,
                    certificateInfo = extractedCertInfo
                )
            }
            if (certificate.subjectX500Principal != null &&
                certificate.issuerX500Principal != null &&
                certificate.subjectX500Principal == certificate.issuerX500Principal
            ) {
                return CertificateErrorReport(
                    kind = CertificateErrorKind.SELF_SIGNED_OR_UNTRUSTED,
                    title = "Self-signed security certificate",
                    detail = "The TLS certificate for $host is self-signed and not trusted by any recognized certificate authority. LumaBrowser hard-blocks untrusted certificates with no bypass.",
                    host = host,
                    canBypass = false,
                    certificateInfo = extractedCertInfo
                )
            }
        }

        if (errorCode == WebRequestError.ERROR_BAD_HSTS_CERT) {
            return CertificateErrorReport(
                kind = CertificateErrorKind.HSTS_FAILURE,
                title = "Strict HTTPS (HSTS) certificate error",
                detail = "$host enforces HTTP Strict Transport Security (HSTS), and its TLS certificate failed verification. LumaBrowser hard-blocks HSTS certificate failures with no bypass.",
                host = host,
                canBypass = false,
                certificateInfo = extractedCertInfo
            )
        }

        if (errorCode == WebRequestError.ERROR_SECURITY_BAD_CERT) {
            return CertificateErrorReport(
                kind = CertificateErrorKind.SELF_SIGNED_OR_UNTRUSTED,
                title = "Untrusted security certificate",
                detail = "The TLS certificate presented by $host is untrusted, incomplete, or issued by an unrecognized certificate authority. LumaBrowser hard-blocks untrusted certificates with no bypass.",
                host = host,
                canBypass = false,
                certificateInfo = extractedCertInfo
            )
        }

        return CertificateErrorReport(
            kind = CertificateErrorKind.REVOKED_OR_INVALID,
            title = "TLS certificate verification failed",
            detail = "The encrypted TLS handshake with $host failed certificate verification. LumaBrowser hard-blocks certificate errors with no bypass.",
            host = host,
            canBypass = false,
            certificateInfo = extractedCertInfo
        )
    }

    internal fun certificateMatchesHost(cert: X509Certificate, host: String): Boolean {
        val target = host.trim().lowercase(Locale.US).trimEnd('.')
        if (target.isBlank()) return true
        val names = extractCertificateNames(cert)
        if (names.isEmpty()) return true
        val targetIsIp = isIpLiteral(target)
        return names.any { pattern ->
            val p = pattern.trim().lowercase(Locale.US).trimEnd('.')
            if (p.isBlank()) return@any false
            if (targetIsIp) {
                normalizeIp(target) == normalizeIp(p)
            } else {
                wildcardDnsMatches(p, target)
            }
        }
    }

    internal fun wildcardDnsMatches(pattern: String, host: String): Boolean {
        if (pattern == host) return true
        if (!pattern.startsWith("*.")) return false
        val suffix = pattern.removePrefix("*.")
        if (!suffix.contains('.')) return false
        if (!host.endsWith(".$suffix")) return false
        val leftLabel = host.removeSuffix(".$suffix")
        return leftLabel.isNotBlank() && !leftLabel.contains('.')
    }

    private fun extractCertificateNames(cert: X509Certificate): List<String> {
        val names = mutableListOf<String>()
        SafeUtils.safeRun("CertSAN") {
            val sans = cert.subjectAlternativeNames ?: return@safeRun
            for (entry in sans) {
                if (entry.size >= 2) {
                    val type = entry[0] as? Int
                    val value = entry[1]?.toString()?.trim().orEmpty()
                    if ((type == 2 || type == 7) && value.isNotBlank()) {
                        names.add(value)
                    }
                }
            }
        }
        if (names.isEmpty()) {
            val cn = extractDnField(cert.subjectX500Principal?.name.orEmpty(), "CN")
            if (cn.isNotBlank()) names.add(cn)
        }
        return names
    }

    private fun isIpLiteral(value: String): Boolean {
        val clean = value.removePrefix("[").removeSuffix("]")
        return clean.matches(Regex("""^\d{1,3}(\.\d{1,3}){3}$""")) || clean.contains(':')
    }

    private fun normalizeIp(value: String): String {
        val clean = value.removePrefix("[").removeSuffix("]")
        return SafeUtils.safeCall("NormalizeIp", clean) {
            InetAddress.getByName(clean).hostAddress ?: clean
        }
    }

    private fun formatPrincipalDisplay(dn: String): String {
        if (dn.isBlank()) return ""
        val cn = extractDnField(dn, "CN")
        val org = extractDnField(dn, "O")
        return when {
            org.isNotBlank() && cn.isNotBlank() && !cn.equals(org, ignoreCase = true) -> "$cn ($org)"
            cn.isNotBlank() -> cn
            org.isNotBlank() -> org
            else -> dn
        }
    }

    private fun extractDnField(dn: String, key: String): String {
        val regex = Regex("""(?:^|,\s*)${Regex.escape(key)}=((?:\\,|[^,])+)""", RegexOption.IGNORE_CASE)
        return regex.find(dn)?.groupValues?.getOrNull(1)
            ?.replace("\\,", ",")
            ?.trim()
            .orEmpty()
    }
}
