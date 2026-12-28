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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Search
import com.nmr.instafinder.data.Store
import com.nmr.instafinder.data.items
import com.nmr.instafinder.work.RunState
import com.nmr.instafinder.work.Runner

@Composable
fun SearchesScreen(onBack: () -> Unit, onEdit: (String) -> Unit, onRan: () -> Unit) {
    val ctx = LocalContext.current
    val store = remember { Store(ctx) }
    val version by Events.version.collectAsState()
    val run by RunState.flow.collectAsState()
    val searches = remember(version) { store.searches() }
    var deleting by remember { mutableStateOf<Search?>(null) }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Searches") },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = { onEdit("new") },
                icon = { Icon(Icons.Default.Add, null) },
                text = { Text("New search") },
            )
        },
    ) { pad ->
        LazyColumn(
            Modifier.padding(pad).fillMaxSize(),
            contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 96.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (run.running) item { RunCard(run, onLog = onRan) }
            items(searches, key = { it.id }) { s ->
                Card(onClick = { onEdit(s.id) }, modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(s.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            summary(s),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 3,
                            overflow = TextOverflow.Ellipsis,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Wants ${s.wantedResults} results" +
                                (if (s.scheduleHours > 0) " · auto every ${s.scheduleHours}h" else "") +
                                " · last run ${ago(s.lastRun)}",
                            style = MaterialTheme.typography.labelMedium,
                        )
                        if (s.lastStatus.isNotBlank()) Text(
                            s.lastStatus,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            TextButton(onClick = { deleting = s }) { Text("Delete") }
                            TextButton(onClick = { onEdit(s.id) }) { Text("Edit filters") }
                            Button(
                                onClick = {
                                    Runner.runNow(ctx, s.id)
                                    toast(ctx, "Started — you can close the app")
                                    onRan()
                                },
                                enabled = !run.running,
                            ) { Text("Run") }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { s ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete \"${s.name}\"?") },
            text = { Text("Accounts it already found stay in your results.") },
            confirmButton = {
                TextButton(onClick = { store.deleteSearch(s.id); Runner.applySchedules(ctx); deleting = null }) { Text("Delete") }
            },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } },
        )
    }
}

private fun summary(s: Search): String {
    val parts = mutableListOf<String>()
    items(s.keywords).takeIf { it.isNotEmpty() }?.let { parts += it.joinToString(", ") }
    items(s.locations).takeIf { it.isNotEmpty() }?.let { parts += "in " + it.joinToString(", ") }
    items(s.usernameWords).takeIf { it.isNotEmpty() }?.let { parts += "username: " + it.joinToString(", ") }
    if (s.minFollowers > 0 || s.maxFollowers > 0) {
        parts += "followers ${if (s.minFollowers > 0) count(s.minFollowers) else "0"}–${if (s.maxFollowers > 0) count(s.maxFollowers) else "∞"}"
    }
    if (s.gender != "any") parts += s.gender
    return parts.joinToString(" · ").ifBlank { "No filters yet" }
}
