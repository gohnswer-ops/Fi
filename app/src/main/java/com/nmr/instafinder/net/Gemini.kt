package com.nmr.instafinder.net

import com.nmr.instafinder.data.Gender
import com.nmr.instafinder.data.Profile
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class AiException(message: String) : Exception(message)

/** Google Gemini (free tier): scores accounts against a plain-English description and guesses gender. */
object Gemini {
    data class Verdict(val score: Int, val reason: String, val gender: Gender)

    fun judge(key: String, model: String, lookingFor: String, profiles: List<Profile>): Map<String, Verdict> {
        if (profiles.isEmpty()) return emptyMap()
        val arr = JSONArray()
        profiles.forEach { p ->
            arr.put(
                JSONObject().put("username", p.username).put("name", p.fullName).put("bio", p.bio.take(400))
                    .put("category", p.category).put("followers", p.followers).put("business", p.isBusiness)
                    .put("city", p.city).put("recent_posts", JSONArray(p.captions.take(4).map { it.take(220) }))
            )
        }
        val what = lookingFor.ifBlank { "Any account (only the gender guess is needed; give every account score 10)." }
        val prompt = """
            You help someone find specific Instagram accounts.

            What they are looking for:
            $what

            For EVERY account below:
            - score: 0-10, how well it matches (10 = exactly what they want, 0 = not at all).
            - reason: why, max 12 words.
            - gender: "female", "male" or "unknown" for the PERSON running the account, judged only from name,
              pronouns and wording. Use "unknown" for brands, businesses, groups or when unsure.
            Return ONLY a JSON array: [{"username": "...", "score": 7, "reason": "...", "gender": "female"}]

            Accounts:
            $arr
        """.trimIndent()
        val text = generate(key, model, prompt)
        val start = text.indexOf('[')
        val end = text.lastIndexOf(']')
        if (start < 0 || end <= start) throw AiException("Gemini gave an unreadable answer")
        val res = JSONArray(text.substring(start, end + 1))
        val out = mutableMapOf<String, Verdict>()
        for (i in 0 until res.length()) {
            val o = res.optJSONObject(i) ?: continue
            val u = o.optString("username").removePrefix("@").lowercase()
            if (u.isNotBlank()) out[u] = Verdict(o.optInt("score", 0).coerceIn(0, 10), o.optString("reason"), Gender.parse(o.optString("gender")))
        }
        return out
    }

    private fun generate(key: String, model: String, prompt: String): String {
        val body = JSONObject()
            .put("contents", JSONArray().put(JSONObject().put("parts", JSONArray().put(JSONObject().put("text", prompt)))))
            .put("generationConfig", JSONObject().put("temperature", 0.1).put("responseMimeType", "application/json"))
        val conn = URL("https://generativelanguage.googleapis.com/v1beta/models/$model:generateContent")
            .openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20000
            conn.readTimeout = 90000
            conn.doOutput = true
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("x-goog-api-key", key)
            conn.outputStream.use { it.write(body.toString().toByteArray()) }

            val code = conn.responseCode
            val text = (if (code in 200..299) conn.inputStream else conn.errorStream)
                ?.bufferedReader()?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val msg = runCatching { JSONObject(text).getJSONObject("error").optString("message") }
                    .getOrNull()?.takeIf { it.isNotBlank() }
                throw AiException(
                    when {
                        code == 404 -> "Gemini model \"$model\" not found. Change it in Settings."
                        code == 429 -> "Gemini free limit reached for now"
                        code == 400 && msg?.contains("API key", true) == true -> "Gemini API key is not valid (Settings)"
                        code == 403 -> "Gemini refused the API key (${msg ?: "403"})"
                        else -> "Gemini error $code: ${msg ?: text.take(200)}"
                    }
                )
            }
            val parts = JSONObject(text).optJSONArray("candidates")?.optJSONObject(0)
                ?.optJSONObject("content")?.optJSONArray("parts")
                ?: throw AiException("Gemini returned no answer")
            val sb = StringBuilder()
            for (i in 0 until parts.length()) {
                val part = parts.optJSONObject(i) ?: continue
                if (part.optBoolean("thought", false)) continue
                sb.append(part.optString("text"))
            }
            if (sb.isBlank()) throw AiException("Gemini returned an empty answer")
            return sb.toString()
        } finally {
            conn.disconnect()
        }
    }
}
