@file:OptIn(ExperimentalMaterial3Api::class)

package com.nmr.instafinder.ui

import android.content.Intent
import android.net.Uri
import android.provider.Settings as AndroidSettings
import android.webkit.CookieManager
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Prefs
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.work.Runner

private val SPEEDS = listOf(0 to "Careful", 1 to "Normal", 2 to "Fast")

@Composable
fun SettingsScreen(onBack: () -> Unit, onLogin: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    val store = remember { Store(ctx) }
    val version by Events.version.collectAsState()
    val loggedIn = remember(version) { prefs.loggedIn }
    val igUser = remember(version) { prefs.igUser }
    var key by remember { mutableStateOf(prefs.apiKey) }
    var model by remember { mutableStateOf(prefs.model) }
    var speed by remember { mutableIntStateOf(prefs.speed) }
    var wifi by remember { mutableStateOf(prefs.wifiOnly) }
    var cacheSize by remember { mutableIntStateOf(store.cacheSize()) }

    fun saveAndBack() {
        prefs.apiKey = key
        prefs.model = model
        prefs.speed = speed
        if (wifi != prefs.wifiOnly) { prefs.wifiOnly = wifi; Runner.applySchedules(ctx) }
        onBack()
    }
    androidx.activity.compose.BackHandler { saveAndBack() }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Settings") },
                navigationIcon = { IconButton(onClick = { saveAndBack() }) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
                actions = { TextButton(onClick = { saveAndBack() }) { Text("Save") } },
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).imePadding().verticalScroll(rememberScrollState()).padding(16.dp)) {
            Section("Instagram login (optional)")
            Text(
                if (loggedIn) "Logged in${if (igUser.isNotBlank()) " as @$igUser" else ""} ✓" else "Not logged in",
                fontWeight = FontWeight.SemiBold,
            )
            Hint(
                "Profiles and web search work without a login. Hashtags, location pages and seed accounts need one, " +
                    "and a login makes Instagram block you less. ALWAYS use a spare account, never your main one — " +
                    "Instagram can restrict accounts that look automated. The app keeps only the login cookie, not your password."
            )
            if (loggedIn) OutlinedButton(
                onClick = {
                    prefs.igCookie = ""; prefs.igUser = ""
                    CookieManager.getInstance().removeAllCookies(null)
                    Events.changed(); toast(ctx, "Logged out")
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Log out") }
            else Button(onClick = onLogin, modifier = Modifier.fillMaxWidth()) { Text("Log in with a spare account") }

            Section("Speed")
            Chips(SPEEDS, speed) { speed = it }
            Hint(
                when (speed) {
                    0 -> "9–16 s between profiles. Slowest, least likely to get limited."
                    2 -> "2.5–5 s between profiles. Faster, but Instagram may limit you sooner."
                    else -> "5–10 s between profiles. A good balance."
                }
            )
            SwitchRow("Automatic runs only on Wi-Fi", "Applies to searches set to run automatically.", wifi) { wifi = it }

            Section("AI judge (Gemini, free)")
            OutlinedTextField(
                key, { key = it.trim() },
                label = { Text("Gemini API key") },
                singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth(),
            )
            TextButton(onClick = { openUrl(ctx, "https://aistudio.google.com/apikey") }) { Text("Get a free key at Google AI Studio") }
            Hint("Used to score accounts against your description and to guess gender when the name is unclear.")
            OutlinedTextField(
                model, { model = it.trim() },
                label = { Text("Gemini model (advanced)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
            )
            Hint("Leave as ${Prefs.DEFAULT_MODEL} unless the app says the model wasn't found.")

            Section("Storage")
            Hint("$cacheSize profiles saved. Saved profiles are reused for 14 days, so changing filters and running again costs no extra Instagram requests.")
            OutlinedButton(
                onClick = { store.clearCache(); cacheSize = 0; toast(ctx, "Cleared") },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Clear saved profiles") }

            Section("Background")
            OutlinedButton(
                onClick = {
                    ctx.startActivity(Intent(AndroidSettings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
                },
                modifier = Modifier.fillMaxWidth(),
            ) { Text("Open App info (set Battery → Unrestricted)") }
            Hint("Needed for automatic runs on some phones (Samsung, Xiaomi, etc.).")
            Spacer(Modifier.height(24.dp))
        }
    }
}
