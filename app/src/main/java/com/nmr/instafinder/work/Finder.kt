package com.nmr.instafinder.work

import android.content.Context
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Gender
import com.nmr.instafinder.data.Match
import com.nmr.instafinder.data.Prefs
import com.nmr.instafinder.data.Profile
import com.nmr.instafinder.data.Search
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.data.items
import com.nmr.instafinder.logic.Filters
import com.nmr.instafinder.logic.GenderGuess
import com.nmr.instafinder.logic.Verdict
import com.nmr.instafinder.net.FoundPlace
import com.nmr.instafinder.net.Gemini
import com.nmr.instafinder.net.IgException
import com.nmr.instafinder.net.Instagram
import com.nmr.instafinder.net.WebSearch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.random.Random

data class RunProgress(
    val running: Boolean = false,
    val searchId: String = "",
    val searchName: String = "",
    val phase: String = "",
    val candidates: Int = 0,
    val checked: Int = 0,
    val maxChecks: Int = 0,
    val found: Int = 0,
    val wanted: Int = 0,
    val log: List<String> = emptyList(),
)

/** Live progress of the current run, shown in the app and in the notification. */
object RunState {
    val flow = MutableStateFlow(RunProgress())
    val stop = AtomicBoolean(false)
    fun update(f: (RunProgress) -> RunProgress) { flow.value = f(flow.value) }
    fun log(line: String) = update { it.copy(log = (it.log + line).takeLast(200)) }
}

private class Candidate(val username: String, val via: String, val context: String, val followers: Int?)

private class Pending(val p: Profile, val v: Verdict, val guess: Gender, val c: Candidate)

private class StopRun(msg: String) : Exception(msg)

/**
 * One search run: discover candidate accounts → fetch each public profile → apply filters →
 * (optional) AI score + gender → save matches, until the wanted number of results is reached.
 */
object Finder {
    private val mutex = Mutex()

    val isRunning get() = mutex.isLocked

    suspend fun run(ctx: Context, searchId: String, onTick: (RunProgress) -> Unit = {}): Int {
        if (!mutex.tryLock()) return -1
        try {
            return withContext(Dispatchers.IO) { runLocked(ctx, searchId, onTick) }
        } finally {
            mutex.unlock()
        }
    }

    private suspend fun runLocked(ctx: Context, searchId: String, onTick: (RunProgress) -> Unit): Int {
        val store = Store(ctx)
        val prefs = Prefs(ctx)
        val s = store.search(searchId) ?: return 0
        val ig = Instagram(prefs.igCookie)
        val loggedIn = prefs.loggedIn
        RunState.stop.set(false)
        RunState.flow.value = RunProgress(
            running = true, searchId = s.id, searchName = s.name, phase = "Looking for accounts…",
            maxChecks = s.maxChecks, wanted = s.wantedResults,
        )
        fun tick() = onTick(RunState.flow.value)
        fun log(line: String) { RunState.log(line); tick() }
        fun phase(p: String) { RunState.update { it.copy(phase = p) }; tick() }

        val skip = if (s.onlyNew) store.matchedUsernames() else emptySet()
        val cands = LinkedHashMap<String, Candidate>()
        var filteredEarly = 0
        fun add(username: String, via: String, context: String = "", followers: Int? = null): Boolean {
            val u = username.lowercase().trim().trimStart('@')
            if (u.isBlank() || u in cands || u in skip) return false
            if (!Filters.usernameOk(u, s) || !Filters.followersPlausible(followers, s)) { filteredEarly++; return false }
            cands[u] = Candidate(u, via, context, followers)
            RunState.update { it.copy(candidates = cands.size) }
            return true
        }
        val enough = s.maxChecks * 3

        var found = 0
        var checked = 0
        var stopReason = ""
        try {
            // ------------------------------------------------------------ 1. discovery
            val kws = items(s.keywords)
            val locs = items(s.locations)
            val uWords = items(s.usernameWords)
            val places = mutableListOf<FoundPlace>()

            if (s.useIgSearch && (kws.isNotEmpty() || uWords.isNotEmpty() || locs.isNotEmpty())) {
                phase("Searching Instagram…")
                val queries = LinkedHashSet<String>()
                uWords.forEach { w -> queries += w; locs.forEach { queries += "$w $it" }; kws.forEach { queries += "$w $it" } }
                kws.forEach { k -> locs.forEach { queries += "$k $it" }; queries += k }
                locs.forEach { queries += it }
                for (q in queries) {
                    checkStop()
                    if (cands.size >= enough) break
                    try {
                        val r = ig.topSearch(q)
                        val n = r.users.count { add(it.username, "IG search: $q", it.fullName) }
                        if (locs.any { q.equals(it, true) }) places += r.places.take(4)
                        log("🔎 Instagram \"$q\": +$n")
                    } catch (e: Exception) {
                        log("⚠️ Instagram search: ${e.message}")
                        if (e.isHardStop()) break
                    }
                    pause(1500, 3500)
                }
            }

            if (s.useWeb && (kws.isNotEmpty() || locs.isNotEmpty() || uWords.isNotEmpty())) {
                phase("Searching the web…")
                val qs = LinkedHashSet<String>()
                val kk = kws.ifEmpty { listOf("") }
                val ll = locs.ifEmpty { listOf("") }
                for (k in kk) for (l in ll) {
                    val q = listOf("site:instagram.com", k.quoted(), l.quoted()).filter { it.isNotBlank() }.joinToString(" ")
                    if (q != "site:instagram.com") qs += q
                }
                uWords.forEach { w -> ll.forEach { l -> qs += listOf("site:instagram.com", "inurl:$w", l.quoted()).filter { it.isNotBlank() }.joinToString(" ") } }
                var ddgOk = true
                var bingOk = true
                for (q in qs) {
                    if (cands.size >= enough) break
                    if (ddgOk && !q.contains("inurl:")) {
                        checkStop()
                        try {
                            val hits = WebSearch.duckduckgo(q)
                            val n = hits.count { add(it.username, "web", it.snippet, it.followers) }
                            log("🌐 DuckDuckGo $q: +$n")
                        } catch (e: Exception) {
                            log("⚠️ DuckDuckGo: ${e.message}"); ddgOk = false
                        }
                        pause(2000, 4500)
                    }
                    if (!bingOk) continue
                    for (page in 0 until 3) {
                        checkStop()
                        if (cands.size >= enough) break
                        try {
                            val hits = WebSearch.bing(q, page)
                            val n = hits.count { add(it.username, "web", it.snippet, it.followers) }
                            log("🌐 Bing $q (page ${page + 1}): +$n")
                            if (n == 0) break
                        } catch (e: Exception) {
                            log("⚠️ Bing: ${e.message}"); bingOk = false; break
                        }
                        pause(2500, 5000)
                    }
                }
            }

            val locIds = LinkedHashMap<String, String>()
            items(s.locationPages).forEach { raw -> Instagram.locationId(raw)?.let { locIds[it] = raw } }
            places.forEach { locIds.putIfAbsent(it.id, it.name) }
            if (s.useLocationPages && locIds.isNotEmpty()) {
                if (!loggedIn) log("🔑 Location pages need the spare Instagram login (Settings) — skipped")
                else {
                    phase("Reading location pages…")
                    for ((id, label) in locIds) {
                        checkStop()
                        if (cands.size >= enough) break
                        try {
                            val n = ig.location(id).count { add(it.username, "location: $label", label) }
                            log("📍 $label: +$n")
                        } catch (e: Exception) {
                            log("⚠️ Location $label: ${e.message}")
                            if (e.isHardStop()) break
                        }
                        pause(3000, 6000)
                    }
                }
            }

            if (s.useHashtags && items(s.hashtags).isNotEmpty()) {
                if (!loggedIn) log("🔑 Hashtags need the spare Instagram login (Settings) — skipped")
                else {
                    phase("Reading hashtags…")
                    for (raw in items(s.hashtags)) {
                        checkStop()
                        if (cands.size >= enough) break
                        val tag = raw.trimStart('#').replace(" ", "")
                        try {
                            val n = ig.hashtag(tag).count { add(it.username, "#$tag", "#$tag") }
                            log("#️⃣ #$tag: +$n")
                        } catch (e: Exception) {
                            log("⚠️ #$tag: ${e.message}")
                            if (e.isHardStop()) break
                        }
                        pause(3000, 6000)
                    }
                }
            }

            if (s.useSeeds && items(s.seedAccounts).isNotEmpty()) {
                if (!loggedIn) log("🔑 Seed accounts need the spare Instagram login (Settings) — skipped")
                else {
                    phase("Reading who your seed accounts follow…")
                    for (raw in items(s.seedAccounts)) {
                        checkStop()
                        if (cands.size >= enough) break
                        val seed = raw.trimStart('@').substringAfter("instagram.com/").trim('/')
                        try {
                            val id = (store.cachedProfile(seed) ?: ig.profile(seed).also { store.cacheProfile(it) }).userId
                            val n = ig.following(id, 200).count { add(it.username, "followed by @$seed") }
                            log("🌱 @$seed follows: +$n")
                        } catch (e: Exception) {
                            log("⚠️ @$seed: ${e.message}")
                            if (e.isHardStop()) break
                        }
                        pause(3000, 6000)
                    }
                }
            }

            log("📋 ${cands.size} accounts to check" + if (filteredEarly > 0) " ($filteredEarly skipped by username/follower count)" else "")
            if (cands.isEmpty()) {
                stopReason = "No accounts found. Add more keywords/locations or turn on more sources."
                throw StopRun(stopReason)
            }

            // ------------------------------------------------------------ 2. check each account
            phase("Checking accounts…")
            val wantedGender = when (s.gender) { "female" -> Gender.FEMALE; "male" -> Gender.MALE; else -> null }
            val pending = mutableListOf<Pending>()
            var rateHits = 0
            var errorsInRow = 0
            var sinceFlush = 0

            fun save(pe: Pending, score: Int, reason: String, gender: Gender) {
                store.addMatch(
                    Match(
                        username = pe.p.username, fullName = pe.p.fullName, bio = pe.p.bio, followers = pe.p.followers,
                        posts = pe.p.posts, category = pe.p.category, email = pe.p.email, phone = pe.p.phone,
                        link = pe.p.externalUrl, picUrl = pe.p.picUrl, lastPostAt = pe.p.lastPostAt,
                        why = pe.v.notes.joinToString(" · "), aiScore = score, aiReason = reason, gender = gender,
                        foundVia = pe.c.via, searchId = s.id, searchName = s.name,
                    )
                )
                found++
                RunState.update { it.copy(found = found) }
                log("✅ @${pe.p.username} — ${pe.v.notes.joinToString(" · ")}" + if (score >= 0) " · AI $score/10" else "")
            }

            fun genderOk(g: Gender) = wantedGender == null || g == wantedGender || (g == Gender.UNKNOWN && s.keepUnknownGender)

            fun flushAi() {
                if (pending.isEmpty()) return
                val batch = pending.toList()
                pending.clear()
                val verdicts = try {
                    Gemini.judge(prefs.apiKey, prefs.model, s.aiDescription, batch.map { it.p })
                } catch (e: Exception) {
                    log("⚠️ AI: ${e.message} — keeping these without a score")
                    null
                }
                for (pe in batch) {
                    if (found >= s.wantedResults) break
                    val v = verdicts?.get(pe.p.username.lowercase())
                    val g = if (pe.guess != Gender.UNKNOWN) pe.guess else v?.gender ?: Gender.UNKNOWN
                    if (!genderOk(g)) { log("✗ @${pe.p.username} — gender ${g.label.lowercase()}"); continue }
                    if (v != null && s.aiDescription.isNotBlank() && v.score < s.aiMinScore) {
                        log("✗ @${pe.p.username} — AI ${v.score}/10: ${v.reason}"); continue
                    }
                    save(pe, if (s.aiDescription.isNotBlank()) v?.score ?: -1 else -1, v?.reason ?: "", g)
                }
            }

            for (c in cands.values) {
                checkStop()
                if (found >= s.wantedResults) break
                if (checked >= s.maxChecks) { stopReason = "Checked the maximum of ${s.maxChecks} accounts."; break }

                val cached = store.cachedProfile(c.username)
                val p: Profile
                if (cached != null) {
                    p = cached
                    checked++
                    RunState.update { it.copy(checked = checked) }
                } else {
                    val fetched: Profile? = try {
                        ig.profile(c.username)
                    } catch (e: IgException) {
                        when (e.kind) {
                            IgException.Kind.NOT_FOUND -> log("· @${c.username} not found")
                            IgException.Kind.RATE_LIMIT -> {
                                if (++rateHits >= 2) throw StopRun("Instagram is limiting requests. Try again in 1–2 hours (results so far are saved).")
                                log("⏳ Instagram is slowing us down — waiting 2 minutes…")
                                pause(120_000, 120_000)
                            }
                            IgException.Kind.LOGIN -> throw StopRun(
                                if (loggedIn) "Instagram logged the spare account out. Log in again in Settings."
                                else "Instagram wants a login now. Log in with a spare account in Settings, then run again."
                            )
                            else -> {
                                log("⚠️ @${c.username}: ${e.message}")
                                if (++errorsInRow >= 5) throw StopRun("Too many errors in a row: ${e.message}")
                            }
                        }
                        null
                    } catch (e: StopRun) {
                        throw e
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        log("⚠️ @${c.username}: ${e.message ?: e.javaClass.simpleName}")
                        if (++errorsInRow >= 5) throw StopRun("Connection problems: ${e.message}")
                        null
                    }
                    if (fetched == null) continue
                    p = fetched
                    store.cacheProfile(p)
                    errorsInRow = 0
                    if (++sinceFlush >= 10) { store.flushCache(); sinceFlush = 0 }
                    checked++
                    RunState.update { it.copy(checked = checked) }
                    tick()
                    val r = prefs.delayRangeMs()
                    pause(r.first, r.last)
                }

                val v = Filters.check(p, s, c.context)
                if (!v.ok) { log("✗ @${p.username} — ${v.notes.first()}"); continue }

                val guess = GenderGuess.guess(p)
                if (wantedGender != null && guess != Gender.UNKNOWN && guess != wantedGender) {
                    log("✗ @${p.username} — gender ${guess.label.lowercase()}"); continue
                }
                val needAi = prefs.aiReady && (s.aiDescription.isNotBlank() || (wantedGender != null && guess == Gender.UNKNOWN))
                val pe = Pending(p, v, guess, c)
                if (needAi) {
                    pending += pe
                    if (pending.size >= 8 || found + pending.size >= s.wantedResults) flushAi()
                } else {
                    if (!genderOk(guess)) { log("✗ @${p.username} — gender unknown"); continue }
                    save(pe, -1, "", guess)
                }
            }
            flushAi()
            if (stopReason.isBlank() && found < s.wantedResults && checked < s.maxChecks) {
                stopReason = "Ran out of accounts to check — add keywords, locations or sources for more."
            }
        } catch (e: StopRun) {
            stopReason = e.message ?: ""
        } catch (e: kotlinx.coroutines.CancellationException) {
            stopReason = "Stopped."
            throw e
        } catch (e: Exception) {
            stopReason = "Error: ${e.message ?: e.javaClass.simpleName}"
        } finally {
            store.flushCache()
            val status = "Found $found of ${s.wantedResults} wanted · checked $checked accounts" +
                if (stopReason.isNotBlank()) ". $stopReason" else "."
            store.updateSearch(s.id) { it.copy(lastRun = System.currentTimeMillis(), lastStatus = status) }
            RunState.log("🏁 $status")
            RunState.update { it.copy(running = false, phase = "Done") }
            tick()
            Events.changed()
        }
        return found
    }

    private fun checkStop() {
        if (RunState.stop.get()) throw StopRun("Stopped by you.")
    }

    /** Waits a random time, but reacts to Stop within a second. */
    private suspend fun pause(minMs: Long, maxMs: Long) {
        var left = if (maxMs > minMs) Random.nextLong(minMs, maxMs) else minMs
        while (left > 0) {
            checkStop()
            val step = minOf(left, 1000L)
            delay(step)
            left -= step
        }
    }

    private fun Exception.isHardStop() =
        this is IgException && (kind == IgException.Kind.RATE_LIMIT || kind == IgException.Kind.LOGIN)

    private fun String.quoted() = if (isBlank()) "" else "\"$this\""
}
