package com.nmr.instafinder.logic

import com.nmr.instafinder.data.Profile
import com.nmr.instafinder.data.Search
import com.nmr.instafinder.data.items

data class Verdict(val ok: Boolean, val notes: List<String>)

/** All the non-AI filters of a search, applied to one fetched profile. */
object Filters {
    fun contains(text: String, term: String): Boolean {
        val t = term.trim().lowercase()
        if (t.isEmpty()) return false
        // Short words must be whole words ("pt" shouldn't match "optimist"); phrases match anywhere.
        if (t.length <= 3 && t.all { it.isLetterOrDigit() }) {
            return Regex("(?<![\\p{L}\\p{N}])${Regex.escape(t)}(?![\\p{L}\\p{N}])").containsMatchIn(text)
        }
        return text.contains(t)
    }

    /** Cheap check on the username alone, done before fetching anything. */
    fun usernameOk(username: String, s: Search): Boolean {
        val u = username.lowercase()
        if (items(s.usernameExclude).any { u.contains(it.lowercase()) }) return false
        val words = items(s.usernameWords)
        if (s.usernameRequired && words.isNotEmpty() && words.none { u.contains(it.lowercase()) }) return false
        return true
    }

    fun followersPlausible(followers: Int?, s: Search): Boolean {
        if (followers == null) return true
        if (s.minFollowers > 0 && followers < s.minFollowers * 0.8) return false
        if (s.maxFollowers > 0 && followers > s.maxFollowers * 1.25) return false
        return true
    }

    fun check(p: Profile, s: Search, foundContext: String, now: Long = System.currentTimeMillis()): Verdict {
        fun no(msg: String) = Verdict(false, listOf(msg))
        val why = mutableListOf<String>()
        val bio = (p.bio + " " + p.fullName).lowercase()
        val cat = p.category.lowercase()
        val caps = p.captions.joinToString("\n").lowercase()
        val locs = p.postLocations.joinToString(" | ").lowercase()

        if (!usernameOk(p.username, s)) return no("username filter")
        val uWords = items(s.usernameWords).filter { p.username.lowercase().contains(it.lowercase()) }
        if (uWords.isNotEmpty()) why += "username has \"${uWords.first()}\""

        if (s.skipPrivate && p.isPrivate) return no("private")
        if (s.skipVerified && p.isVerified) return no("verified")
        if (s.businessOnly && !p.isBusiness) return no("not a business/creator account")
        if (s.minFollowers > 0 && p.followers < s.minFollowers) return no("${p.followers} followers (< ${s.minFollowers})")
        if (s.maxFollowers > 0 && p.followers > s.maxFollowers) return no("${p.followers} followers (> ${s.maxFollowers})")
        if (s.minPosts > 0 && p.posts < s.minPosts) return no("${p.posts} posts (< ${s.minPosts})")
        if (s.activeDays > 0) {
            if (p.lastPostAt == 0L) return no("no visible posts")
            if (now - p.lastPostAt > s.activeDays * 86_400_000L) return no("no post in ${s.activeDays} days")
        }
        if (s.needLink && p.externalUrl.isBlank()) return no("no link in bio")
        if (s.needContact && p.email.isBlank() && p.phone.isBlank()) return no("no email/phone")

        items(s.bioExclude).firstOrNull { contains(bio, it) }?.let { return no("bio has \"$it\"") }
        val all = items(s.bioAll)
        all.firstOrNull { !contains(bio, it) }?.let { return no("bio missing \"$it\"") }
        if (all.isNotEmpty()) why += "bio has all of: ${all.joinToString(", ")}"
        val any = items(s.bioAny)
        if (any.isNotEmpty()) {
            val hits = any.filter { contains(bio, it) }
            if (hits.isEmpty()) return no("bio has none of the bio words")
            why += "bio: ${hits.joinToString(", ")}"
        }

        val cats = items(s.categories)
        if (cats.isNotEmpty()) {
            if (cats.none { contains(cat, it) }) return no("category \"${p.category.ifBlank { "none" }}\"")
            why += "category: ${p.category}"
        }

        items(s.captionExclude).firstOrNull { contains(caps, it) }?.let { return no("posts mention \"$it\"") }
        val capAny = items(s.captionAny)
        if (capAny.isNotEmpty()) {
            val hits = capAny.filter { contains(caps, it) }
            if (hits.isEmpty()) return no("recent posts don't mention the post words")
            why += "posts: ${hits.joinToString(", ")}"
        }

        val places = items(s.locations)
        if (s.requireLocation && places.isNotEmpty()) {
            val where = listOf(
                "bio" to bio,
                "business address" to (p.city + " " + cat).lowercase(),
                "post location" to locs,
                "posts" to caps,
                "found via" to foundContext.lowercase(),
            )
            var hit: String? = null
            loop@ for (pl in places) for ((label, text) in where) {
                if (contains(text, pl)) { hit = "$pl ($label)"; break@loop }
            }
            if (hit == null) return no("no sign of ${places.joinToString("/")}")
            why += "location: $hit"
        }
        return Verdict(true, why.ifEmpty { listOf("matches your account filters") })
    }
}
