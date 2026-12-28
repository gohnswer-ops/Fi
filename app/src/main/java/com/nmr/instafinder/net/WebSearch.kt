package com.nmr.instafinder.net

import android.util.Base64
import java.net.URLDecoder

data class WebHit(val username: String, val snippet: String, val followers: Int?)

/**
 * Free web search for Instagram profiles: DuckDuckGo (HTML version) first, Bing for more pages.
 * Search results often include the bio and follower count, which lets us skip obvious misses
 * before touching Instagram at all.
 */
object WebSearch {
    private val RESERVED = setOf(
        "p", "reel", "reels", "explore", "stories", "tv", "accounts", "about", "developer", "legal", "direct",
        "web", "emails", "challenge", "privacy", "terms", "session", "login", "signup", "directory", "lite",
        "popular", "topics", "ar", "music", "help", "api", "static", "graphql", "oauth", "press", "blog",
    )
    private val IG_URL = Regex("instagram\\.com/([A-Za-z0-9_.]{1,30})(?=[/?#\"'&<\\s]|$)", RegexOption.IGNORE_CASE)
    private val IG_CITE = Regex("instagram\\.com\\s*(?:›|&#8250;|&rsaquo;)\\s*([A-Za-z0-9_.]{1,30})", RegexOption.IGNORE_CASE)
    private val BING_U = Regex("[?&]u=a1([A-Za-z0-9_\\-]+)")
    private val FOLLOWERS = Regex("([\\d][\\d.,]*)\\s*([KkMm])?\\+?\\s*[Ff]ollowers")

    class Blocked(msg: String) : Exception(msg)

    fun username(raw: String?): String? {
        val u = raw?.trim()?.trimEnd('.')?.lowercase() ?: return null
        if (u.isBlank() || u in RESERVED || u.all { it.isDigit() }) return null
        return u
    }

    fun followers(text: String): Int? {
        val m = FOLLOWERS.find(text) ?: return null
        val num = m.groupValues[1].replace(",", "").toDoubleOrNull() ?: return null
        val mult = when (m.groupValues[2].lowercase()) { "k" -> 1_000; "m" -> 1_000_000; else -> 1 }
        return (num * mult).toInt()
    }

    fun duckduckgo(query: String): List<WebHit> {
        val r = Http.get("https://html.duckduckgo.com/html/?q=${Http.enc(query)}&kl=wt-wt")
        if (r.code == 202 || r.body.contains("anomaly-modal", true)) throw Blocked("DuckDuckGo is asking for a captcha")
        if (r.code !in 200..299) throw Blocked("DuckDuckGo HTTP ${r.code}")
        return parse(r.body, "class=\"result ")
    }

    fun bing(query: String, page: Int): List<WebHit> {
        val first = page * 50 + 1
        val r = Http.get("https://www.bing.com/search?q=${Http.enc(query)}&count=50&first=$first&setlang=en&cc=US")
        if (r.code !in 200..299) throw Blocked("Bing HTTP ${r.code}")
        if (r.body.contains("b_captcha", true) || r.body.contains("/challenge/", true)) throw Blocked("Bing is asking for a captcha")
        return parse(r.body, "<li class=\"b_algo")
    }

    private fun parse(html: String, blockMarker: String): List<WebHit> {
        val out = LinkedHashMap<String, WebHit>()
        val blocks = html.split(blockMarker).drop(1)
        for (b in blocks) {
            val user = findUser(b) ?: continue
            if (user in out) continue
            val text = strip(b.substringAfter(">")).take(500)
            out[user] = WebHit(user, text, followers(text))
        }
        if (out.isEmpty()) {
            // Layout changed: fall back to scanning the whole page.
            findAllUsers(html).forEach { out.putIfAbsent(it, WebHit(it, "", null)) }
        }
        return out.values.toList()
    }

    private fun findUser(block: String): String? = findAllUsers(block).firstOrNull()

    private fun findAllUsers(s: String): List<String> {
        val decoded = runCatching { URLDecoder.decode(s.replace("&amp;", "&").replace("+", "%2B"), "UTF-8") }.getOrDefault(s)
        val found = mutableListOf<String>()
        IG_URL.findAll(decoded).forEach { m -> username(m.groupValues[1])?.let { found += it } }
        BING_U.findAll(s).forEach { m ->
            runCatching {
                val url = String(Base64.decode(m.groupValues[1], Base64.URL_SAFE or Base64.NO_PADDING or Base64.NO_WRAP))
                IG_URL.find(url)?.let { username(it.groupValues[1])?.let { u -> found += u } }
            }
        }
        IG_CITE.findAll(s).forEach { m -> username(m.groupValues[1])?.let { found += it } }
        return found.distinct()
    }

    private fun strip(html: String): String = html
        .replace(Regex("<script[\\s\\S]*?</script>"), " ")
        .replace(Regex("<[^>]+>"), " ")
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&#x27;", "'")
        .replace("&lt;", "<").replace("&gt;", ">").replace("&nbsp;", " ").replace("&#183;", "·")
        .replace(Regex("\\s+"), " ")
        .trim()
}
