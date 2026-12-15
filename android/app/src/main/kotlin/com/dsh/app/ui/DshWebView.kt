package com.dsh.app.ui

import android.annotation.SuppressLint
import android.content.Intent
import android.net.Uri
import android.view.ViewGroup
import android.webkit.CookieManager
import android.webkit.WebChromeClient
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

/**
 * Full-screen embedded Official DSH Web view.
 * Falls back cleanly to external browser if system Android WebView is missing/disabled.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DshWebView(
    url: String,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var webViewError by remember { mutableStateOf<String?>(null) }

    if (webViewError != null) {
        Column(
            modifier = modifier.fillMaxSize().padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text("系统 WebView 不可用", color = DshText, fontSize = 16.sp)
            Spacer(Modifier.height(8.dp))
            Text(webViewError.orEmpty(), color = DshSubtext, fontSize = 12.sp)
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = {
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (_: Exception) {
                }
            }) {
                Text("在系统浏览器中打开", color = DshAccent)
            }
        }
        return
    }

    AndroidView(
        modifier = modifier.fillMaxSize(),
        factory = { ctx ->
            try {
                WebView(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT,
                    )
                    setBackgroundColor(0xFF131315.toInt())
                    settings.apply {
                        javaScriptEnabled = true
                        domStorageEnabled = true
                        mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                        useWideViewPort = true
                        loadWithOverviewMode = true
                    }
                    CookieManager.getInstance().setAcceptCookie(true)
                    CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)
                    webViewClient = WebViewClient()
                    webChromeClient = WebChromeClient()
                    tag = url
                    loadUrl(url)
                }
            } catch (t: Throwable) {
                webViewError = t.message ?: "请先安装或启用 Android System WebView"
                android.view.View(ctx)
            }
        },
        update = { view ->
            if (view is WebView && view.tag != url) {
                view.tag = url
                view.loadUrl(url)
            }
        },
    )
}
