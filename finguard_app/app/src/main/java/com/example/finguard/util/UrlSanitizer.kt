package com.example.finguard.util

import java.net.URI

/**
 * Canonicalizes URLs for **safe scanning**: produces a version of a URL that
 * keeps everything Google Safe Browsing needs to detect a threat (scheme, host,
 * and path) while removing personally identifiable information (PII) so we never
 * transmit or cache a user's private data.
 *
 * ## Why this exists (Layer 4 bug fix)
 * ASE Layer 4 used to scan only the *domain*. That meant a malicious URL on a
 * shared-hosting domain — e.g. `https://testsafebrowsing.appspot.com/s/malware.html`
 * — was whitelisted because `appspot.com` is a "trusted" domain, and its dangerous
 * *path* was never checked. Layer 4 now scans the full URL via [sanitizeForScan],
 * and only bare domains (see [isBareDomain]) get the trusted-domain fast path.
 *
 * ## What gets removed
 *  - **Query string** (`?a=b&email=...`) and **fragment** (`#...`) — the most
 *    common PII carriers (emails, phone numbers, session tokens, `utm_*`).
 *  - **User-info** (`https://user:pass@host/…`).
 *  - **PII-looking tokens inside the path** — email addresses, 10+ digit runs
 *    (phone/Aadhaar/account/card), and long opaque tokens — replaced with `REDACTED`.
 *
 * What is kept: scheme, host (+ port), and the structural path (e.g. `/s/malware.html`).
 */
object UrlSanitizer {

    private val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")
    private val LONG_DIGITS = Regex("\\d{10,}")                 // phone / Aadhaar / account / card
    private val LONG_TOKEN = Regex("[A-Za-z0-9_-]{24,}")        // session ids / opaque tokens
    private val HEX_TOKEN = Regex("[A-Fa-f0-9]{16,}")           // hashes / api tokens

    /**
     * Returns a PII-free `scheme://host[:port]/path` string suitable for sending to
     * Safe Browsing and for caching. Query and fragment are dropped entirely.
     */
    fun sanitizeForScan(rawUrl: String): String {
        val withScheme = ensureScheme(rawUrl.trim())
        return try {
            val uri = URI(withScheme)
            val scheme = (uri.scheme ?: "http").lowercase()
            val host = uri.host?.lowercase()
                ?: return fallbackSanitize(withScheme)   // malformed authority
            val portPart = if (uri.port != -1) ":${uri.port}" else ""
            val path = redactPathPii(uri.rawPath ?: "")
            "$scheme://$host$portPart$path"
        } catch (e: Exception) {
            fallbackSanitize(withScheme)
        }
    }

    /**
     * True when the URL is just a domain (no meaningful path or query), e.g.
     * `https://sbi.co.in` or `https://sbi.co.in/`. Only these are eligible for the
     * trusted-domain whitelist fast path; anything with a path/query is fully scanned.
     */
    fun isBareDomain(rawUrl: String): Boolean {
        val withScheme = ensureScheme(rawUrl.trim())
        return try {
            val uri = URI(withScheme)
            val path = uri.rawPath ?: ""
            (path.isEmpty() || path == "/") && uri.rawQuery.isNullOrEmpty() && uri.rawFragment.isNullOrEmpty()
        } catch (e: Exception) {
            // If we can't parse it, assume it's NOT bare so it gets fully scanned.
            false
        }
    }

    /** Host of a URL, lowercased, or "unknown". */
    fun host(rawUrl: String): String = try {
        URI(ensureScheme(rawUrl.trim())).host?.lowercase() ?: "unknown"
    } catch (e: Exception) { "unknown" }

    // ── internals ───────────────────────────────────────────────────────────

    private fun ensureScheme(u: String): String =
        if (u.startsWith("http://", true) || u.startsWith("https://", true)) u else "https://$u"

    private fun redactPathPii(path: String): String {
        if (path.isEmpty()) return path
        return path
            .replace(EMAIL, "REDACTED")
            .replace(LONG_DIGITS, "REDACTED")
            .replace(HEX_TOKEN, "REDACTED")
            .replace(LONG_TOKEN, "REDACTED")
    }

    /** String-only fallback when URI parsing fails: cut at ? and #, drop userinfo. */
    private fun fallbackSanitize(u: String): String {
        var s = u.substringBefore('?').substringBefore('#')
        val schemeSep = s.indexOf("://")
        if (schemeSep != -1) {
            val scheme = s.substring(0, schemeSep + 3)
            var rest = s.substring(schemeSep + 3)
            val at = rest.indexOf('@')
            val slash = rest.indexOf('/')
            if (at != -1 && (slash == -1 || at < slash)) rest = rest.substring(at + 1)
            s = scheme + rest
        }
        return redactPathPii(s)
    }
}
