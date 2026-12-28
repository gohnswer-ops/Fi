package com.nmr.instafinder.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** Bumped on every change so screens re-read the store. */
object Events {
    val version = MutableStateFlow(0)
    fun changed() { version.value = version.value + 1 }
}

/** Saved searches, matches and the profile cache, kept as small JSON files in private storage. */
class Store(ctx: Context) {
    private val dir = ctx.filesDir
    private val matchesFile = File(dir, "matches.json")
    private val searchesFile = File(dir, "searches.json")
    private val cacheFile = File(dir, "profiles.json")

    companion object {
        private val lock = Any()
        private const val MAX_CACHE = 4000
        private const val CACHE_DAYS = 14L
    }

    // ------------------------------------------------------------------ searches
    fun searches(): List<Search> = synchronized(lock) {
        if (!searchesFile.exists()) return@synchronized listOf(Search.example()).also { writeSearches(it) }
        readArray(searchesFile).map { Search.fromJson(it) }
    }

    fun search(id: String): Search? = searches().firstOrNull { it.id == id }

    fun saveSearch(s: Search) {
        synchronized(lock) {
            val cur = searches()
            writeSearches(if (cur.any { it.id == s.id }) cur.map { if (it.id == s.id) s else it } else listOf(s) + cur)
        }
        Events.changed()
    }

    fun deleteSearch(id: String) {
        synchronized(lock) { writeSearches(searches().filter { it.id != id }) }
        Events.changed()
    }

    fun updateSearch(id: String, f: (Search) -> Search) {
        synchronized(lock) { writeSearches(searches().map { if (it.id == id) f(it) else it }) }
        Events.changed()
    }

    private fun writeSearches(list: List<Search>) = writeArray(searchesFile, list.map { it.toJson() })

    // ------------------------------------------------------------------ matches
    fun matches(): List<Match> = synchronized(lock) { readArray(matchesFile).map { Match.fromJson(it) } }

    fun match(username: String): Match? = matches().firstOrNull { it.username == username }

    fun matchedUsernames(): Set<String> = matches().map { it.username.lowercase() }.toHashSet()

    fun addMatch(m: Match) {
        synchronized(lock) {
            val cur = matches().filter { !it.username.equals(m.username, true) }
            writeArray(matchesFile, (listOf(m) + cur).map { it.toJson() })
        }
        Events.changed()
    }

    fun updateMatch(username: String, f: (Match) -> Match) {
        synchronized(lock) { writeArray(matchesFile, matches().map { if (it.username == username) f(it) else it }.map { it.toJson() }) }
        Events.changed()
    }

    fun deleteMatches(pred: (Match) -> Boolean) {
        synchronized(lock) { writeArray(matchesFile, matches().filterNot(pred).map { it.toJson() }) }
        Events.changed()
    }

    // ------------------------------------------------------------------ profile cache
    private var cache: LinkedHashMap<String, Profile>? = null

    private fun cacheMap(): LinkedHashMap<String, Profile> {
        cache?.let { return it }
        val map = LinkedHashMap<String, Profile>()
        if (cacheFile.exists()) runCatching {
            val o = JSONObject(cacheFile.readText())
            o.keys().forEach { k -> runCatching { map[k] = Profile.fromJson(o.getJSONObject(k)) } }
        }
        cache = map
        return map
    }

    fun cachedProfile(username: String): Profile? = synchronized(lock) {
        val p = cacheMap()[username.lowercase()] ?: return@synchronized null
        if (System.currentTimeMillis() - p.fetchedAt > CACHE_DAYS * 86_400_000L) null else p
    }

    fun cacheProfile(p: Profile) = synchronized(lock) {
        val map = cacheMap()
        map.remove(p.username.lowercase())
        map[p.username.lowercase()] = p
        while (map.size > MAX_CACHE) map.remove(map.keys.first())
    }

    /** Written once per run (and every few profiles) instead of on every fetch. */
    fun flushCache() = synchronized(lock) {
        val map = cache ?: return@synchronized
        val o = JSONObject()
        map.forEach { (k, v) -> o.put(k, v.toJson()) }
        val tmp = File(dir, "profiles.json.tmp")
        tmp.writeText(o.toString())
        tmp.renameTo(cacheFile)
    }

    fun clearCache() = synchronized(lock) {
        cache = LinkedHashMap()
        cacheFile.delete()
    }

    fun cacheSize(): Int = synchronized(lock) { cacheMap().size }

    // ------------------------------------------------------------------ helpers
    private fun readArray(f: File): List<JSONObject> {
        if (!f.exists()) return emptyList()
        return runCatching {
            val arr = JSONArray(f.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
        }.getOrDefault(emptyList())
    }

    private fun writeArray(f: File, list: List<JSONObject>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        val tmp = File(f.parentFile, f.name + ".tmp")
        tmp.writeText(arr.toString())
        tmp.renameTo(f)
    }
}
