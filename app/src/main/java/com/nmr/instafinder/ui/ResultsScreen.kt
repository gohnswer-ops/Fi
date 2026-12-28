@file:OptIn(ExperimentalMaterial3Api::class)

package com.nmr.instafinder.ui

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Gender
import com.nmr.instafinder.data.Match
import com.nmr.instafinder.data.MatchStatus
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.work.RunProgress
import com.nmr.instafinder.work.RunState
import com.nmr.instafinder.work.Runner

private val TABS = listOf(
    MatchStatus.NEW to "New", MatchStatus.SAVED to "⭐ Saved",
    MatchStatus.CONTACTED to "✓ Contacted", MatchStatus.SKIPPED to "Skipped",
)

@Composable
fun ResultsScreen(onOpen: (String) -> Unit, onSearches: () -> Unit, onSettings: () -> Unit, onLog: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val version by Events.version.collectAsState()
    val run by RunState.flow.collectAsState()
    val all = remember(version, run.found) { store.matches() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    var gender by rememberSaveable { mutableStateOf("all") }
    var searchFilter by rememberSaveable { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }

    val searchNames = all.map { it.searchName }.filter { it.isNotBlank() }.distinct()
    val inTab = all.filter { it.status == TABS[tab].first }
    val shown = inTab
        .filter { searchFilter.isBlank() || it.searchName == searchFilter }
        .filter {
            when (gender) {
                "f" -> it.gender == Gender.FEMALE
                "m" -> it.gender == Gender.MALE
                "u" -> it.gender == Gender.UNKNOWN
                else -> true
            }
        }
        .sortedWith(compareByDescending<Match> { it.foundAt })

    val saveCsv = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) runCatching {
            ctx.contentResolver.openOutputStream(uri)?.use { it.write(csv(shown).toByteArray()) }
            toast(ctx, "Saved ${shown.size} accounts")
        }.onFailure { toast(ctx, "Couldn't save: ${it.message}") }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Insta Finder", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = onSearches) { Icon(Icons.Default.Search, "Searches") }
                    IconButton(onClick = onSettings) { Icon(Icons.Default.Settings, "Settings") }
                    Box {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Default.MoreVert, "More") }
                        DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                            DropdownMenuItem(text = { Text("Save list as CSV (${shown.size})") }, onClick = {
                                menu = false; saveCsv.launch("insta-finder-${TABS[tab].second.filter { it.isLetter() }.lowercase()}.csv")
                            })
                            DropdownMenuItem(text = { Text("Share usernames") }, onClick = {
                                menu = false
                                val text = shown.joinToString("\n") { "@${it.username}  ${it.url}" }
                                ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text), "Share"))
                            })
                            DropdownMenuItem(text = { Text("Run log") }, onClick = { menu = false; onLog() })
                            DropdownMenuItem(text = { Text("Delete all in this tab") }, onClick = {
                                menu = false
                                val st = TABS[tab].first
                                store.deleteMatches { it.status == st }
                                toast(ctx, "Deleted")
                            })
                        }
                    }
                }
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            if (run.running) RunCard(run, onLog)
            else if (run.log.isNotEmpty() && run.phase == "Done") {
                Text(
                    run.log.last(),
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
                TABS.forEachIndexed { i, (st, label) ->
                    val n = all.count { it.status == st }
                    Tab(selected = tab == i, onClick = { tab = i }, text = { Text(if (n > 0) "$label ($n)" else label) })
                }
            }
            Row(
                Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                listOf("all" to "All", "f" to "♀ Female", "m" to "♂ Male", "u" to "? Unknown").forEach { (k, l) ->
                    FilterChip(selected = gender == k, onClick = { gender = k }, label = { Text(l) })
                }
                if (searchNames.size > 1) {
                    Spacer(Modifier.width(8.dp))
                    FilterChip(selected = searchFilter.isBlank(), onClick = { searchFilter = "" }, label = { Text("All searches") })
                    searchNames.forEach { n ->
                        FilterChip(selected = searchFilter == n, onClick = { searchFilter = n }, label = { Text(n, maxLines = 1) })
                    }
                }
            }
            if (shown.isEmpty()) {
                Box(Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            when {
                                all.isEmpty() -> "No accounts yet.\nOpen Searches, set your filters and tap Run."
                                inTab.isEmpty() && TABS[tab].first == MatchStatus.NEW -> "No new accounts. Run a search for more."
                                inTab.isEmpty() -> "Nothing here yet."
                                else -> "No accounts match these chips."
                            },
                            textAlign = TextAlign.Center,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (all.isEmpty()) {
                            Spacer(Modifier.height(16.dp))
                            Button(onClick = onSearches) { Text("Open Searches") }
                        }
                    }
                }
            } else {
                Text(
                    "${shown.size} account${if (shown.size == 1) "" else "s"}",
                    modifier = Modifier.padding(horizontal = 16.dp),
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(contentPadding = PaddingValues(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(shown, key = { it.username }) { m ->
                        MatchCard(m, onClick = { onOpen(m.username) }, onStatus = { st -> store.updateMatch(m.username) { it.copy(status = st) } })
                    }
                }
            }
        }
    }
}

@Composable
fun RunCard(run: RunProgress, onLog: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
    ) {
        Column(Modifier.padding(14.dp)) {
            Text(run.searchName, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(run.phase, style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(8.dp))
            if (run.checked == 0 && run.found == 0) LinearProgressIndicator(Modifier.fillMaxWidth())
            else LinearProgressIndicator(
                progress = { (run.found.toFloat() / maxOf(run.wanted, 1)).coerceIn(0f, 1f) },
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${run.found}/${run.wanted} found · ${run.checked}/${run.maxChecks} checked · ${run.candidates} in queue",
                style = MaterialTheme.typography.labelMedium,
            )
            run.log.lastOrNull()?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = onLog) { Text("Show log") }
                OutlinedButton(onClick = { Runner.stop() }) { Text("Stop") }
            }
        }
    }
}

@Composable
private fun MatchCard(m: Match, onClick: () -> Unit, onStatus: (MatchStatus) -> Unit) {
    val ctx = LocalContext.current
    Card(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 14.dp, end = 14.dp, top = 12.dp, bottom = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Avatar(m.picUrl, 48.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("@${m.username}", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (m.fullName.isNotBlank()) Text(m.fullName, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                ScoreChip(m.aiScore)
            }
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Pill("${count(m.followers)} followers")
                GenderChip(m.gender)
                if (m.lastPostAt > 0) Text("posted ${ago(m.lastPostAt)}", style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (m.bio.isNotBlank()) {
                Spacer(Modifier.height(6.dp))
                Text(m.bio, style = MaterialTheme.typography.bodyMedium, maxLines = 3, overflow = TextOverflow.Ellipsis)
            }
            Spacer(Modifier.height(4.dp))
            Text(
                (if (m.aiReason.isNotBlank()) m.aiReason + " · " else "") + m.why,
                style = MaterialTheme.typography.labelMedium,
                fontStyle = FontStyle.Italic,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                when (m.status) {
                    MatchStatus.NEW -> {
                        TextButton(onClick = { onStatus(MatchStatus.SKIPPED) }) { Text("Skip") }
                        TextButton(onClick = { onStatus(MatchStatus.SAVED) }) { Text("⭐ Save") }
                    }
                    MatchStatus.SAVED -> TextButton(onClick = { onStatus(MatchStatus.CONTACTED) }) { Text("✓ Contacted") }
                    else -> TextButton(onClick = { onStatus(MatchStatus.NEW) }) { Text("Back to New") }
                }
                TextButton(onClick = { openInstagram(ctx, m.username) }) { Text("Open") }
            }
        }
    }
}

fun csv(list: List<Match>): String {
    fun q(s: String) = "\"" + s.replace("\"", "\"\"").replace("\n", " ") + "\""
    val head = "username,url,name,followers,posts,gender,ai_score,ai_reason,why,category,email,phone,link,bio,search,status"
    return (listOf(head) + list.map { m ->
        listOf(
            q(m.username), q(m.url), q(m.fullName), m.followers.toString(), m.posts.toString(), q(m.gender.label),
            if (m.aiScore >= 0) m.aiScore.toString() else "", q(m.aiReason), q(m.why), q(m.category), q(m.email),
            q(m.phone), q(m.link), q(m.bio), q(m.searchName), q(m.status.name.lowercase()),
        ).joinToString(",")
    }).joinToString("\n")
}
