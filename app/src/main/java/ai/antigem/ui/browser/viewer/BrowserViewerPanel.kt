package ai.antigem.ui.browser.viewer

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.view.ViewGroup
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import ai.antigem.i18n.L
import ai.antigem.theme.ClaudeTerracotta
import ai.antigem.theme.isAppInDarkTheme
import ai.antigem.ui.browser.BrowserSessionManager
import ai.antigem.ui.browser.BrowserTabSession
import ai.antigem.ui.browser.mcp.BrowserAgentOverlay
import ai.antigem.ui.browser.mcp.BrowserJsDialogCard
import kotlinx.coroutines.delay

/**
 * Embeddable live browser panel for the chat. Place [BrowserViewerHost] once in a chat scaffold: it stays out of
 * the way until an agent browses or shows a page preview, then docks above the composer (or fills the screen when
 * the user asks for fullscreen). The same module works with the in-app WebView browser, previews, and a remote
 * Playwright/Chromium sidecar over WebSocket.
 */
@Composable
fun BrowserViewerHost(chatVisible: Boolean) {
    val c = BrowserViewerController
    LaunchedEffect(chatVisible) {
        if (!chatVisible && c.fullscreen) c.setFullscreenMode(false)
    }
    if (!chatVisible || !c.visible || c.source == BrowserViewerSource.NONE) return
    if (c.fullscreen) {
        Dialog(
            onDismissRequest = { c.setFullscreenMode(false) },
            properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
        ) {
            Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                Box(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.systemBars)) {
                    BrowserViewerPanel(Modifier.fillMaxSize(), fullscreen = true)
                }
            }
        }
    } else {
        val cfg = LocalConfiguration.current
        val panelHeight = when {
            cfg.screenWidthDp >= 600 -> 280.dp
            cfg.screenHeightDp < 500 -> 170.dp
            else -> 210.dp
        }
        BrowserViewerPanel(
            modifier = Modifier.fillMaxWidth().height(panelHeight).padding(horizontal = 8.dp, vertical = 4.dp),
            fullscreen = false
        )
    }
}

@Composable
private fun BrowserViewerPanel(modifier: Modifier = Modifier, fullscreen: Boolean = false) {
    val c = BrowserViewerController
    val source = c.source
    val scheme = MaterialTheme.colorScheme
    val sessionManager = BrowserSessionManager.instance
    val nativeTabs = sessionManager.tabs
    val nativeActiveId = sessionManager.activeTabId
    val nativeTab: BrowserTabSession? = if (source == BrowserViewerSource.NATIVE) {
        nativeTabs.firstOrNull { it.id == c.nativeTabId }
            ?: nativeTabs.firstOrNull { it.id == nativeActiveId }
            ?: nativeTabs.lastOrNull()
    } else null

    val title: String
    val pageUrl: String
    val loading: Boolean
    val progress: Int
    val error: String?
    when (source) {
        BrowserViewerSource.NATIVE -> {
            title = c.caption?.takeIf { it.isNotBlank() }
                ?: nativeTab?.title?.takeIf { it.isNotBlank() }
                ?: L.browser.viewer.aiBrowsing
            pageUrl = nativeTab?.url.orEmpty()
            loading = nativeTab?.isLoading == true
            progress = nativeTab?.progress ?: 0
            error = nativeTab?.lastError?.description?.takeIf { it.isNotBlank() }
        }
        BrowserViewerSource.REMOTE -> {
            title = c.caption?.takeIf { it.isNotBlank() }
                ?: c.remoteTitle.ifBlank { c.remotePageUrl.ifBlank { L.browser.viewer.liveBrowser } }
            pageUrl = c.remotePageUrl
            loading = c.remoteLoading
            progress = c.remoteProgress
            error = c.remoteError
        }
        BrowserViewerSource.PREVIEW -> {
            title = c.caption?.takeIf { it.isNotBlank() }
                ?: c.previewTitle.ifBlank { c.previewPageUrl.ifBlank { L.browser.viewer.pagePreview } }
            pageUrl = c.previewPageUrl.ifBlank { c.previewUrl }
            loading = c.previewLoading
            progress = c.previewProgress
            error = c.previewError
        }
        else -> return
    }

    LaunchedEffect(loading, c.visible) {
        while (loading && c.visible) {
            c.keepAlive()
            delay(1500)
        }
    }

    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(if (fullscreen) 0.dp else 14.dp),
        tonalElevation = 3.dp,
        shadowElevation = if (fullscreen) 0.dp else 3.dp,
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.onSurface.copy(alpha = 0.10f))
    ) {
        Column(Modifier.fillMaxSize()) {
            // Header: what the agent is doing, source badge and viewer controls
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(scheme.surfaceVariant.copy(alpha = 0.55f))
                    .padding(start = 10.dp, end = 2.dp, top = 2.dp, bottom = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Outlined.Language, contentDescription = null, tint = ClaudeTerracotta, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(6.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = title,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = scheme.onSurface
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        val badge = when {
                            c.paused -> L.browser.viewer.paused
                            source == BrowserViewerSource.REMOTE -> L.browser.viewer.liveBrowser
                            source == BrowserViewerSource.PREVIEW -> L.browser.viewer.pagePreview
                            else -> L.browser.viewer.aiBrowsing
                        }
                        Text(
                            text = badge,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Medium,
                            color = if (c.paused) ai.antigem.theme.AppColors.warning else ClaudeTerracotta,
                            maxLines = 1
                        )
                        if (loading) {
                            Text(
                                text = " · " + L.browser.viewer.loadProgress(progress.coerceIn(0, 100)),
                                fontSize = 10.sp,
                                color = scheme.onSurface.copy(alpha = 0.6f),
                                maxLines = 1
                            )
                        }
                    }
                }
                ViewerIconButton(
                    icon = if (c.paused) Icons.Filled.PlayArrow else Icons.Filled.Pause,
                    description = if (c.paused) L.browser.viewer.resume else L.browser.viewer.pause,
                    tint = if (c.paused) ClaudeTerracotta else null
                ) { if (c.paused) c.resume() else c.pause() }
                ViewerIconButton(Icons.Filled.Stop, L.browser.viewer.stop, tint = scheme.error) { c.stop() }
                ViewerIconButton(
                    icon = if (fullscreen) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                    description = if (fullscreen) L.browser.viewer.exitFullscreen else L.browser.viewer.fullscreen
                ) { c.toggleFullscreen() }
                ViewerIconButton(Icons.Filled.Close, L.browser.viewer.hideViewer) { c.hide() }
            }

            // Open tabs: switch between the real tabs of the browser or the remote sidecar
            when (source) {
                BrowserViewerSource.NATIVE -> if (nativeTabs.isNotEmpty()) {
                    val currentId = nativeTab?.id ?: nativeActiveId
                    ViewerTabStrip(
                        tabs = nativeTabs.map { ViewerTabItem(it.id, it.title, it.url) },
                        activeId = currentId
                    ) { id -> c.nativeSwitchTab(id) }
                }
                BrowserViewerSource.REMOTE -> if (c.remoteTabs.isNotEmpty()) {
                    val currentId = c.remoteActiveTabId.ifBlank {
                        c.remoteTabs.firstOrNull { it.active }?.id ?: c.remoteTabs.first().id
                    }
                    ViewerTabStrip(
                        tabs = c.remoteTabs.map { ViewerTabItem(it.id, it.title, it.url) },
                        activeId = currentId
                    ) { id -> c.remoteSwitchTab(id) }
                }
                else -> Unit
            }

            // Embedded navigation and current URL
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                when (source) {
                    BrowserViewerSource.NATIVE -> {
                        val tab = nativeTab
                        ViewerNavButton(Icons.Outlined.ArrowBack, L.browser.viewer.back, enabled = tab?.canGoBack == true) { c.nativeBack() }
                        ViewerNavButton(Icons.Outlined.ArrowForward, L.browser.viewer.forward, enabled = tab?.canGoForward == true) { c.nativeForward() }
                        ViewerNavButton(Icons.Outlined.Refresh, L.browser.viewer.reload, enabled = tab != null) { c.nativeReload() }
                    }
                    BrowserViewerSource.REMOTE -> {
                        ViewerNavButton(Icons.Outlined.ArrowBack, L.browser.viewer.back, enabled = c.remoteConnected) { c.remoteBack() }
                        ViewerNavButton(Icons.Outlined.ArrowForward, L.browser.viewer.forward, enabled = c.remoteConnected) { c.remoteForward() }
                        ViewerNavButton(Icons.Outlined.Refresh, L.browser.viewer.reload, enabled = c.remoteConnected) { c.remoteReload() }
                    }
                    BrowserViewerSource.PREVIEW -> {
                        ViewerNavButton(Icons.Outlined.ArrowBack, L.browser.viewer.back, enabled = c.previewBackEnabled) { c.previewBack?.invoke() }
                        ViewerNavButton(Icons.Outlined.ArrowForward, L.browser.viewer.forward, enabled = c.previewForwardEnabled) { c.previewForward?.invoke() }
                        ViewerNavButton(Icons.Outlined.Refresh, L.browser.viewer.reload, enabled = true) { c.previewReload?.invoke() }
                    }
                    else -> Unit
                }
                Surface(
                    modifier = Modifier.weight(1f).padding(horizontal = 2.dp),
                    shape = RoundedCornerShape(50),
                    color = scheme.surfaceVariant.copy(alpha = 0.6f)
                ) {
                    Text(
                        text = pageUrl.ifBlank { L.browser.viewer.noPage },
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = scheme.onSurface.copy(alpha = 0.75f),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Loading progress
            if (loading) {
                Box(Modifier.fillMaxWidth().height(2.dp)) {
                    if (progress > 0) {
                        LinearProgressIndicator(
                            progress = { (progress / 100f).coerceIn(0f, 1f) },
                            modifier = Modifier.fillMaxSize(),
                            color = ClaudeTerracotta,
                            trackColor = Color.Transparent
                        )
                    } else {
                        LinearProgressIndicator(
                            modifier = Modifier.fillMaxSize(),
                            color = ClaudeTerracotta,
                            trackColor = Color.Transparent
                        )
                    }
                }
            }

            // Page load or action error
            val err = error?.takeIf { it.isNotBlank() }
            if (err != null && !loading) {
                Row(
                    Modifier.fillMaxWidth().background(scheme.errorContainer).padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = scheme.onErrorContainer, modifier = Modifier.size(14.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = L.browser.viewer.pageError + ": " + err,
                        color = scheme.onErrorContainer,
                        fontSize = 11.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }

            // The real page (native WebView, remote frames or preview WebView) and its agent overlay
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(if (source == BrowserViewerSource.REMOTE) Color.Black else scheme.surface)
            ) {
                when (source) {
                    BrowserViewerSource.NATIVE -> NativeViewerPage(nativeTab, Modifier.fillMaxSize())
                    BrowserViewerSource.REMOTE -> RemoteViewerPage(Modifier.fillMaxSize())
                    BrowserViewerSource.PREVIEW -> PreviewViewerPage(Modifier.fillMaxSize())
                    else -> Unit
                }
                if (c.paused) {
                    Box(
                        Modifier
                            .align(Alignment.TopCenter)
                            .padding(top = 8.dp)
                            .background(Color(0xE6202020), RoundedCornerShape(50))
                            .padding(horizontal = 12.dp, vertical = 5.dp)
                    ) {
                        Text(L.browser.viewer.paused, color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

/** Hosts the real [BrowserTabSession.webView] of the in-app browser while the viewer is visible in the chat. */
@Composable
private fun NativeViewerPage(tab: BrowserTabSession?, modifier: Modifier = Modifier) {
    if (tab == null) {
        Box(modifier, contentAlignment = Alignment.Center) {
            Text(L.browser.viewer.noPage, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f))
        }
        return
    }
    val c = BrowserViewerController
    val manager = BrowserSessionManager.instance
    val isDark = isAppInDarkTheme()
    DisposableEffect(tab.id) {
        c.claimTab(tab.id)
        onDispose { c.releaseTab(tab.id) }
    }
    Box(modifier) {
        AndroidView(
            factory = { ctx ->
                FrameLayout(ctx).apply {
                    layoutParams = ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT)
                }
            },
            update = { container ->
                val wv = manager.ensureWebViewAttached(container.context, tab, isDark)
                if (wv.parent !== container) {
                    (wv.parent as? ViewGroup)?.removeView(wv)
                    container.removeAllViews()
                    wv.layoutParams = FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT)
                    container.addView(wv)
                }
                tab.webView = wv
                wv.setBackgroundColor(android.graphics.Color.WHITE)
                @Suppress("DEPRECATION")
                if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                    runCatching { wv.settings.isAlgorithmicDarkeningAllowed = false }
                } else if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
                    runCatching { wv.settings.forceDark = WebSettings.FORCE_DARK_OFF }
                }
                runCatching { wv.onResume() }
            },
            onRelease = { container -> container.removeAllViews() },
            modifier = Modifier.fillMaxSize()
        )
        // Same cursor, clicks, typing, search, selection, scroll and caption overlay as in the browser screen
        BrowserAgentOverlay(tab.id, modifier = Modifier.fillMaxSize(), topInset = 8.dp)
        BrowserJsDialogCard(tab, Modifier.fillMaxSize())
    }
}

/** Shows real JPEG frames streamed by the remote Playwright/Chromium sidecar. */
@Composable
private fun RemoteViewerPage(modifier: Modifier = Modifier) {
    val c = BrowserViewerController
    val frame: Bitmap? = c.remoteFrame
    Box(modifier, contentAlignment = Alignment.Center) {
        if (frame != null) {
            val image = remember(frame) { frame.asImageBitmap() }
            Image(
                bitmap = image,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Fit
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.padding(16.dp)
            ) {
                val failed = c.remoteError != null && !c.remoteConnected
                if (failed) {
                    Icon(Icons.Filled.Warning, contentDescription = null, tint = MaterialTheme.colorScheme.error)
                    Text(L.browser.viewer.connectionFailed, color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                    Text(
                        text = c.remoteError.orEmpty(),
                        color = Color.White.copy(alpha = 0.75f),
                        fontSize = 11.sp,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                        textAlign = TextAlign.Center
                    )
                    TextButton(onClick = { c.reconnectRemote() }) { Text(L.browser.viewer.retry) }
                } else {
                    androidx.compose.material3.CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                        color = ClaudeTerracotta
                    )
                    Text(
                        text = if (c.remoteConnected) L.browser.viewer.waitingForPage else L.browser.viewer.connecting,
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

/** Shows a page preview (URL or inline HTML) in a real WebView embedded in the chat. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun PreviewViewerPage(modifier: Modifier = Modifier) {
    val c = BrowserViewerController
    val startUrl = c.previewUrl
    val startHtml = c.previewHtml
    val pageKey = startUrl + "|" + (startHtml?.hashCode() ?: 0) + "|" + (startHtml?.length ?: 0)
    var webView by remember { mutableStateOf<WebView?>(null) }

    fun loadPreview(view: WebView) {
        c.updatePreviewLoading(true, url = if (startHtml != null) "" else startUrl, clearError = true)
        c.updatePreviewHistory(false, false)
        if (startHtml != null) {
            view.loadDataWithBaseURL(startUrl.ifBlank { "about:blank" }, startHtml, "text/html", "UTF-8", null)
        } else if (startUrl.isNotBlank()) {
            view.loadUrl(startUrl)
        } else {
            c.updatePreviewLoading(false)
        }
    }

    AndroidView(
        modifier = modifier,
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                settings.useWideViewPort = true
                settings.mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
                setBackgroundColor(android.graphics.Color.WHITE)
                webChromeClient = object : WebChromeClient() {
                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                        c.updatePreviewProgress(newProgress)
                    }

                    override fun onReceivedTitle(view: WebView?, title: String?) {
                        if (!title.isNullOrBlank()) c.updatePreviewTitle(title)
                    }
                }
                webViewClient = object : WebViewClient() {
                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                        c.updatePreviewLoading(true, url = url ?: startUrl, clearError = true)
                        c.updatePreviewHistory(view?.canGoBack() == true, view?.canGoForward() == true)
                    }

                    override fun onPageFinished(view: WebView?, url: String?) {
                        c.updatePreviewLoading(false, url = url ?: startUrl)
                        c.updatePreviewHistory(view?.canGoBack() == true, view?.canGoForward() == true)
                    }

                    override fun doUpdateVisitedHistory(view: WebView?, url: String?, isReload: Boolean) {
                        if (url != null) c.updatePreviewUrl(url)
                        c.updatePreviewHistory(view?.canGoBack() == true, view?.canGoForward() == true)
                    }

                    override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                        if (request == null || request.isForMainFrame) {
                            val msg = error?.description?.toString()?.takeIf { it.isNotBlank() } ?: L.browser.viewer.pageError
                            c.updatePreviewLoading(false, error = msg)
                        }
                    }

                    override fun onReceivedHttpError(view: WebView?, request: WebResourceRequest?, errorResponse: WebResourceResponse?) {
                        if (request != null && request.isForMainFrame == true) {
                            val code = errorResponse?.statusCode ?: 0
                            if (code >= 400) c.updatePreviewLoading(false, error = "HTTP $code")
                        }
                    }
                }
                tag = pageKey
                webView = this
                loadPreview(this)
            }
        },
        update = { view ->
            if (webView !== view) webView = view
            if (view.tag != pageKey) {
                view.tag = pageKey
                loadPreview(view)
            }
        },
        onRelease = { view ->
            if (webView === view) webView = null
            runCatching { view.stopLoading(); view.destroy() }
        }
    )

    DisposableEffect(pageKey) {
        c.setPreviewActions(
            back = { webView?.let { if (it.canGoBack()) it.goBack() } },
            forward = { webView?.let { if (it.canGoForward()) it.goForward() } },
            reload = { webView?.let { it.reload() } }
        )
        onDispose { c.clearPreviewActions() }
    }
}

private data class ViewerTabItem(val id: String, val title: String, val url: String)

@Composable
private fun ViewerTabStrip(tabs: List<ViewerTabItem>, activeId: String?, onSelect: (String) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 6.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.spacedBy(5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        tabs.forEach { tab ->
            val active = tab.id == activeId
            val label = tab.title.takeIf { it.isNotBlank() && it != tab.url }
                ?: tab.url.substringAfter("://").substringBefore("/").ifBlank { L.browser.viewer.tab }
            Surface(
                onClick = { onSelect(tab.id) },
                shape = RoundedCornerShape(50),
                color = if (active) ClaudeTerracotta.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                border = if (active) BorderStroke(1.dp, ClaudeTerracotta.copy(alpha = 0.55f)) else null
            ) {
                Text(
                    text = label,
                    fontSize = 10.5.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    color = if (active) ClaudeTerracotta else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.75f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp).widthIn(max = 132.dp)
                )
            }
        }
    }
}

@Composable
private fun ViewerIconButton(icon: ImageVector, description: String, tint: Color? = null, onClick: () -> Unit) {
    IconButton(onClick = onClick, modifier = Modifier.size(32.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = tint ?: MaterialTheme.colorScheme.onSurface.copy(alpha = 0.8f),
            modifier = Modifier.size(17.dp)
        )
    }
}

@Composable
private fun ViewerNavButton(icon: ImageVector, description: String, enabled: Boolean = true, onClick: () -> Unit) {
    IconButton(onClick = onClick, enabled = enabled, modifier = Modifier.size(30.dp)) {
        Icon(
            imageVector = icon,
            contentDescription = description,
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 0.75f else 0.25f),
            modifier = Modifier.size(16.dp)
        )
    }
}
