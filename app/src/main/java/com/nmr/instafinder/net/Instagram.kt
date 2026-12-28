package com.nmr.instafinder.net

import com.nmr.instafinder.data.Profile
import org.json.JSONArray
import org.json.JSONObject

class IgException(val kind: Kind, message: String) : Exception(message) {
    enum class Kind { LOGIN, RATE_LIMIT, NOT_FOUND, OTHER }
}

data class FoundUser(val username: String, val fullName: String = "")
data class FoundPlace(val id: String, val name: String)
data class TopSearch(val users: List<FoundUser>, val places: List<FoundPlace>)

/**
 * Talks to Instagram's own web endpoints (the same ones instagram.com uses in a browser).
 * Works logged out for profiles; hashtags, location pages and "following" lists need the spare-account cookie.
 */
class Instagram(private val cookie: String) {
    private val loggedIn = cookie.contains("sessionid=")

    private fun headers(): Map<String, String> {
        val h = mutableMapOf(
            "x-ig-app-id" to "936619743392459",
            "x-requested-with" to "XMLHttpRequest",
            "Accept" to "*/*",
            "Referer" to "https://www.instagram.com/",
            "Origin" to "https://www.instagram.com",
        )
        if (loggedIn) {
            h["Cookie"] = cookie
            Regex("csrftoken=([^;]+)").find(cookie)?.groupValues?.get(1)?.let { h["x-csrftoken"] = it }
        }
        return h
    }

    private fun json(url: String): JSONObject {
        val r = Http.get(url, headers())
        val body = r.body.trim()
        val looksJson = body.startsWith("{")
        val msg = if (looksJson) runCatching { JSONObject(body).optString("message") }.getOrDefault("") else ""
        when {
            r.code == 429 || msg.contains("wait a few minutes", true) ->
                throw IgException(IgException.Kind.RATE_LIMIT, "Instagram is limiting requests right now")
            r.code == 401 || r.code == 403 || msg.contains("login", true) ||
                (looksJson && runCatching { JSONObject(body).optBoolean("require_login") }.getOrDefault(false)) ->
                throw IgException(
                    IgException.Kind.LOGIN,
                    if (loggedIn) "Instagram rejected the login (log in again in Settings)" else "Instagram wants a login for this"
                )
            r.code == 404 -> throw IgException(IgException.Kind.NOT_FOUND, "not found")
            !looksJson -> throw IgException(
                if (body.contains("login", true)) IgException.Kind.LOGIN else IgException.Kind.OTHER,
                "Instagram sent a web page instead of data (HTTP ${r.code})"
            )
            r.code !in 200..299 -> throw IgException(IgException.Kind.OTHER, "HTTP ${r.code}: ${msg.ifBlank { body.take(120) }}")
        }
        return JSONObject(body)
    }

    // ------------------------------------------------------------------ profile
    fun profile(username: String): Profile {
        val o = json("https://www.instagram.com/api/v1/users/web_profile_info/?username=${Http.enc(username)}")
        val u = o.optJSONObject("data")?.optJSONObject("user")
            ?: throw IgException(IgException.Kind.NOT_FOUND, "account not found")

        val media = u.optJSONObject("edge_owner_to_timeline_media")
        val edges = media?.optJSONArray("edges") ?: JSONArray()
        val captions = mutableListOf<String>()
        val locs = mutableListOf<String>()
        var last = 0L
        for (i in 0 until edges.length()) {
            val n = edges.optJSONObject(i)?.optJSONObject("node") ?: continue
            last = maxOf(last, n.optLong("taken_at_timestamp") * 1000)
            n.optJSONObject("edge_media_to_caption")?.optJSONArray("edges")?.optJSONObject(0)
                ?.optJSONObject("node")?.optString("text")?.takeIf { it.isNotBlank() }
                ?.let { captions += it.take(700) }
            n.optJSONObject("location")?.optString("name")?.takeIf { it.isNotBlank() }?.let { locs += it }
        }

        var link = u.optString("external_url").takeIf { it != "null" } ?: ""
        if (link.isBlank()) {
            val bl = u.optJSONArray("bio_links")
            if (bl != null && bl.length() > 0) link = bl.optJSONObject(0)?.optString("url") ?: ""
        }
        val city = runCatching {
            val addr = u.optString("business_address_json")
            if (addr.startsWith("{")) JSONObject(addr).optString("city_name").takeIf { it != "null" } ?: "" else ""
        }.getOrDefault("")
        val bio = u.optString("biography")
        val email = u.optString("business_email").takeIf { it.isNotBlank() && it != "null" }
            ?: EMAIL.find(bio)?.value ?: captions.firstNotNullOfOrNull { EMAIL.find(it)?.value } ?: ""

        return Profile(
            username = u.optString("username", username),
            userId = u.optString("id"),
            fullName = u.optString("full_name"),
            bio = bio,
            followers = u.optJSONObject("edge_followed_by")?.optInt("count") ?: 0,
            following = u.optJSONObject("edge_follow")?.optInt("count") ?: 0,
            posts = media?.optInt("count") ?: 0,
            isPrivate = u.optBoolean("is_private"),
            isVerified = u.optBoolean("is_verified"),
            isBusiness = u.optBoolean("is_business_account") || u.optBoolean("is_professional_account"),
            category = listOf(u.optString("category_name"), u.optString("business_category_name"))
                .firstOrNull { it.isNotBlank() && it != "null" } ?: "",
            externalUrl = link,
            email = email,
            phone = u.optString("business_phone_number").takeIf { it != "null" } ?: "",
            city = city,
            picUrl = u.optString("profile_pic_url_hd").ifBlank { u.optString("profile_pic_url") },
            lastPostAt = last,
            captions = captions,
            postLocations = locs,
        )
    }

    // ------------------------------------------------------------------ discovery
    fun topSearch(query: String): TopSearch {
        val q = Http.enc(query)
        val o = runCatching { json("https://www.instagram.com/web/search/topsearch/?context=blended&query=$q&include_reel=false") }
            .recoverCatching { e ->
                if (e is IgException && e.kind == IgException.Kind.RATE_LIMIT) throw e
                json("https://www.instagram.com/api/v1/web/search/topsearch/?context=blended&query=$q&include_reel=false")
            }.getOrThrow()
        val users = mutableListOf<FoundUser>()
        o.optJSONArray("users")?.let { arr ->
            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i)?.optJSONObject("user") ?: continue
                val name = u.optString("username")
                if (name.isNotBlank()) users += FoundUser(name, u.optString("full_name"))
            }
        }
        val places = mutableListOf<FoundPlace>()
        o.optJSONArray("places")?.let { arr ->
            for (i in 0 until arr.length()) {
                val p = arr.optJSONObject(i)?.optJSONObject("place") ?: continue
                val loc = p.optJSONObject("location") ?: continue
                val id = loc.optString("pk").ifBlank { loc.optString("facebook_places_id") }
                if (id.isNotBlank() && id != "0") places += FoundPlace(id, p.optString("title").ifBlank { loc.optString("name") })
            }
        }
        return TopSearch(users, places)
    }

    fun hashtag(tag: String): List<FoundUser> =
        collectUsers(json("https://www.instagram.com/api/v1/tags/web_info/?tag_name=${Http.enc(tag)}"))

    fun location(id: String): List<FoundUser> =
        collectUsers(json("https://www.instagram.com/api/v1/locations/web_info/?location_id=${Http.enc(id)}&show_nearby=false"))

    /** Accounts a seed account follows (needs login). */
    fun following(userId: String, max: Int): List<FoundUser> {
        val out = mutableListOf<FoundUser>()
        var next = ""
        while (out.size < max) {
            val o = json(
                "https://www.instagram.com/api/v1/friendships/$userId/following/?count=50" +
                    if (next.isNotBlank()) "&max_id=${Http.enc(next)}" else ""
            )
            val arr = o.optJSONArray("users") ?: break
            for (i in 0 until arr.length()) {
                val u = arr.optJSONObject(i) ?: continue
                out += FoundUser(u.optString("username"), u.optString("full_name"))
            }
            next = o.optString("next_max_id").takeIf { it != "null" } ?: ""
            if (next.isBlank() || arr.length() == 0) break
            Thread.sleep(2500)
        }
        return out.filter { it.username.isNotBlank() }.take(max)
    }

    /** Finds every user object anywhere in a response (robust to Instagram reshuffling its JSON). */
    private fun collectUsers(root: Any?): List<FoundUser> {
        val out = LinkedHashMap<String, FoundUser>()
        fun walk(x: Any?) {
            when (x) {
                is JSONObject -> {
                    val name = x.optString("username")
                    if (name.isNotBlank() && (x.has("pk") || x.has("id") || x.has("full_name") || x.has("profile_pic_url"))) {
                        out.putIfAbsent(name.lowercase(), FoundUser(name, x.optString("full_name")))
                    }
                    x.keys().forEach { walk(x.opt(it)) }
                }
                is JSONArray -> for (i in 0 until x.length()) walk(x.opt(i))
            }
        }
        walk(root)
        return out.values.toList()
    }

    companion object {
        val EMAIL = Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}")

        /** Pulls the numeric ID out of a location page URL like instagram.com/explore/locations/213131048/dubai/. */
        fun locationId(s: String): String? = Regex("(\\d{4,})").find(s)?.groupValues?.get(1)
    }
}
