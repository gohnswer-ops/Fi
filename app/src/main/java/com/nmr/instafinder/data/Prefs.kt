package com.nmr.instafinder.data

import android.content.Context
import android.content.SharedPreferences

/** App-wide settings (filters live in each Search). */
class Prefs(ctx: Context) {
    private val p: SharedPreferences = ctx.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    companion object {
        const val DEFAULT_MODEL = "gemini-flash-latest"
    }

    private fun str(k: String, d: String = "") = p.getString(k, d) ?: d

    // ---- Instagram login (spare account) — the browser cookies, never the password ----
    var igCookie: String
        get() = str("igCookie")
        set(v) = p.edit().putString("igCookie", v).apply()
    var igUser: String
        get() = str("igUser")
        set(v) = p.edit().putString("igUser", v).apply()
    val loggedIn get() = igCookie.contains("sessionid=")

    // ---- AI ----
    var apiKey: String
        get() = str("apiKey")
        set(v) = p.edit().putString("apiKey", v.trim()).apply()
    var model: String
        get() = str("model", DEFAULT_MODEL).ifBlank { DEFAULT_MODEL }
        set(v) = p.edit().putString("model", v.trim()).apply()
    val aiReady get() = apiKey.isNotBlank()

    // ---- Speed: seconds to wait between profile checks ----
    var speed: Int  // 0 careful, 1 normal, 2 fast
        get() = p.getInt("speed", 1)
        set(v) = p.edit().putInt("speed", v).apply()

    fun delayRangeMs(): LongRange = when (speed) {
        0 -> 9_000L..16_000L
        2 -> 2_500L..5_000L
        else -> 5_000L..10_000L
    }

    var wifiOnly: Boolean
        get() = p.getBoolean("wifiOnly", false)
        set(v) = p.edit().putBoolean("wifiOnly", v).apply()
}
