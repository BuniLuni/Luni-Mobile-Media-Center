package com.luni.vr

import android.annotation.SuppressLint
import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView

@SuppressLint("SetJavaScriptEnabled")
fun createWeb(activity: Activity): WebView {
    val web = WebView(activity)
    web.settings.javaScriptEnabled = true
    web.settings.domStorageEnabled = true
    web.settings.mediaPlaybackRequiresUserGesture = false
    web.settings.userAgentString =
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0 Safari/537.36"
    web.webViewClient = WebViewClient()
    web.webChromeClient = object : WebChromeClient() {
        private var custom: View? = null
        override fun onShowCustomView(view: View, callback: CustomViewCallback) {
            custom = view
            activity.addContentView(view, ViewGroup.LayoutParams(-1, -1))
        }
        override fun onHideCustomView() {
            custom?.let { (it.parent as? ViewGroup)?.removeView(it) }
            custom = null
        }
    }
    web.loadUrl("https://www.youtube.com")
    return web
}

@Composable
fun WebScreen(web: WebView) {
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(20.dp), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Chip("Back", Icons.Rounded.ArrowBack) { if (web.canGoBack()) web.goBack() }
            Chip("YouTube", Icons.Rounded.SmartDisplay) { web.loadUrl("https://www.youtube.com") }
            Chip("YouTube Music", Icons.Rounded.MusicNote) { web.loadUrl("https://music.youtube.com") }
            Chip("Reload", Icons.Rounded.Refresh) { web.reload() }
        }
        AndroidView(
            factory = { (web.parent as? ViewGroup)?.removeView(web); web },
            modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, bottom = 20.dp)
        )
    }
}

@Composable
private fun Chip(label: String, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    Row(
        Modifier.vr(RoundedCornerShape(50), onClick).background(C.Glass).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Icon(icon, null, tint = C.Accent, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 18.sp)
    }
}
