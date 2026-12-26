package com.example.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.util.Locale

/**
 * Pure Kotlin ABP/uBO-compatible filter-list engine used as Luma's cached adblock rule
 * evaluator in environments where native adblock-rust binaries cannot be compiled.
 * Supports network block/exception rules, domain/resource-type options, cosmetic hiding
 * selectors (with exceptions), and an allowlisted set of safe scriptlet names.
 */
data class FilterListSource(
    val id: String,
    val displayName: String,
    val description: String,
    val remoteUrl: String,
    val assetPath: String,
    val enabledByDefault: Boolean = true,
    val refreshIntervalMs: Long = FilterRefreshPolicy.DEFAULT_REFRESH_INTERVAL_MS
)

data class FilterListStatus(
    val sourceId: String,
    val displayName: String,
    val description: String,
    val enabled: Boolean,
    val ruleCount: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val usingBundledStarter: Boolean = true,
    val lastError: String? = null
)

data class FilterEngineUiState(
    val engineLabel: String = "Luma Rule Engine (Kotlin/JS)",
    val nativeRustActive: Boolean = false,
    val initialized: Boolean = false,
    val isRefreshing: Boolean = false,
    val totalNetworkRules: Int = 0,
    val totalExceptionRules: Int = 0,
    val totalCosmeticRules: Int = 0,
    val totalScriptletRules: Int = 0,
    val lastUpdatedMs: Long = 0L,
    val statusMessage: String = "Starter rules active",
    val lists: List<FilterListStatus> = emptyList()
)

enum class FilterResourceType(val token: String) {
    SCRIPT("script"),
    IMAGE("image"),
    STYLESHEET("stylesheet"),
    XHR("xmlhttprequest"),
    SUBDOCUMENT("sub_frame"),
    FONT("font"),
    WEBSOCKET("websocket"),
    MEDIA("media"),
    OTHER("other");

    companion object {
        fun fromOptionToken(raw: String): FilterResourceType? = when (raw.lowercase(Locale.US)) {
            "script" -> SCRIPT
            "image", "img" -> IMAGE
            "stylesheet", "css" -> STYLESHEET
            "xmlhttprequest", "xhr", "fetch" -> XHR
            "subdocument", "sub_frame", "iframe" -> SUBDOCUMENT
            "font" -> FONT
            "websocket" -> WEBSOCKET
            "media" -> MEDIA
            else -> null
        }
    }
}

data class NetworkFilterRule(
    val hostAnchor: String? = null,
    val pathContains: String? = null,
    val isException: Boolean = false,
    val thirdPartyOnly: Boolean = false,
    val firstPartyOnly: Boolean = false,
    val resourceTypes: Set<FilterResourceType> = emptySet(),
    val includeDomains: Set<String> = emptySet(),
    val excludeDomains: Set<String> = emptySet()
)

data class ScriptletRule(
    val host: String, // empty string means global
    val scriptletName: String,
    val args: List<String> = emptyList()
)

data class FilterMatchResult(
    val blocked: Boolean,
    val matchedException: Boolean = false,
    val matchedRule: NetworkFilterRule? = null
)

data class CompiledFilterSnapshot(
    val version: Int = SNAPSHOT_VERSION,
    val compiledAtMs: Long = 0L,
    val blockByHost: Map<String, List<NetworkFilterRule>> = emptyMap(),
    val allowByHost: Map<String, List<NetworkFilterRule>> = emptyMap(),
    val blockSubstrings: List<NetworkFilterRule> = emptyList(),
    val allowSubstrings: List<NetworkFilterRule> = emptyList(),
    val globalCosmeticSelectors: List<String> = emptyList(),
    val cosmeticByHost: Map<String, List<String>> = emptyMap(),
    val cosmeticExceptionsByHost: Map<String, Set<String>> = emptyMap(),
    val scriptlets: List<ScriptletRule> = emptyList()
) {
    val networkBlockCount: Int
        get() = blockByHost.values.sumOf { it.size } + blockSubstrings.size

    val networkExceptionCount: Int
        get() = allowByHost.values.sumOf { it.size } + allowSubstrings.size

    val cosmeticRuleCount: Int
        get() = globalCosmeticSelectors.size + cosmeticByHost.values.sumOf { it.size }

    val scriptletRuleCount: Int
        get() = scriptlets.size

    /**
     * Evaluates a request URL against compiled rules with strict safety guards so
     * Google login/search, reCAPTCHA, YouTube/Shorts playback, media streams, and
     * real downloads are never broken.
     */
    fun evaluateRequest(
        requestUrl: String,
        documentUrl: String = "",
        resourceType: FilterResourceType = FilterResourceType.OTHER
    ): FilterMatchResult {
        val reqHost = LumaFilterEngine.extractHost(requestUrl)
        if (reqHost.isEmpty()) return FilterMatchResult(blocked = false)
        val docHost = LumaFilterEngine.extractHost(documentUrl)
        val lowerUrl = requestUrl.lowercase(Locale.US)

        // Strict safety pass-throughs.
        if (GoogleDomainPolicy.isGoogleOrCaptchaQueryAllowlistedHost(reqHost)) {
            return FilterMatchResult(blocked = false, matchedException = true)
        }
        if (LumaFilterEngine.isProtectedMediaOrDownload(lowerUrl, reqHost)) {
            return FilterMatchResult(blocked = false, matchedException = true)
        }
        if (GoogleDomainPolicy.isYoutubeHost(reqHost) &&
            !GoogleDomainPolicy.isYoutubeAdHost(reqHost) &&
            !LumaFilterEngine.isYoutubeAdPath(lowerUrl)
        ) {
            return FilterMatchResult(blocked = false, matchedException = true)
        }

        val isThirdParty = docHost.isNotEmpty() && !LumaFilterEngine.isSameSite(docHost, reqHost)

        // 1. Check exception rules first (host chain then substrings).
        LumaFilterEngine.forEachHostSuffix(reqHost) { suffix ->
            val rules = allowByHost[suffix] ?: return@forEachHostSuffix
            for (rule in rules) {
                if (matchesNetworkRule(rule, reqHost, docHost, lowerUrl, isThirdParty, resourceType)) {
                    return FilterMatchResult(blocked = false, matchedException = true, matchedRule = rule)
                }
            }
        }
        for (rule in allowSubstrings) {
            if (matchesNetworkRule(rule, reqHost, docHost, lowerUrl, isThirdParty, resourceType)) {
                return FilterMatchResult(blocked = false, matchedException = true, matchedRule = rule)
            }
        }

        // 2. Check block rules (host chain then substrings).
        LumaFilterEngine.forEachHostSuffix(reqHost) { suffix ->
            val rules = blockByHost[suffix] ?: return@forEachHostSuffix
            for (rule in rules) {
                if (matchesNetworkRule(rule, reqHost, docHost, lowerUrl, isThirdParty, resourceType)) {
                    return FilterMatchResult(blocked = true, matchedRule = rule)
                }
            }
        }
        for (rule in blockSubstrings) {
            if (matchesNetworkRule(rule, reqHost, docHost, lowerUrl, isThirdParty, resourceType)) {
                return FilterMatchResult(blocked = true, matchedRule = rule)
            }
        }

        return FilterMatchResult(blocked = false)
    }

    fun cosmeticSelectorsForHost(urlOrHost: String): List<String> {
        val host = LumaFilterEngine.extractHost(urlOrHost)
        if (host.isEmpty()) return globalCosmeticSelectors
        val excluded = mutableSetOf<String>()
        val collected = LinkedHashSet<String>(globalCosmeticSelectors)
        LumaFilterEngine.forEachHostSuffix(host) { suffix ->
            cosmeticExceptionsByHost[suffix]?.let { excluded.addAll(it) }
            cosmeticByHost[suffix]?.let { collected.addAll(it) }
        }
        if (excluded.isNotEmpty()) {
            collected.removeAll(excluded)
        }
        return collected.toList()
    }

    private val cachedBlockedHostsDefault: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildBlockedHostsForExtension(MAX_EXTENSION_HOST_EXPORT)
    }
    private val cachedExceptionHostsDefault: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        allowByHost.keys.take(500)
    }
    private val cachedGlobalCosmeticDefault: List<String> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        globalCosmeticSelectors.take(MAX_EXTENSION_GLOBAL_COSMETIC_EXPORT)
    }
    private val cachedCosmeticByHostDefault: Map<String, List<String>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildCosmeticByHost(250)
    }
    private val cachedScriptletsByHostDefault: Map<String, List<String>> by lazy(LazyThreadSafetyMode.PUBLICATION) {
        buildScriptletsByHost(120)
    }

    private fun buildBlockedHostsForExtension(maxHosts: Int): List<String> {
        val out = LinkedHashSet<String>()
        for ((host, rules) in blockByHost) {
            if (rules.isNotEmpty()) {
                out.add(host)
            }
            if (out.size >= maxHosts) break
        }
        return out.toList()
    }

    private fun buildCosmeticByHost(maxHosts: Int): Map<String, List<String>> {
        val out = LinkedHashMap<String, List<String>>()
        for ((host, selectors) in cosmeticByHost) {
            if (selectors.isNotEmpty()) {
                out[host] = selectors.take(24)
            }
            if (out.size >= maxHosts) break
        }
        return out
    }

    private fun buildScriptletsByHost(maxEntries: Int): Map<String, List<String>> {
        val out = LinkedHashMap<String, MutableList<String>>()
        var count = 0
        for (rule in scriptlets) {
            val key = rule.host.ifBlank { "*" }
            val list = out.getOrPut(key) { mutableListOf() }
            if (rule.scriptletName !in list) {
                list.add(rule.scriptletName)
                count++
            }
            if (count >= maxEntries) break
        }
        return out
    }

    fun exportBlockedHostsForExtension(maxHosts: Int = MAX_EXTENSION_HOST_EXPORT): List<String> {
        return if (maxHosts == MAX_EXTENSION_HOST_EXPORT) cachedBlockedHostsDefault
        else buildBlockedHostsForExtension(maxHosts)
    }

    fun exportExceptionHostsForExtension(maxHosts: Int = 500): List<String> {
        return if (maxHosts == 500) cachedExceptionHostsDefault
        else allowByHost.keys.take(maxHosts)
    }

    fun exportGlobalCosmeticSelectors(maxSelectors: Int = MAX_EXTENSION_GLOBAL_COSMETIC_EXPORT): List<String> {
        return if (maxSelectors == MAX_EXTENSION_GLOBAL_COSMETIC_EXPORT) cachedGlobalCosmeticDefault
        else globalCosmeticSelectors.take(maxSelectors)
    }

    fun exportCosmeticByHost(maxHosts: Int = 250): Map<String, List<String>> {
        return if (maxHosts == 250) cachedCosmeticByHostDefault
        else buildCosmeticByHost(maxHosts)
    }

    fun exportScriptletsByHost(maxEntries: Int = 120): Map<String, List<String>> {
        return if (maxEntries == 120) cachedScriptletsByHostDefault
        else buildScriptletsByHost(maxEntries)
    }

    fun toJsonString(): String {
        val root = JSONObject()
        root.put("version", version)
        root.put("compiledAtMs", compiledAtMs)
        root.put("blockByHost", encodeHostRules(blockByHost))
        root.put("allowByHost", encodeHostRules(allowByHost))
        root.put("blockSubstrings", encodeRuleList(blockSubstrings))
        root.put("allowSubstrings", encodeRuleList(allowSubstrings))
        root.put("globalCosmetic", JSONArray(globalCosmeticSelectors))
        val cosMap = JSONObject()
        cosmeticByHost.forEach { (host, sels) -> cosMap.put(host, JSONArray(sels)) }
        root.put("cosmeticByHost", cosMap)
        val excMap = JSONObject()
        cosmeticExceptionsByHost.forEach { (host, sels) -> excMap.put(host, JSONArray(sels.toList())) }
        root.put("cosmeticExcByHost", excMap)
        val scrArr = JSONArray()
        scriptlets.forEach { s ->
            scrArr.put(
                JSONObject()
                    .put("host", s.host)
                    .put("name", s.scriptletName)
                    .put("args", JSONArray(s.args))
            )
        }
        root.put("scriptlets", scrArr)
        return root.toString()
    }

    private fun encodeHostRules(map: Map<String, List<NetworkFilterRule>>): JSONObject {
        val obj = JSONObject()
        map.forEach { (host, rules) -> obj.put(host, encodeRuleList(rules)) }
        return obj
    }

    private fun encodeRuleList(rules: List<NetworkFilterRule>): JSONArray {
        val arr = JSONArray()
        rules.forEach { r ->
            val o = JSONObject()
            r.hostAnchor?.let { o.put("h", it) }
            r.pathContains?.let { o.put("p", it) }
            if (r.isException) o.put("e", true)
            if (r.thirdPartyOnly) o.put("t3", true)
            if (r.firstPartyOnly) o.put("t1", true)
            if (r.resourceTypes.isNotEmpty()) o.put("rt", JSONArray(r.resourceTypes.map { it.token }))
            if (r.includeDomains.isNotEmpty()) o.put("id", JSONArray(r.includeDomains.toList()))
            if (r.excludeDomains.isNotEmpty()) o.put("ed", JSONArray(r.excludeDomains.toList()))
            arr.put(o)
        }
        return arr
    }

    private fun matchesNetworkRule(
        rule: NetworkFilterRule,
        reqHost: String,
        docHost: String,
        lowerUrl: String,
        isThirdParty: Boolean,
        resourceType: FilterResourceType
    ): Boolean {
        if (rule.thirdPartyOnly && !isThirdParty) return false
        if (rule.firstPartyOnly && isThirdParty) return false
        if (rule.resourceTypes.isNotEmpty() && resourceType !in rule.resourceTypes) return false
        if (rule.includeDomains.isNotEmpty()) {
            if (docHost.isEmpty() || rule.includeDomains.none { LumaFilterEngine.hostMatches(docHost, it) }) {
                return false
            }
        }
        if (rule.excludeDomains.isNotEmpty() && docHost.isNotEmpty()) {
            if (rule.excludeDomains.any { LumaFilterEngine.hostMatches(docHost, it) }) {
                return false
            }
        }
        val path = rule.pathContains
        if (!path.isNullOrEmpty() && !lowerUrl.contains(path)) return false
        val anchor = rule.hostAnchor
        if (!anchor.isNullOrEmpty() && !LumaFilterEngine.hostMatches(reqHost, anchor)) return false
        return true
    }

    companion object {
        const val SNAPSHOT_VERSION = 1
        const val MAX_EXTENSION_HOST_EXPORT = 3000
        const val MAX_EXTENSION_GLOBAL_COSMETIC_EXPORT = 200

        fun fromJsonString(raw: String): CompiledFilterSnapshot? {
            return try {
                val root = JSONObject(raw)
                if (root.optInt("version", -1) != SNAPSHOT_VERSION) return null
                CompiledFilterSnapshot(
                    version = SNAPSHOT_VERSION,
                    compiledAtMs = root.optLong("compiledAtMs", 0L),
                    blockByHost = decodeHostRules(root.optJSONObject("blockByHost")),
                    allowByHost = decodeHostRules(root.optJSONObject("allowByHost")),
                    blockSubstrings = decodeRuleList(root.optJSONArray("blockSubstrings")),
                    allowSubstrings = decodeRuleList(root.optJSONArray("allowSubstrings")),
                    globalCosmeticSelectors = decodeStringList(root.optJSONArray("globalCosmetic")),
                    cosmeticByHost = decodeStringListMap(root.optJSONObject("cosmeticByHost")),
                    cosmeticExceptionsByHost = decodeStringSetMap(root.optJSONObject("cosmeticExcByHost")),
                    scriptlets = decodeScriptlets(root.optJSONArray("scriptlets"))
                )
            } catch (_: Throwable) {
                null
            }
        }

        private fun decodeHostRules(obj: JSONObject?): Map<String, List<NetworkFilterRule>> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, List<NetworkFilterRule>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val arr = obj.optJSONArray(key) ?: continue
                out[key] = decodeRuleList(arr)
            }
            return out
        }

        private fun decodeRuleList(arr: JSONArray?): List<NetworkFilterRule> {
            if (arr == null) return emptyList()
            val out = ArrayList<NetworkFilterRule>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val rtArr = o.optJSONArray("rt")
                val rts = mutableSetOf<FilterResourceType>()
                if (rtArr != null) {
                    for (j in 0 until rtArr.length()) {
                        FilterResourceType.fromOptionToken(rtArr.optString(j))?.let { rts.add(it) }
                    }
                }
                out.add(
                    NetworkFilterRule(
                        hostAnchor = o.optString("h").takeIf { it.isNotEmpty() },
                        pathContains = o.optString("p").takeIf { it.isNotEmpty() },
                        isException = o.optBoolean("e", false),
                        thirdPartyOnly = o.optBoolean("t3", false),
                        firstPartyOnly = o.optBoolean("t1", false),
                        resourceTypes = rts,
                        includeDomains = decodeStringList(o.optJSONArray("id")).toSet(),
                        excludeDomains = decodeStringList(o.optJSONArray("ed")).toSet()
                    )
                )
            }
            return out
        }

        private fun decodeStringList(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) {
                val s = arr.optString(i)
                if (s.isNotEmpty()) out.add(s)
            }
            return out
        }

        private fun decodeStringListMap(obj: JSONObject?): Map<String, List<String>> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, List<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = decodeStringList(obj.optJSONArray(k))
            }
            return out
        }

        private fun decodeStringSetMap(obj: JSONObject?): Map<String, Set<String>> {
            if (obj == null) return emptyMap()
            val out = LinkedHashMap<String, Set<String>>()
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                out[k] = decodeStringList(obj.optJSONArray(k)).toSet()
            }
            return out
        }

        private fun decodeScriptlets(arr: JSONArray?): List<ScriptletRule> {
            if (arr == null) return emptyList()
            val out = ArrayList<ScriptletRule>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val name = o.optString("name")
                if (name.isEmpty()) continue
                out.add(
                    ScriptletRule(
                        host = o.optString("host", ""),
                        scriptletName = name,
                        args = decodeStringList(o.optJSONArray("args"))
                    )
                )
            }
            return out
        }
    }
}

object FilterRefreshPolicy {
    const val DEFAULT_REFRESH_INTERVAL_MS = 24L * 60L * 60L * 1000L
    const val MAX_LIST_BYTES = 8 * 1024 * 1024

    fun isRefreshDue(lastUpdatedMs: Long, nowMs: Long, intervalMs: Long = DEFAULT_REFRESH_INTERVAL_MS): Boolean {
        if (lastUpdatedMs <= 0L) return true
        return (nowMs - lastUpdatedMs) >= intervalMs
    }

    fun isValidFilterListPayload(rawText: String): Boolean {
        val trimmed = rawText.trimStart()
        if (trimmed.length < 32) return false
        val lowerHead = trimmed.take(256).lowercase(Locale.US)
        if (lowerHead.startsWith("<!doctype html") || lowerHead.startsWith("<html")) return false
        return trimmed.startsWith("[Adblock") || trimmed.startsWith("!") || trimmed.lineSequence().count {
            val line = it.trim()
            line.isNotEmpty() && !line.startsWith("!") && !line.startsWith("[")
        } >= 10
    }
}

object LumaFilterEngine {

    const val MAX_HOST_RULES_PER_COMPILE = 25000
    const val MAX_SUBSTRING_RULES = 2500
    const val MAX_GLOBAL_COSMETIC_RULES = 1200

    /** Safe allowlisted scriptlet names executed without dynamic eval(). */
    val SAFE_SCRIPTLET_NAMES: Set<String> = setOf(
        "nobab",
        "noop-adsbygoogle",
        "nowoif",
        "set-constant",
        "abort-on-property-read"
    )

    val DEFAULT_SOURCES: List<FilterListSource> = listOf(
        FilterListSource(
            id = "luma_ads",
            displayName = "Luma Ad Shield",
            description = "Targeted ad, popup, overlay, and anti-adblock rules.",
            remoteUrl = "https://raw.githubusercontent.com/brave/adblock-lists/master/brave-lists/brave-specific.txt",
            assetPath = "adblock/luma_ads_starter.txt"
        ),
        FilterListSource(
            id = "easylist",
            displayName = "EasyList",
            description = "Primary community ad and banner blocking list.",
            remoteUrl = "https://easylist.to/easylist/easylist.txt",
            assetPath = "adblock/easylist_starter.txt"
        ),
        FilterListSource(
            id = "easyprivacy",
            displayName = "EasyPrivacy",
            description = "Blocks cross-site trackers, beacons, and analytics scripts.",
            remoteUrl = "https://easylist.to/easylist/easyprivacy.txt",
            assetPath = "adblock/easyprivacy_starter.txt"
        )
    )

    private val hostAnchorRegex = Regex("""^\|\|([a-z0-9.-]+\.[a-z]{2,})(?:\^|(/.*))?$""", RegexOption.IGNORE_CASE)
    private val mediaExtRegex = Regex("""\.(?:m3u8|mpd|ts|m4s|m4a|m4v|mp4|webm|mkv|aac|mp3|ogg|opus|vtt|srt)(?:\?|#|$)""", RegexOption.IGNORE_CASE)
    private val downloadExtRegex = Regex("""\.(?:apk|apks|xapk|zip|rar|7z|tar|gz|pdf|epub|docx?|xlsx?|pptx?|iso|dmg|exe|msi)(?:\?|#|$)""", RegexOption.IGNORE_CASE)
    private val youtubeAdPathRegex = Regex("""(?:/pagead/|/api/stats/ads|/youtubei/v1/player/ad_break|/ptracking|/pcs/activeview|/get_midroll_info)""", RegexOption.IGNORE_CASE)
    private val scriptletRegex = Regex("""^\+js\(\s*([a-z0-9_-]+)(?:\s*,\s*(.*))?\)$""", RegexOption.IGNORE_CASE)

    fun compileFromTexts(
        texts: List<String>,
        compiledAtMs: Long = System.currentTimeMillis()
    ): CompiledFilterSnapshot {
        val blockByHost = LinkedHashMap<String, MutableList<NetworkFilterRule>>()
        val allowByHost = LinkedHashMap<String, MutableList<NetworkFilterRule>>()
        val blockSubstrings = ArrayList<NetworkFilterRule>()
        val allowSubstrings = ArrayList<NetworkFilterRule>()
        val globalCosmetic = LinkedHashSet<String>()
        val cosmeticByHost = LinkedHashMap<String, MutableList<String>>()
        val cosmeticExcByHost = LinkedHashMap<String, MutableSet<String>>()
        val scriptlets = ArrayList<ScriptletRule>()
        var hostRuleCount = 0

        for (raw in texts) {
            raw.lineSequence().forEach { lineRaw ->
                val line = lineRaw.trim()
                if (line.isEmpty() || line.startsWith("!") || line.startsWith("[")) return@forEach

                // Scriptlet injection rules: example.com##+js(name, arg1)
                if (line.contains("##+js(")) {
                    val parts = line.split("##", limit = 2)
                    if (parts.size == 2) {
                        val match = scriptletRegex.matchEntire(parts[1].trim()) ?: return@forEach
                        val name = match.groupValues[1].lowercase(Locale.US)
                        if (name in SAFE_SCRIPTLET_NAMES) {
                            val argsRaw = match.groupValues.getOrNull(2).orEmpty()
                            val args = if (argsRaw.isBlank()) emptyList() else argsRaw.split(",").map { it.trim() }.filter { it.isNotEmpty() }
                            val domains = parts[0].split(",").map { it.trim().lowercase(Locale.US) }.filter { it.isNotEmpty() }
                            if (domains.isEmpty()) {
                                scriptlets.add(ScriptletRule(host = "", scriptletName = name, args = args))
                            } else {
                                domains.forEach { d -> scriptlets.add(ScriptletRule(host = d, scriptletName = name, args = args)) }
                            }
                        }
                    }
                    return@forEach
                }

                // Cosmetic exception rules: example.com#@#.selector
                if (line.contains("#@#")) {
                    val parts = line.split("#@#", limit = 2)
                    if (parts.size == 2) {
                        val sel = parts[1].trim()
                        if (isSafeCssSelector(sel)) {
                            parts[0].split(",").forEach { rawDom ->
                                val d = rawDom.trim().lowercase(Locale.US)
                                if (d.isNotEmpty() && !d.startsWith("~")) {
                                    cosmeticExcByHost.getOrPut(d) { LinkedHashSet() }.add(sel)
                                }
                            }
                        }
                    }
                    return@forEach
                }

                // Cosmetic hide rules: ##.selector or example.com##.selector
                if (line.contains("##")) {
                    val parts = line.split("##", limit = 2)
                    if (parts.size == 2) {
                        val sel = parts[1].trim()
                        if (!isSafeCssSelector(sel)) return@forEach
                        val domainPart = parts[0].trim()
                        if (domainPart.isEmpty()) {
                            if (globalCosmetic.size < MAX_GLOBAL_COSMETIC_RULES) {
                                globalCosmetic.add(sel)
                            }
                        } else {
                            domainPart.split(",").forEach { rawDom ->
                                val d = rawDom.trim().lowercase(Locale.US)
                                if (d.isNotEmpty() && !d.startsWith("~")) {
                                    val list = cosmeticByHost.getOrPut(d) { ArrayList() }
                                    if (list.size < 40 && sel !in list) list.add(sel)
                                }
                            }
                        }
                    }
                    return@forEach
                }

                // Skip extended procedural / HTML filters we don't execute safely.
                if (line.contains("#?#") || line.contains("#$#") || line.contains("$$")) return@forEach

                // Network filter rules.
                val parsed = parseNetworkRule(line) ?: return@forEach
                if (parsed.hostAnchor != null) {
                    if (!parsed.isException && hostRuleCount >= MAX_HOST_RULES_PER_COMPILE) return@forEach
                    val target = if (parsed.isException) allowByHost else blockByHost
                    val bucket = target.getOrPut(parsed.hostAnchor) { ArrayList() }
                    bucket.add(parsed)
                    if (!parsed.isException) hostRuleCount++
                } else if (!parsed.pathContains.isNullOrEmpty()) {
                    val target = if (parsed.isException) allowSubstrings else blockSubstrings
                    if (target.size < MAX_SUBSTRING_RULES) {
                        target.add(parsed)
                    }
                }
            }
        }

        return CompiledFilterSnapshot(
            compiledAtMs = compiledAtMs,
            blockByHost = blockByHost,
            allowByHost = allowByHost,
            blockSubstrings = blockSubstrings,
            allowSubstrings = allowSubstrings,
            globalCosmeticSelectors = globalCosmetic.toList(),
            cosmeticByHost = cosmeticByHost,
            cosmeticExceptionsByHost = cosmeticExcByHost,
            scriptlets = scriptlets
        )
    }

    internal fun parseNetworkRule(rawLine: String): NetworkFilterRule? {
        var line = rawLine.trim()
        if (line.isEmpty()) return null
        val isException = line.startsWith("@@")
        if (isException) line = line.removePrefix("@@").trim()

        // Split pattern and options on the last unescaped '$'.
        val optIdx = line.lastIndexOf('$')
        val patternPart: String
        val optionsPart: String
        if (optIdx > 0 && !line.startsWith("/")) {
            patternPart = line.substring(0, optIdx).trim()
            optionsPart = line.substring(optIdx + 1).trim()
        } else {
            patternPart = line
            optionsPart = ""
        }

        // Skip raw regex rules (/.../) to avoid ReDoS risk in hot request paths.
        if (patternPart.length >= 2 && patternPart.startsWith("/") && patternPart.endsWith("/") && optionsPart.isEmpty()) {
            return null
        }

        var thirdPartyOnly = false
        var firstPartyOnly = false
        val resourceTypes = mutableSetOf<FilterResourceType>()
        val includeDomains = mutableSetOf<String>()
        val excludeDomains = mutableSetOf<String>()

        if (optionsPart.isNotEmpty()) {
            optionsPart.split(",").forEach { rawOpt ->
                val opt = rawOpt.trim().lowercase(Locale.US)
                if (opt.isEmpty()) return@forEach
                when {
                    opt == "third-party" || opt == "3p" -> thirdPartyOnly = true
                    opt == "~third-party" || opt == "first-party" || opt == "1p" -> firstPartyOnly = true
                    opt.startsWith("domain=") -> {
                        opt.removePrefix("domain=").split("|").forEach { dRaw ->
                            val d = dRaw.trim()
                            if (d.startsWith("~") && d.length > 1) excludeDomains.add(d.removePrefix("~"))
                            else if (d.isNotEmpty()) includeDomains.add(d)
                        }
                    }
                    !opt.startsWith("~") -> {
                        FilterResourceType.fromOptionToken(opt)?.let { resourceTypes.add(it) }
                    }
                }
            }
        }

        val cleanedPattern = patternPart.removeSuffix("^")
        val anchorMatch = hostAnchorRegex.matchEntire(cleanedPattern)
        return if (anchorMatch != null) {
            val host = anchorMatch.groupValues[1].lowercase(Locale.US)
            val path = anchorMatch.groupValues.getOrNull(2).orEmpty()
                .removeSuffix("^")
                .removeSuffix("*")
                .lowercase(Locale.US)
                .takeIf { it.isNotEmpty() }
            NetworkFilterRule(
                hostAnchor = host,
                pathContains = path,
                isException = isException,
                thirdPartyOnly = thirdPartyOnly,
                firstPartyOnly = firstPartyOnly,
                resourceTypes = resourceTypes,
                includeDomains = includeDomains,
                excludeDomains = excludeDomains
            )
        } else if (cleanedPattern.length >= 4 && !cleanedPattern.startsWith("||")) {
            val plainPath = cleanedPattern
                .replace("*", "")
                .replace("^", "")
                .lowercase(Locale.US)
                .trim()
            if (plainPath.length < 4) return null
            NetworkFilterRule(
                hostAnchor = null,
                pathContains = plainPath,
                isException = isException,
                thirdPartyOnly = thirdPartyOnly,
                firstPartyOnly = firstPartyOnly,
                resourceTypes = resourceTypes,
                includeDomains = includeDomains,
                excludeDomains = excludeDomains
            )
        } else {
            null
        }
    }

    internal fun isSafeCssSelector(selector: String): Boolean {
        if (selector.isBlank() || selector.length > 180) return false
        if (selector.contains("{") || selector.contains("}") || selector.contains("<") || selector.contains(";")) return false
        return true
    }

    internal fun extractHost(urlOrHost: String): String {
        val trimmed = urlOrHost.trim().lowercase(Locale.US)
        if (trimmed.isEmpty()) return ""
        return try {
            if ("://" in trimmed) URI(trimmed).host?.lowercase(Locale.US).orEmpty().trimEnd('.')
            else trimmed.substringBefore('/').substringBefore(':').substringBefore('?').trimEnd('.')
        } catch (_: Throwable) {
            ""
        }
    }

    internal fun hostMatches(host: String, ruleHost: String): Boolean {
        return host == ruleHost || host.endsWith(".$ruleHost")
    }

    internal fun isSameSite(a: String, b: String): Boolean {
        if (a == b) return true
        val startA = registrableStartIndex(a)
        val startB = registrableStartIndex(b)
        if (startA < 0 || startB < 0) return false
        val lenA = a.length - startA
        val lenB = b.length - startB
        if (lenA != lenB) return false
        return a.regionMatches(startA, b, startB, lenA, ignoreCase = false)
    }

    private fun registrableStartIndex(host: String): Int {
        val lastDot = host.lastIndexOf('.')
        if (lastDot <= 0 || lastDot == host.lastIndex) return -1
        val prevDot = host.lastIndexOf('.', lastDot - 1)
        return if (prevDot >= 0) prevDot + 1 else 0
    }

    internal inline fun forEachHostSuffix(host: String, block: (String) -> Unit) {
        var current = host
        while (current.isNotEmpty()) {
            block(current)
            val dot = current.indexOf('.')
            if (dot == -1 || dot == current.lastIndex) break
            current = current.substring(dot + 1)
        }
    }

    internal fun isProtectedMediaOrDownload(lowerUrl: String, reqHost: String): Boolean {
        if (GoogleDomainPolicy.isKnownAdOrTrackerHost(reqHost)) return false
        if (youtubeAdPathRegex.containsMatchIn(lowerUrl)) return false
        if (YouTubeMusicPolicy.isProtectedYouTubeMusicApiPath(lowerUrl)) return true
        if (lowerUrl.contains("/videoplayback") || mediaExtRegex.containsMatchIn(lowerUrl)) return true
        if (downloadExtRegex.containsMatchIn(lowerUrl)) return true
        return false
    }

    internal fun isYoutubeAdPath(lowerUrl: String): Boolean = youtubeAdPathRegex.containsMatchIn(lowerUrl)
}
