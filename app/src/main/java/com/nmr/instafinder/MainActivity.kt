package com.nmr.instafinder

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import com.nmr.instafinder.ui.AppTheme
import com.nmr.instafinder.ui.DetailScreen
import com.nmr.instafinder.ui.EditSearchScreen
import com.nmr.instafinder.ui.LogScreen
import com.nmr.instafinder.ui.LoginScreen
import com.nmr.instafinder.ui.ResultsScreen
import com.nmr.instafinder.ui.SearchesScreen
import com.nmr.instafinder.ui.SettingsScreen
import com.nmr.instafinder.work.Notify
import com.nmr.instafinder.work.Runner

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Notify.ensureChannels(this)
        Runner.applySchedules(this)
        setContent { AppTheme { App() } }
    }
}

/**
 * Simple navigation by a route string:
 * "" results · "searches" · "edit:<id>" · "settings" · "login" · "log" · "detail:<username>"
 */
@Composable
private fun App() {
    var stack by rememberSaveable { mutableStateOf(listOf("")) }
    val screen = stack.last()
    fun go(r: String) { stack = stack + r }
    fun back() { if (stack.size > 1) stack = stack.dropLast(1) }
    fun home() { stack = listOf("") }

    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= 33) permission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    BackHandler(enabled = stack.size > 1) { back() }

    when {
        screen == "" -> ResultsScreen(
            onOpen = { go("detail:$it") },
            onSearches = { go("searches") },
            onSettings = { go("settings") },
            onLog = { go("log") },
        )
        screen == "searches" -> SearchesScreen(onBack = { back() }, onEdit = { go("edit:$it") }, onRan = { home() })
        screen.startsWith("edit:") -> EditSearchScreen(id = screen.removePrefix("edit:"), onBack = { back() }, onRan = { home() })
        screen == "settings" -> SettingsScreen(onBack = { back() }, onLogin = { go("login") })
        screen == "login" -> LoginScreen(onDone = { back() })
        screen == "log" -> LogScreen(onBack = { back() })
        screen.startsWith("detail:") -> DetailScreen(username = screen.removePrefix("detail:"), onBack = { back() })
        else -> LaunchedEffect(screen) { home() }
    }
}
