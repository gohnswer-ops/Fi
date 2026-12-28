@file:OptIn(ExperimentalMaterial3Api::class)

package com.nmr.instafinder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.nmr.instafinder.data.Prefs
import com.nmr.instafinder.data.Search
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.work.Finder
import com.nmr.instafinder.work.Runner
import kotlin.math.roundToInt

private val RESULTS = listOf(10 to "10", 25 to "25", 50 to "50", 100 to "100", 200 to "200")
private val CHECKS = listOf(50 to "50", 100 to "100", 150 to "150", 300 to "300", 500 to "500")
private val ACTIVE = listOf(0 to "Any", 7 to "7 days", 30 to "30 days", 60 to "60 days", 180 to "6 months")
private val SCHEDULE = listOf(0 to "Off", 6 to "Every 6h", 12 to "Every 12h", 24 to "Daily", 48 to "Every 2 days")
private val GENDERS = listOf("any" to "Any", "female" to "♀ Female", "male" to "♂ Male")

@Composable
fun EditSearchScreen(id: String, onBack: () -> Unit, onRan: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val prefs = remember { Prefs(ctx) }
    val original = remember { (if (id == "new") null else store.search(id)) ?: Search(name = "") }
    var s by remember { mutableStateOf(original) }
    fun set(f: (Search) -> Search) { s = f(s) }

    fun save(): Search {
        val clean = s.copy(
            name = s.name.ifBlank {
                listOf(s.keywords, s.locations).joinToString(" · ") { it.replace("\n", ", ").take(30) }.trim(' ', '·').ifBlank { "My search" }
            },
            wantedResults = s.wantedResults.coerceIn(1, 2000),
            maxChecks = s.maxChecks.coerceIn(5, 3000),
        )
        store.saveSearch(clean)
        if (clean.scheduleHours != original.scheduleHours) Runner.applySchedules(ctx)
        return clean
    }

    androidx.activity.compose.BackHandler { save(); onBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(if (id == "new") "New search" else "Edit search") },
                navigationIcon = { IconButton(onClick = { save(); onBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TextButton(onClick = { save(); toast(ctx, "Saved"); onBack() }) { Text("Save") } },
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            OutlinedTextField(
                s.name, { v -> set { it.copy(name = v) } },
                label = { Text("Search name") }, placeholder = { Text("e.g. Dubai fitness coaches") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
            )

            // ---------------------------------------------------------------- results
            Section("How many results")
            Label("Stop when I have this many matching accounts")
            Chips(RESULTS, s.wantedResults) { v -> set { it.copy(wantedResults = v) } }
            NumberField("Or type a number", s.wantedResults, Modifier.fillMaxWidth()) { v -> set { it.copy(wantedResults = v) } }
            Label("Check at most this many accounts per run")
            Chips(CHECKS, s.maxChecks) { v -> set { it.copy(maxChecks = v) } }
            Hint("Each check opens one Instagram profile. ~100–300 a day is safe; very tight filters need more checks per result.")

            // ---------------------------------------------------------------- where
            Section("Where to look")
            Field("Niche keywords", s.keywords, "One per line, e.g. fitness coach, makeup artist, bakery.") { v -> set { it.copy(keywords = v) } }
            Field("Locations", s.locations, "Cities or areas, e.g. Dubai, Abu Dhabi, Mumbai.") { v -> set { it.copy(locations = v) } }
            Field("Username contains", s.usernameWords, "e.g. fit, coach → finds @fitwithsara, @coach.ali, @sara_fitness.", lines = 1) { v -> set { it.copy(usernameWords = v) } }
            SwitchRow("Username MUST contain one of these", "Off = these words are only used to find more accounts.", s.usernameRequired) { v -> set { it.copy(usernameRequired = v) } }
            Field("Username must NOT contain", s.usernameExclude, "e.g. shop, store, official", lines = 1) { v -> set { it.copy(usernameExclude = v) } }

            Label("Sources")
            SwitchRow("Instagram search", "Searches Instagram for your words, usernames and places.", s.useIgSearch) { v -> set { it.copy(useIgSearch = v) } }
            SwitchRow("Web search (DuckDuckGo + Bing)", "No login needed. Often shows bio + followers.", s.useWeb) { v -> set { it.copy(useWeb = v) } }
            SwitchRow("Location pages 🔑", "People who posted at your locations. Needs the spare login.", s.useLocationPages) { v -> set { it.copy(useLocationPages = v) } }
            if (s.useLocationPages) Field("Extra location pages (optional)", s.locationPages, "Paste instagram.com/explore/locations/… links. Your Locations above are looked up automatically.") { v -> set { it.copy(locationPages = v) } }
            SwitchRow("Hashtags 🔑", "People posting under hashtags. Needs the spare login.", s.useHashtags) { v -> set { it.copy(useHashtags = v) } }
            if (s.useHashtags) Field("Hashtags", s.hashtags, "e.g. dubaifitness, uaecoach (without #)") { v -> set { it.copy(hashtags = v) } }
            SwitchRow("Seed accounts 🔑", "Accounts that your perfect examples follow. Needs the spare login.", s.useSeeds) { v -> set { it.copy(useSeeds = v) } }
            if (s.useSeeds) Field("Seed accounts", s.seedAccounts, "Usernames of 1–5 accounts that are exactly what you want.") { v -> set { it.copy(seedAccounts = v) } }
            if ((s.useHashtags || s.useLocationPages || s.useSeeds) && !prefs.loggedIn) {
                Hint("🔑 You're not logged in — these sources will be skipped. Settings → Log in with a spare account.")
            }

            // ---------------------------------------------------------------- bio
            Section("Bio")
            Field("Bio contains ANY of", s.bioAny, "Name counts as bio too. Short words like PT match whole words only.") { v -> set { it.copy(bioAny = v) } }
            Field("Bio contains ALL of", s.bioAll) { v -> set { it.copy(bioAll = v) } }
            Field("Bio must NOT contain", s.bioExclude) { v -> set { it.copy(bioExclude = v) } }
            Field("Category contains any", s.categories, "Instagram's category label, e.g. Coach, Personal blog, Bakery.", lines = 1) { v -> set { it.copy(categories = v) } }

            // ---------------------------------------------------------------- posts
            Section("Posts (last 12)")
            Field("Posts mention ANY of", s.captionAny) { v -> set { it.copy(captionAny = v) } }
            Field("Posts must NOT mention", s.captionExclude) { v -> set { it.copy(captionExclude = v) } }
            SwitchRow(
                "Must be in one of my locations",
                "Checks bio, business address, post locations and captions for your location names.",
                s.requireLocation,
            ) { v -> set { it.copy(requireLocation = v) } }

            // ---------------------------------------------------------------- account
            Section("Account")
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                NumberField("Min followers", s.minFollowers, Modifier.weight(1f)) { v -> set { it.copy(minFollowers = v) } }
                NumberField("Max followers", s.maxFollowers, Modifier.weight(1f)) { v -> set { it.copy(maxFollowers = v) } }
            }
            NumberField("Min posts", s.minPosts, Modifier.fillMaxWidth()) { v -> set { it.copy(minPosts = v) } }
            Label("Posted within")
            Chips(ACTIVE, s.activeDays) { v -> set { it.copy(activeDays = v) } }
            SwitchRow("Skip private accounts", "", s.skipPrivate) { v -> set { it.copy(skipPrivate = v) } }
            SwitchRow("Skip verified (blue tick)", "", s.skipVerified) { v -> set { it.copy(skipVerified = v) } }
            SwitchRow("Business / creator accounts only", "", s.businessOnly) { v -> set { it.copy(businessOnly = v) } }
            SwitchRow("Must have a link in bio", "", s.needLink) { v -> set { it.copy(needLink = v) } }
            SwitchRow("Must have email or phone", "", s.needContact) { v -> set { it.copy(needContact = v) } }

            // ---------------------------------------------------------------- gender
            Section("Gender (estimate)")
            Chips(GENDERS, s.gender) { v -> set { it.copy(gender = v) } }
            if (s.gender != "any") SwitchRow(
                "Keep accounts where gender is unclear",
                "Brands and usernames without a real name are often unclear.",
                s.keepUnknownGender,
            ) { v -> set { it.copy(keepUnknownGender = v) } }
            Hint("Guessed from the name and bio (and by the AI if you added a key). Some guesses will be wrong — you can fix them by tapping an account.")

            // ---------------------------------------------------------------- AI
            Section("AI judge (optional)")
            Field(
                "Describe the perfect account",
                s.aiDescription,
                if (prefs.aiReady) "The AI scores every account that passes your filters against this."
                else "Add a free Gemini key in Settings to use this.",
                lines = 3,
            ) { v -> set { it.copy(aiDescription = v) } }
            if (s.aiDescription.isNotBlank()) {
                Label("Minimum AI score: ${s.aiMinScore}/10")
                Slider(
                    value = s.aiMinScore.toFloat(),
                    onValueChange = { v -> set { it.copy(aiMinScore = v.roundToInt()) } },
                    valueRange = 1f..10f, steps = 8,
                )
            }

            // ---------------------------------------------------------------- run
            Section("Running")
            SwitchRow("Only new accounts", "Skip accounts already in your results.", s.onlyNew) { v -> set { it.copy(onlyNew = v) } }
            Label("Run automatically")
            Chips(SCHEDULE, s.scheduleHours) { v -> set { it.copy(scheduleHours = v) } }
            Hint("Runs in the background and notifies you about new accounts.")

            Spacer(Modifier.height(20.dp))
            Button(
                onClick = {
                    val saved = save()
                    if (Finder.isRunning) toast(ctx, "Another search is running — wait for it or stop it")
                    else { Runner.runNow(ctx, saved.id); toast(ctx, "Started — you can close the app"); onRan() }
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Save & run now") }
            OutlinedButton(onClick = { save(); toast(ctx, "Saved"); onBack() }, modifier = Modifier.fillMaxWidth()) { Text("Save") }
            if (id != "new") TextButton(
                onClick = {
                    val copy = save().copy(id = Search().id, name = s.name.ifBlank { "Search" } + " (copy)", lastRun = 0, lastStatus = "")
                    store.saveSearch(copy); toast(ctx, "Duplicated"); onBack()
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Duplicate this search") }
            Spacer(Modifier.height(24.dp))
        }
    }
}
