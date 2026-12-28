@file:OptIn(ExperimentalMaterial3Api::class)

package com.nmr.instafinder.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Gender
import com.nmr.instafinder.data.MatchStatus
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.work.RunState

@Composable
fun DetailScreen(username: String, onBack: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val version by Events.version.collectAsState()
    val m = remember(version) { store.match(username) }
    val profile = remember(username) { store.cachedProfile(username) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("@$username") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        }
    ) { pad ->
        if (m == null) {
            Text("This account was deleted.", Modifier.padding(pad).padding(24.dp))
            return@Scaffold
        }
        Column(Modifier.padding(pad).verticalScroll(rememberScrollState()).padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.picUrl, 72.dp)
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(m.fullName.ifBlank { "@${m.username}" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (m.category.isNotBlank()) Text(m.category, style = MaterialTheme.typography.bodySmall)
                    Text(
                        "${count(m.followers)} followers · ${count(m.posts)} posts" +
                            (if (m.lastPostAt > 0) " · posted ${ago(m.lastPostAt)}" else ""),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { openInstagram(ctx, m.username) }, modifier = Modifier.weight(1f)) { Text("Open in Instagram") }
                OutlinedButton(onClick = { copy(ctx, m.username) }) { Text("Copy @") }
            }

            if (m.bio.isNotBlank()) {
                Section("Bio")
                SelectionContainer { Text(m.bio) }
            }
            if (m.email.isNotBlank() || m.phone.isNotBlank() || m.link.isNotBlank()) {
                Section("Contact")
                if (m.email.isNotBlank()) TextButton(onClick = { copy(ctx, m.email) }) { Text("✉️ ${m.email}  (tap to copy)") }
                if (m.phone.isNotBlank()) TextButton(onClick = { copy(ctx, m.phone) }) { Text("📞 ${m.phone}  (tap to copy)") }
                if (m.link.isNotBlank()) TextButton(onClick = { openUrl(ctx, m.link) }) { Text("🔗 ${m.link}") }
            }

            Section("Why it matched")
            if (m.aiScore >= 0) Row(verticalAlignment = Alignment.CenterVertically) {
                ScoreChip(m.aiScore); Spacer(Modifier.width(8.dp)); Text(m.aiReason, style = MaterialTheme.typography.bodySmall)
            }
            Text(m.why, style = MaterialTheme.typography.bodySmall)
            Text("Found via ${m.foundVia} · search \"${m.searchName}\" · ${ago(m.foundAt)}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

            Section("Gender (tap to correct)")
            Chips(Gender.entries.map { it to "${it.emoji} ${it.label}" }, m.gender) { g ->
                store.updateMatch(m.username) { it.copy(gender = g, genderManual = true) }
            }
            if (m.genderManual) Hint("Set by you.") else Hint("Estimated from the name and bio.")

            Section("Status")
            Chips(
                listOf(MatchStatus.NEW to "New", MatchStatus.SAVED to "⭐ Saved", MatchStatus.CONTACTED to "✓ Contacted", MatchStatus.SKIPPED to "Skipped"),
                m.status,
            ) { st -> store.updateMatch(m.username) { it.copy(status = st) } }

            val caps = profile?.captions.orEmpty()
            if (caps.isNotEmpty()) {
                Section("Recent posts")
                caps.take(6).forEach {
                    Text("• " + it.take(300), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 3.dp))
                }
            }

            Spacer(Modifier.height(24.dp))
            TextButton(onClick = { store.deleteMatches { it.username == m.username }; onBack() }, modifier = Modifier.fillMaxWidth()) {
                Text("Delete from results")
            }
        }
    }
}

@Composable
fun LogScreen(onBack: () -> Unit) {
    val run by RunState.flow.collectAsState()
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Run log") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (run.running) RunCard(run, onLog = {})
            if (run.log.isEmpty()) Text("No run yet in this session.", Modifier.padding(24.dp))
            LazyColumn(contentPadding = PaddingValues(12.dp), reverseLayout = true) {
                items(run.log.reversed()) { line ->
                    Text(line, style = MaterialTheme.typography.bodySmall, fontFamily = FontFamily.Monospace,
                        modifier = Modifier.padding(vertical = 2.dp))
                }
            }
        }
    }
}
