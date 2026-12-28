package com.nmr.instafinder.data

import org.json.JSONArray
import org.json.JSONObject

enum class Gender(val label: String, val emoji: String) {
    FEMALE("Female", "♀"), MALE("Male", "♂"), UNKNOWN("Unknown", "?");

    companion object {
        fun parse(s: String?): Gender = when (s?.trim()?.lowercase()?.firstOrNull()) {
            'f', 'w' -> FEMALE
            'm' -> MALE
            else -> UNKNOWN
        }
    }
}

enum class MatchStatus { NEW, SAVED, CONTACTED, SKIPPED }

/** A public Instagram profile as fetched (cached so re-running searches costs no extra requests). */
data class Profile(
    val username: String,
    val userId: String = "",
    val fullName: String = "",
    val bio: String = "",
    val followers: Int = 0,
    val following: Int = 0,
    val posts: Int = 0,
    val isPrivate: Boolean = false,
    val isVerified: Boolean = false,
    val isBusiness: Boolean = false,
    val category: String = "",
    val externalUrl: String = "",
    val email: String = "",
    val phone: String = "",
    val city: String = "",
    val picUrl: String = "",
    val lastPostAt: Long = 0L,
    val captions: List<String> = emptyList(),
    val postLocations: List<String> = emptyList(),
    val fetchedAt: Long = System.currentTimeMillis(),
) {
    fun toJson(): JSONObject = JSONObject()
        .put("u", username).put("id", userId).put("n", fullName).put("b", bio)
        .put("fo", followers).put("fi", following).put("p", posts)
        .put("pr", isPrivate).put("v", isVerified).put("bz", isBusiness)
        .put("c", category).put("l", externalUrl).put("e", email).put("ph", phone).put("ci", city)
        .put("pic", picUrl).put("lp", lastPostAt)
        .put("cap", JSONArray(captions)).put("loc", JSONArray(postLocations)).put("at", fetchedAt)

    companion object {
        fun fromJson(o: JSONObject) = Profile(
            username = o.getString("u"), userId = o.optString("id"), fullName = o.optString("n"), bio = o.optString("b"),
            followers = o.optInt("fo"), following = o.optInt("fi"), posts = o.optInt("p"),
            isPrivate = o.optBoolean("pr"), isVerified = o.optBoolean("v"), isBusiness = o.optBoolean("bz"),
            category = o.optString("c"), externalUrl = o.optString("l"), email = o.optString("e"),
            phone = o.optString("ph"), city = o.optString("ci"), picUrl = o.optString("pic"),
            lastPostAt = o.optLong("lp"), captions = o.optJSONArray("cap").strings(),
            postLocations = o.optJSONArray("loc").strings(), fetchedAt = o.optLong("at"),
        )
    }
}

/** An account that passed a search's filters. */
data class Match(
    val username: String,
    val fullName: String,
    val bio: String,
    val followers: Int,
    val posts: Int,
    val category: String,
    val email: String,
    val phone: String,
    val link: String,
    val picUrl: String,
    val lastPostAt: Long,
    val why: String,
    val aiScore: Int = -1,
    val aiReason: String = "",
    val gender: Gender = Gender.UNKNOWN,
    val genderManual: Boolean = false,
    val foundVia: String = "",
    val searchId: String = "",
    val searchName: String = "",
    val foundAt: Long = System.currentTimeMillis(),
    val status: MatchStatus = MatchStatus.NEW,
) {
    val url get() = "https://www.instagram.com/$username/"

    fun toJson(): JSONObject = JSONObject()
        .put("u", username).put("n", fullName).put("b", bio).put("fo", followers).put("p", posts)
        .put("c", category).put("e", email).put("ph", phone).put("l", link).put("pic", picUrl).put("lp", lastPostAt)
        .put("why", why).put("s", aiScore).put("r", aiReason).put("g", gender.name).put("gm", genderManual)
        .put("via", foundVia).put("sid", searchId).put("sn", searchName).put("at", foundAt).put("st", status.name)

    companion object {
        fun fromJson(o: JSONObject) = Match(
            username = o.getString("u"), fullName = o.optString("n"), bio = o.optString("b"),
            followers = o.optInt("fo"), posts = o.optInt("p"), category = o.optString("c"),
            email = o.optString("e"), phone = o.optString("ph"), link = o.optString("l"), picUrl = o.optString("pic"),
            lastPostAt = o.optLong("lp"), why = o.optString("why"), aiScore = o.optInt("s", -1),
            aiReason = o.optString("r"), gender = runCatching { Gender.valueOf(o.optString("g")) }.getOrDefault(Gender.UNKNOWN),
            genderManual = o.optBoolean("gm"), foundVia = o.optString("via"), searchId = o.optString("sid"),
            searchName = o.optString("sn"), foundAt = o.optLong("at"),
            status = runCatching { MatchStatus.valueOf(o.optString("st")) }.getOrDefault(MatchStatus.NEW),
        )
    }
}

fun JSONArray?.strings(): List<String> {
    if (this == null) return emptyList()
    return (0 until length()).mapNotNull { optString(it).takeIf { s -> s.isNotBlank() } }
}

/** Splits a comma/newline separated field into clean items. */
fun items(s: String): List<String> = s.split(',', '\n').map { it.trim() }.filter { it.isNotBlank() }
