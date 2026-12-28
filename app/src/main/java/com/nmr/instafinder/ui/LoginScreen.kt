@file:OptIn(ExperimentalMaterial3Api::class)

package com.nmr.instafinder.ui

import android.annotation.SuppressLint
import android.webkit.CookieManager
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import com.nmr.instafinder.data.Events
import com.nmr.instafinder.data.Prefs

/** Instagram's own login page in a browser view. We keep the session cookie once login succeeds. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun LoginScreen(onDone: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx) }
    var finished = false

    fun check(): Boolean {
        val cookie = CookieManager.getInstance().getCookie("https://www.instagram.com") ?: return false
        if (!cookie.contains("sessionid=")) return false
        if (finished) return true
        finished = true
        prefs.igCookie = cookie
        prefs.igUser = Regex("ds_user=([^;]+)").find(cookie)?.groupValues?.get(1) ?: ""
        Events.changed()
        toast(ctx, "Logged in ✓")
        onDone()
        return true
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Log in (spare account)") },
                navigationIcon = { IconButton(onClick = onDone) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back") } },
            )
        }
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize()) {
            Text(
                "Use a spare Instagram account. This screen closes by itself once you're logged in.",
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            )
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { c ->
                    CookieManager.getInstance().setAcceptCookie(true)
                    WebView(c).apply {
                        settings.javaScriptEnabled = true
                        settings.domStorageEnabled = true
                        CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                        webViewClient = object : WebViewClient() {
                            override fun onPageFinished(view: WebView?, url: String?) {
                                CookieManager.getInstance().flush()
                                check()
                            }

                            // Instagram is a single-page app: catch in-page navigation after login too.
                            override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                                CookieManager.getInstance().flush()
                                check()
                            }
                        }
                        loadUrl("https://www.instagram.com/accounts/login/")
                    }
                },
            )
        }
    }
}
