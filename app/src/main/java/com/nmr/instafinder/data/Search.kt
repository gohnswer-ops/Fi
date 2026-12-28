package com.nmr.instafinder.data

import org.json.JSONObject
import java.util.UUID

/**
 * One saved search = where to look + every filter. Text fields are comma/newline separated lists.
 */
data class Search(
    val id: String = UUID.randomUUID().toString().take(8),
    val name: String = "New search",

    // ---- Where to look ----
    val keywords: String = "",          // niche words: "fitness coach, personal trainer"
    val locations: String = "",         // city / area names: "Dubai, Abu Dhabi"
    val usernameWords: String = "",     // username must contain any: "fit, coach"
    val hashtags: String = "",
    val locationPages: String = "",     // IG location page URLs or IDs
    val seedAccounts: String = "",      // usernames whose "following" list is scanned
    val useWeb: Boolean = true,
    val useIgSearch: Boolean = true,
    val useHashtags: Boolean = false,
    val useLocationPages: Boolean = false,
    val useSeeds: Boolean = false,

    // ---- Username ----
    val usernameRequired: Boolean = false, // true = username MUST contain one of usernameWords
    val usernameExclude: String = "",

    // ---- Bio ----
    val bioAny: String = "",
    val bioAll: String = "",
    val bioExclude: String = "",
    val categories: String = "",

    // ---- Posts ----
    val captionAny: String = "",
    val captionExclude: String = "",
    val requireLocation: Boolean = true,

    // ---- Account ----
    val minFollowers: Int = 0,
    val maxFollowers: Int = 0,          // 0 = no limit
    val minPosts: Int = 0,
    val activeDays: Int = 0,            // 0 = any
    val skipPrivate: Boolean = true,
    val skipVerified: Boolean = false,
    val businessOnly: Boolean = false,
    val needLink: Boolean = false,
    val needContact: Boolean = false,

    // ---- Gender ----
    val gender: String = "any",         // any / female / male
    val keepUnknownGender: Boolean = true,

    // ---- AI ----
    val aiDescription: String = "",
    val aiMinScore: Int = 6,

    // ---- Run ----
    val wantedResults: Int = 25,
    val maxChecks: Int = 150,
    val onlyNew: Boolean = true,
    val scheduleHours: Int = 0,         // 0 = only when I tap Run
    val lastRun: Long = 0L,
    val lastStatus: String = "",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id).put("name", name)
        .put("keywords", keywords).put("locations", locations).put("usernameWords", usernameWords)
        .put("hashtags", hashtags).put("locationPages", locationPages).put("seedAccounts", seedAccounts)
        .put("useWeb", useWeb).put("useIgSearch", useIgSearch).put("useHashtags", useHashtags)
        .put("useLocationPages", useLocationPages).put("useSeeds", useSeeds)
        .put("usernameRequired", usernameRequired).put("usernameExclude", usernameExclude)
        .put("bioAny", bioAny).put("bioAll", bioAll).put("bioExclude", bioExclude).put("categories", categories)
        .put("captionAny", captionAny).put("captionExclude", captionExclude).put("requireLocation", requireLocation)
        .put("minFollowers", minFollowers).put("maxFollowers", maxFollowers).put("minPosts", minPosts)
        .put("activeDays", activeDays).put("skipPrivate", skipPrivate).put("skipVerified", skipVerified)
        .put("businessOnly", businessOnly).put("needLink", needLink).put("needContact", needContact)
        .put("gender", gender).put("keepUnknownGender", keepUnknownGender)
        .put("aiDescription", aiDescription).put("aiMinScore", aiMinScore)
        .put("wantedResults", wantedResults).put("maxChecks", maxChecks).put("onlyNew", onlyNew)
        .put("scheduleHours", scheduleHours).put("lastRun", lastRun).put("lastStatus", lastStatus)

    companion object {
        fun fromJson(o: JSONObject): Search {
            val d = Search()
            return Search(
                id = o.optString("id", d.id), name = o.optString("name", d.name),
                keywords = o.optString("keywords"), locations = o.optString("locations"),
                usernameWords = o.optString("usernameWords"), hashtags = o.optString("hashtags"),
                locationPages = o.optString("locationPages"), seedAccounts = o.optString("seedAccounts"),
                useWeb = o.optBoolean("useWeb", d.useWeb), useIgSearch = o.optBoolean("useIgSearch", d.useIgSearch),
                useHashtags = o.optBoolean("useHashtags"), useLocationPages = o.optBoolean("useLocationPages"),
                useSeeds = o.optBoolean("useSeeds"),
                usernameRequired = o.optBoolean("usernameRequired"), usernameExclude = o.optString("usernameExclude"),
                bioAny = o.optString("bioAny"), bioAll = o.optString("bioAll"), bioExclude = o.optString("bioExclude"),
                categories = o.optString("categories"), captionAny = o.optString("captionAny"),
                captionExclude = o.optString("captionExclude"),
                requireLocation = o.optBoolean("requireLocation", d.requireLocation),
                minFollowers = o.optInt("minFollowers"), maxFollowers = o.optInt("maxFollowers"),
                minPosts = o.optInt("minPosts"), activeDays = o.optInt("activeDays"),
                skipPrivate = o.optBoolean("skipPrivate", d.skipPrivate), skipVerified = o.optBoolean("skipVerified"),
                businessOnly = o.optBoolean("businessOnly"), needLink = o.optBoolean("needLink"),
                needContact = o.optBoolean("needContact"),
                gender = o.optString("gender", d.gender), keepUnknownGender = o.optBoolean("keepUnknownGender", true),
                aiDescription = o.optString("aiDescription"), aiMinScore = o.optInt("aiMinScore", d.aiMinScore),
                wantedResults = o.optInt("wantedResults", d.wantedResults), maxChecks = o.optInt("maxChecks", d.maxChecks),
                onlyNew = o.optBoolean("onlyNew", true), scheduleHours = o.optInt("scheduleHours"),
                lastRun = o.optLong("lastRun"), lastStatus = o.optString("lastStatus"),
            )
        }

        /** A ready-made example so the first screen isn't empty. */
        fun example() = Search(
            id = "example",
            name = "Example: fitness coaches in Dubai",
            keywords = "fitness coach\npersonal trainer",
            locations = "Dubai",
            usernameWords = "fit, coach",
            bioAny = "coach, trainer, PT, fitness",
            bioExclude = "gym chain, supplements store",
            minFollowers = 500,
            maxFollowers = 50000,
            activeDays = 60,
            aiDescription = "Independent fitness coach or personal trainer based in Dubai who works with clients, not a gym, brand or shop.",
        )
    }
}
