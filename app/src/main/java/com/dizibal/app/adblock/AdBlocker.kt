package com.dizibal.app.adblock

import java.util.concurrent.atomic.AtomicLong

/**
 * Fast, in-memory request filter for the DiziBal WebView.
 *
 * Design goals:
 * - Never block the site's own documents or media (HLS, M3U8, MP4, subtitles, images, JS, CSS).
 * - Block requests to known ad / tracker domains loaded from filter lists.
 * - Block the site's own ad delivery and ad click paths (/e/... and /reklam/izlenim).
 * - No regular expressions at request time. Host suffix lookup walks at most 4-5 labels.
 *
 * The class has no Android dependencies so it can be unit-tested on the JVM.
 */
class AdBlocker {

    // Immutable snapshots swapped atomically: request filtering reads without locks.
    @Volatile
    private var blockHosts: Set<String> = emptySet()
    @Volatile
    private var allowHosts: Set<String> = emptySet()

    @Volatile
    var enabled: Boolean = true

    val blockedCount = AtomicLong(0)

    data class ParsedRules(val block: Set<String>, val allow: Set<String>)

    @Synchronized
    fun setRules(block: Collection<String>, allow: Collection<String>) {
        blockHosts = HashSet(block)
        allowHosts = HashSet(allow)
    }

    @Synchronized
    fun mergeRules(parsed: ParsedRules) {
        val mergedBlock = HashSet(blockHosts)
        mergedBlock.addAll(parsed.block)
        blockHosts = mergedBlock
        val mergedAllow = HashSet(allowHosts)
        mergedAllow.addAll(parsed.allow)
        allowHosts = mergedAllow
    }

    fun ruleCount(): Int = blockHosts.size

    /**
     * Returns true when the URL must be blocked.
     * Main frame documents are never blocked here; navigation is checked separately.
     */
    fun shouldBlock(url: String, isMainFrame: Boolean): Boolean {
        if (!enabled || isMainFrame) return false
        val scheme = schemeOf(url)
        if (scheme != "http" && scheme != "https") return false
        val host = hostOf(url) ?: return false
        val path = pathOf(url)

        if (isSiteHost(host)) {
            // First-party ad endpoints used by the site's own player.
            // Content endpoints (/video/, /storage/, /build/, /api/) are never touched.
            val blocked = path.startsWith("/e/") || path == "/reklam/izlenim"
            if (blocked) blockedCount.incrementAndGet()
            return blocked
        }

        if (isHostBlocked(host)) {
            blockedCount.incrementAndGet()
            return true
        }
        return false
    }

    fun isHostBlocked(hostRaw: String): Boolean {
        val host = normalizeHost(hostRaw) ?: return false
        if (isSiteHost(host)) return false
        if (allowMatch(host)) return false
        return blockMatch(host)
    }

    private fun allowMatch(host: String): Boolean {
        val set = allowHosts
        if (set.isEmpty()) return false
        var h = host
        while (true) {
            if (set.contains(h)) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
            if (!h.contains('.')) return set.contains(h)
        }
    }

    private fun blockMatch(host: String): Boolean {
        val set = blockHosts
        if (set.isEmpty()) return false
        var h = host
        while (true) {
            if (set.contains(h)) return true
            val dot = h.indexOf('.')
            if (dot < 0) return false
            h = h.substring(dot + 1)
            if (!h.contains('.')) return set.contains(h)
        }
    }

    companion object {
        const val SITE_HOST = "dizibal.org"

        fun isSiteHost(host: String): Boolean {
            val h = host.lowercase()
            return h == SITE_HOST || h.endsWith(".$SITE_HOST")
        }

        fun schemeOf(url: String): String? {
            val i = url.indexOf("://")
            if (i <= 0) return null
            return url.substring(0, i).lowercase()
        }

        fun hostOf(url: String): String? {
            val i = url.indexOf("://")
            if (i <= 0) return null
            var start = i + 3
            var end = url.length
            for (k in start until url.length) {
                val c = url[k]
                if (c == '/' || c == '?' || c == '#') {
                    end = k
                    break
                }
            }
            var authority = url.substring(start, end)
            val at = authority.lastIndexOf('@')
            if (at >= 0) authority = authority.substring(at + 1)
            val colon = authority.lastIndexOf(':')
            if (colon >= 0 && authority.indexOf(']') < colon) authority = authority.substring(0, colon)
            return normalizeHost(authority)
        }

        fun pathOf(url: String): String {
            val i = url.indexOf("://")
            if (i <= 0) return "/"
            var start = i + 3
            var pathStart = -1
            for (k in start until url.length) {
                val c = url[k]
                if (c == '/') {
                    pathStart = k
                    break
                } else if (c == '?' || c == '#') {
                    return "/"
                }
            }
            if (pathStart < 0) return "/"
            var end = url.length
            for (k in pathStart until url.length) {
                val c = url[k]
                if (c == '?' || c == '#') {
                    end = k
                    break
                }
            }
            return url.substring(pathStart, end)
        }

        fun normalizeHost(raw: String): String? {
            var h = raw.trim().lowercase().trim('.')
            if (h.isEmpty()) return null
            if (h.contains('/') || h.contains(' ') || h.contains('\\')) return null
            if (h.startsWith("[") || h.contains(":")) return null
            return h
        }

        /**
         * Parses hosts-format lists (0.0.0.0 domain) and domain-only Adblock Plus rules
         * (||domain^). Cosmetic rules, regex rules and element hiding rules are ignored
         * so page layout and player scripts keep working.
         */
        fun parseRules(text: String): ParsedRules {
            val block = HashSet<String>(4096)
            val allow = HashSet<String>(128)

            for (raw in text.lineSequence()) {
                var line = raw.trim()
                if (line.isEmpty()) continue
                val first = line[0]
                if (first == '!' || first == '#' || first == '[' || first == ';') continue
                // Keep only hosts-style IP prefixes intact; strip inline comments for hosts lines.
                if (first == '0' && (line.startsWith("0.0.0.0 ") || line.startsWith("0.0.0.0\t"))) {
                    val end = line.indexOf('#')
                    if (end >= 0) line = line.substring(0, end).trim()
                    var idx = 7
                    while (idx < line.length) {
                        while (idx < line.length && line[idx].isWhitespace()) idx++
                        val start = idx
                        while (idx < line.length && !line[idx].isWhitespace()) idx++
                        if (idx > start) addHost(block, line.substring(start, idx))
                    }
                    continue
                }
                if (line.startsWith("127.0.0.1 ") || line.startsWith("127.0.0.1\t") ||
                    line.startsWith("::1 ") || line.startsWith(":: ")
                ) {
                    val end = line.indexOf('#')
                    if (end >= 0) line = line.substring(0, end).trim()
                    val tokens = line.split(' ', '\t')
                    for (t in tokens.drop(1)) addHost(block, t)
                    continue
                }
                if (line.startsWith("@@||")) {
                    val host = domainFromAbpRule(line.substring(4), allowRule = true) ?: continue
                    allow.add(host)
                    continue
                }
                if (line.startsWith("||")) {
                    val host = domainFromAbpRule(line.substring(2), allowRule = false) ?: continue
                    block.add(host)
                    continue
                }
                // Plain domain list entries (one hostname per line).
                if (!line.contains(' ') && !line.contains('\t') && !line.contains('|') &&
                    !line.contains('/') && !line.contains('^') && !line.contains('$') &&
                    !line.contains('#') && !line.contains('@')
                ) {
                    addHost(block, line)
                }
            }
            return ParsedRules(block, allow)
        }

        private fun addHost(target: MutableSet<String>, raw: String) {
            val h = normalizeHost(raw) ?: return
            if (!isValidDomain(h)) return
            if (h == "localhost" || h == "localhost.localdomain" || h == "local" ||
                h == "broadcasthost" || h == "ip6-localhost" || h == "ip6-loopback"
            ) return
            target.add(h)
        }

        private fun domainFromAbpRule(rule: String, allowRule: Boolean): String? {
            if (rule.isEmpty()) return null
            // Options are allowed only when they do not narrow the rule to specific resource
            // types or pages; domain-only rules are safe for WebView request filtering.
            val dollar = rule.indexOf('$')
            if (dollar >= 0) {
                val options = rule.substring(dollar + 1)
                val ok = options.split(',').all {
                    val o = it.trim().lowercase()
                    o.isEmpty() || o == "third-party" || o == "3p" || o == "all" || o == "popup"
                }
                if (!ok) return null
            }
            val body = if (dollar >= 0) rule.substring(0, dollar) else rule
            var end = body.length
            for (k in body.indices) {
                val c = body[k]
                if (c == '^' || c == '/' || c == '?' || c == '#') {
                    end = k
                    break
                }
            }
            val host = normalizeHost(body.substring(0, end)) ?: return null
            if (!isValidDomain(host)) return null
            if (!allowRule && host.isEmpty()) return null
            return host
        }

        fun isValidDomain(host: String): Boolean {
            if (host.length < 3 || host.length > 253) return false
            if (!host.contains('.')) return false
            if (host.startsWith('.') || host.endsWith('.') || host.startsWith('-') || host.endsWith('-')) return false
            if (host.contains("..")) return false
            var hasLetter = false
            for (c in host) {
                val ok = (c in 'a'..'z') || (c in '0'..'9') || c == '-' || c == '.'
                if (!ok) return false
                if (c in 'a'..'z') hasLetter = true
            }
            if (!hasLetter) return false
            // Reject single-label TLD-only rules and numeric TLDs.
            val tld = host.substringAfterLast('.')
            if (tld.isEmpty() || tld.all { it.isDigit() }) return false
            if (tld.length < 2) return false
            return true
        }
    }
}
