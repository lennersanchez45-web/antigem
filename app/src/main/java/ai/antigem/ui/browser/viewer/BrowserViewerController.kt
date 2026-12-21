package ai.antigem.ui.browser.viewer

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import ai.antigem.ui.browser.BrowserSessionManager
import ai.antigem.ui.browser.BrowserTabSession
import kotlinx.coroutines.CompletableDeferred
import org.json.JSONArray
import org.json.JSONObject

/** Where the chat browser viewer is showing its page from. */
enum class BrowserViewerSource { NONE, NATIVE, REMOTE, PREVIEW }

/** One tab as reported by a remote live-browser sidecar. */
data class RemoteViewerTab(val id: String, val title: String, val url: String, val active: Boolean)

/** The user pressed Stop in the viewer: browser actions are refused until the next user turn. */
class BrowserViewerStoppedException : Exception("Stopped by the user in the browser viewer")

/**
 * Shared state and controls of the embedded browser viewer. It is independent of any agent: the in-app browser
 * MCP, preview helpers and a remote Playwright/Chromium sidecar (over WebSocket) all drive the same small API, so
 * the same panel can be attached to different agents.
 *
 * The viewer only appears while there is browser or preview activity and hides itself after a short linger.
 * Pause holds browser actions (locally through [awaitGate] and in the remote sidecar); Stop cancels page loads
 * and refuses further browser actions until [resetTurn].
 */
object BrowserViewerController {
    private const val LINGER_MS = 7_000L
    private val main = Handler(Looper.getMainLooper())
    private val hideRunnable = Runnable { maybeHide() }

    var visible by mutableStateOf(false)
        private set
    var source by mutableStateOf(BrowserViewerSource.NONE)
        private set
    var fullscreen by mutableStateOf(false)
        private set
    var paused by mutableStateOf(false)
        private set
    var stopped by mutableStateOf(false)
        private set
    var caption by mutableStateOf<String?>(null)

    /** Tab the viewer should show in NATIVE mode; null follows the browser's active tab. */
    var nativeTabId by mutableStateOf<String?>(null)

    /** Tab whose WebView is currently hosted by the chat viewer (so the browser screen must not re-parent it). */
    var claimedNativeTab by mutableStateOf<String?>(null)
        private set

    // ----- preview source -----
    var previewUrl by mutableStateOf("")
        private set
    var previewHtml by mutableStateOf<String?>(null)
        private set
    var previewTitle by mutableStateOf("")
        private set
    var previewPageUrl by mutableStateOf("")
        private set
    var previewLoading by mutableStateOf(false)
        private set
    var previewProgress by mutableStateOf(0)
        private set
    var previewError by mutableStateOf<String?>(null)
        private set
    var previewBackEnabled by mutableStateOf(false)
        private set
    var previewForwardEnabled by mutableStateOf(false)
        private set
    @Volatile internal var previewBack: (() -> Unit)? = null
    @Volatile internal var previewForward: (() -> Unit)? = null
    @Volatile internal var previewReload: (() -> Unit)? = null

    // ----- remote source -----
    var remoteUrl by mutableStateOf("")
        private set
    var remoteConnected by mutableStateOf(false)
        private set
    var remotePageUrl by mutableStateOf("")
        private set
    var remoteTitle by mutableStateOf("")
        private set
    var remoteLoading by mutableStateOf(false)
        private set
    var remoteProgress by mutableStateOf(0)
        private set
    var remoteError by mutableStateOf<String?>(null)
        private set
    var remoteTabs by mutableStateOf<List<RemoteViewerTab>>(emptyList())
        private set
    var remoteActiveTabId by mutableStateOf("")
        private set
    var remoteFrame by mutableStateOf<Bitmap?>(null)
        private set
    private var remoteClient: RemoteBrowserViewerClient? = null

    private val lock = Any()
    private var resumeSignal: CompletableDeferred<Unit>? = null
    @Volatile private var haltFlag = false

    // ======================= threading & auto-hide =======================

    private fun onMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) block() else main.post(block)
    }

    private fun touch() {
        if (!visible) return
        main.removeCallbacks(hideRunnable)
        main.postDelayed(hideRunnable, LINGER_MS)
    }

    /** Keeps the viewer alive while a page is still loading or the user paused it. */
    fun keepAlive() = onMain { touch() }

    private fun maybeHide() {
        if (!visible) return
        if (stopped) {
            hideInternal()
            return
        }
        if (paused || fullscreen) {
            main.postDelayed(hideRunnable, 1200)
            return
        }
        hideInternal()
    }

    private fun hideInternal() {
        main.removeCallbacks(hideRunnable)
        visible = false
        fullscreen = false
        paused = false
        resumeWaiters()
        caption = null
        val was = source
        source = BrowserViewerSource.NONE
        nativeTabId = null
        if (was == BrowserViewerSource.REMOTE) disconnectRemoteLocked()
        if (was == BrowserViewerSource.PREVIEW) clearPreviewLocked()
    }

    // ======================= native source =======================

    /** Called by the browser MCP indicator on every action: shows the viewer and restarts its linger timer. */
    fun onNativeActivity(tabId: String? = null, caption: String? = null) {
        if (stopped) return
        onMain {
            if (stopped) return@onMain
            val was = source
            if (was == BrowserViewerSource.REMOTE) disconnectRemoteLocked()
            if (was == BrowserViewerSource.PREVIEW) clearPreviewLocked()
            source = BrowserViewerSource.NATIVE
            if (!tabId.isNullOrBlank()) nativeTabId = tabId
            if (!caption.isNullOrBlank()) this.caption = caption
            visible = true
            touch()
        }
    }

    fun showNative(tabId: String? = null, caption: String? = null) = onNativeActivity(tabId, caption)

    private fun nativeTab(): BrowserTabSession? {
        val m = BrowserSessionManager.instance
        return m.tabs.firstOrNull { it.id == nativeTabId }
            ?: m.tabs.firstOrNull { it.id == m.activeTabId }
            ?: m.tabs.lastOrNull()
    }

    fun nativeSwitchTab(tabId: String) = onMain {
        if (BrowserSessionManager.instance.switchTab(tabId)) {
            nativeTabId = tabId
            touch()
        }
    }

    fun nativeBack() = onMain {
        nativeTab()?.let { BrowserSessionManager.instance.goBackTab(it.id) }
        touch()
    }

    fun nativeForward() = onMain {
        nativeTab()?.let { BrowserSessionManager.instance.goForwardTab(it.id) }
        touch()
    }

    fun nativeReload() = onMain {
        nativeTab()?.let { BrowserSessionManager.instance.reloadTab(it.id) }
        touch()
    }

    // ======================= preview source =======================

    /** Shows a page preview (URL or inline HTML) in the chat viewer. It hides itself after inactivity. */
    fun showPreview(url: String = "", html: String? = null, title: String = "") {
        if (stopped) return
        onMain {
            if (stopped) return@onMain
            if (source == BrowserViewerSource.REMOTE) disconnectRemoteLocked()
            val was = source
            if (was == BrowserViewerSource.PREVIEW) clearPreviewLocked()
            source = BrowserViewerSource.PREVIEW
            previewUrl = url
            previewHtml = html
            previewTitle = title
            previewPageUrl = if (html != null) "" else url
            previewLoading = true
            previewProgress = 0
            previewError = null
            previewBackEnabled = false
            previewForwardEnabled = false
            caption = null
            visible = true
            touch()
        }
    }

    private fun clearPreviewLocked() {
        previewBack = null
        previewForward = null
        previewReload = null
        previewUrl = ""
        previewHtml = null
        previewTitle = ""
        previewPageUrl = ""
        previewLoading = false
        previewProgress = 0
        previewError = null
        previewBackEnabled = false
        previewForwardEnabled = false
    }

    fun updatePreviewUrl(url: String) = onMain {
        if (source == BrowserViewerSource.PREVIEW) { previewPageUrl = url; touch() }
    }

    fun updatePreviewTitle(title: String) = onMain {
        if (source == BrowserViewerSource.PREVIEW) { previewTitle = title; touch() }
    }

    fun updatePreviewProgress(progress: Int) = onMain {
        if (source == BrowserViewerSource.PREVIEW) { previewProgress = progress.coerceIn(0, 100); touch() }
    }

    fun updatePreviewLoading(loading: Boolean, url: String? = null, error: String? = null, clearError: Boolean = false) = onMain {
        if (source != BrowserViewerSource.PREVIEW) return@onMain
        if (url != null) previewPageUrl = url
        previewLoading = loading
        if (loading) previewProgress = previewProgress.coerceIn(0, 99)
        else previewProgress = 100
        if (clearError) previewError = null
        if (error != null) previewError = error
        touch()
    }

    fun updatePreviewHistory(canBack: Boolean, canForward: Boolean) = onMain {
        if (source == BrowserViewerSource.PREVIEW) {
            previewBackEnabled = canBack
            previewForwardEnabled = canForward
            touch()
        }
    }

    fun setPreviewActions(back: () -> Unit, forward: () -> Unit, reload: () -> Unit) {
        previewBack = back
        previewForward = forward
        previewReload = reload
    }

    fun clearPreviewActions() {
        previewBack = null
        previewForward = null
        previewReload = null
    }

    // ======================= remote source =======================

    /** Connects the chat viewer to a remote live-browser sidecar (WebSocket, e.g. ws://127.0.0.1:8765). */
    fun showRemote(wsUrl: String, title: String = "") {
        if (stopped) return
        onMain {
            if (stopped) return@onMain
            if (source == BrowserViewerSource.PREVIEW) clearPreviewLocked()
            disconnectRemoteLocked()
            source = BrowserViewerSource.REMOTE
            remoteUrl = wsUrl
            remoteTitle = title
            remotePageUrl = ""
            remoteLoading = true
            remoteProgress = 0
            remoteError = null
            remoteTabs = emptyList()
            remoteActiveTabId = ""
            remoteFrame = null
            remoteConnected = false
            caption = null
            visible = true
            touch()
            val client = RemoteBrowserViewerClient(wsUrl, remoteCallbacks)
            remoteClient = client
            client.connect()
        }
    }

    fun reconnectRemote() {
        val url = remoteUrl
        if (url.isNotBlank()) showRemote(url, remoteTitle)
    }

    private fun disconnectRemoteLocked() {
        val client = remoteClient
        remoteClient = null
        runCatching { client?.close() }
        remoteConnected = false
        remoteTabs = emptyList()
        remoteActiveTabId = ""
        remoteFrame = null
        remoteLoading = false
        remoteProgress = 0
        remotePageUrl = ""
        remoteTitle = ""
        remoteError = null
        remoteUrl = ""
    }

    private val remoteCallbacks = object : RemoteBrowserViewerClient.Callbacks {
        override fun onConnected() = onMain {
            if (source == BrowserViewerSource.REMOTE) {
                remoteConnected = true
                remoteError = null
                touch()
            }
        }

        override fun onText(text: String) {
            val json = runCatching { JSONObject(text) }.getOrNull() ?: return
            onMain {
                if (source != BrowserViewerSource.REMOTE) return@onMain
                when (json.optString("type")) {
                    "state" -> applyRemoteState(json)
                    "error" -> {
                        val msg = json.optString("message").takeIf { it.isNotBlank() }
                        if (msg != null) remoteError = msg
                        touch()
                    }
                    else -> touch()
                }
            }
        }

        override fun onBinary(data: ByteArray) {
            val bmp = runCatching { BitmapFactory.decodeByteArray(data, 0, data.size) }.getOrNull() ?: return
            onMain {
                if (source == BrowserViewerSource.REMOTE) {
                    remoteFrame = bmp
                    touch()
                }
            }
        }

        override fun onClosed(reason: String?) = onMain {
            if (source == BrowserViewerSource.REMOTE) {
                remoteConnected = false
                if (!reason.isNullOrBlank()) remoteError = reason
                touch()
            }
        }
    }

    private fun applyRemoteState(json: JSONObject) {
        if (json.has("url")) remotePageUrl = json.optString("url")
        if (json.has("title")) remoteTitle = json.optString("title")
        if (json.has("loading")) remoteLoading = json.optBoolean("loading")
        if (json.has("progress")) {
            val raw = json.optDouble("progress", 0.0)
            remoteProgress = (if (raw <= 1.0) raw * 100.0 else raw).toInt().coerceIn(0, 100)
        }
        if (json.has("error")) {
            val e = json.optString("error")
            remoteError = if (e.isBlank()) null else e
        }
        if (json.has("caption")) {
            val c = json.optString("caption")
            caption = c.takeIf { it.isNotBlank() }
        }
        if (json.has("tabs")) {
            val arr = json.optJSONArray("tabs") ?: JSONArray()
            val list = ArrayList<RemoteViewerTab>()
            for (i in 0 until arr.length()) {
                val t = arr.optJSONObject(i) ?: continue
                list.add(RemoteViewerTab(t.optString("id"), t.optString("title"), t.optString("url"), t.optBoolean("active")))
            }
            remoteTabs = list
        }
        if (json.has("activeTabId")) remoteActiveTabId = json.optString("activeTabId")
        if (json.has("paused")) paused = json.optBoolean("paused")
        if (json.optBoolean("stopped")) {
            remoteError = remoteError ?: "Stopped"
            stopped = true
            haltFlag = true
            paused = false
            resumeWaiters()
            hideInternal()
            return
        }
        touch()
    }

    private val remoteActions = setOf(
        "back", "forward", "reload", "newTab", "switchTab", "closeTab", "navigate", "preview"
    )

    private fun remoteSend(json: JSONObject) {
        remoteClient?.send(json)
        touch()
    }

    fun remoteCommand(action: String, build: (JSONObject) -> Unit = {}) {
        if (action !in remoteActions) return
        onMain {
            if (source != BrowserViewerSource.REMOTE) return@onMain
            remoteSend(JSONObject().put("action", action).also(build))
        }
    }

    fun remoteBack() = remoteCommand("back")
    fun remoteForward() = remoteCommand("forward")
    fun remoteReload() = remoteCommand("reload")
    fun remoteNewTab() = remoteCommand("newTab")
    fun remoteSwitchTab(id: String) = remoteCommand("switchTab") { it.put("id", id) }
    fun remoteCloseTab(id: String) = remoteCommand("closeTab") { it.put("id", id) }
    fun remoteNavigate(url: String) = remoteCommand("navigate") { it.put("url", url) }

    // ======================= user controls & gating =======================

    fun pause() = onMain {
        if (!visible || stopped) return@onMain
        paused = true
        if (source == BrowserViewerSource.REMOTE) remoteSend(JSONObject().put("action", "pause"))
        touch()
    }

    fun resume() = onMain {
        if (!visible || stopped) return@onMain
        paused = false
        resumeWaiters()
        if (source == BrowserViewerSource.REMOTE) remoteSend(JSONObject().put("action", "resume"))
        touch()
    }

    fun stop() = onMain {
        stopInternal()
    }

    private fun stopInternal() {
        stopped = true
        haltFlag = true
        paused = false
        resumeWaiters()
        val client = remoteClient
        if (source == BrowserViewerSource.REMOTE) {
            runCatching { client?.send(JSONObject().put("action", "stop")) }
            runCatching { remoteClient?.close() }
            remoteClient = null
        }
        runCatching { BrowserSessionManager.instance.stopAllLoading() }
        hideInternal()
        nativeTabId = null
    }

    /** A new user turn makes the browser usable again after Stop. */
    fun resetTurn() = onMain {
        stopped = false
        haltFlag = false
        paused = false
        resumeWaiters()
    }

    /** Throws [BrowserViewerStoppedException] when the user stopped the browser in the viewer. */
    fun checkHalted() {
        if (haltFlag) throw BrowserViewerStoppedException()
    }

    fun hide() = onMain {
        // Hiding while paused must not leave an agent waiting forever for a Resume no longer on screen.
        if (source == BrowserViewerSource.REMOTE && paused) {
            runCatching { remoteClient?.send(JSONObject().put("action", "resume")) }
        }
        hideInternal()
    }

    fun setFullscreenMode(on: Boolean) = onMain {
        if (!visible) return@onMain
        fullscreen = on
        touch()
    }

    fun toggleFullscreen() = onMain {
        if (!visible) return@onMain
        fullscreen = !fullscreen
        touch()
    }

    fun claimTab(tabId: String) = onMain {
        if (visible && source == BrowserViewerSource.NATIVE) claimedNativeTab = tabId
    }

    fun releaseTab(tabId: String) = onMain {
        if (claimedNativeTab == tabId) claimedNativeTab = null
    }

    /** Compose state read by BrowserScreen: true while the chat viewer hosts this tab's WebView. */
    fun ownsTab(tabId: String): Boolean = claimedNativeTab == tabId

    fun isShowingTab(tabId: String): Boolean =
        visible && source == BrowserViewerSource.NATIVE && claimedNativeTab == tabId

    private fun resumeWaiters() {
        val d: CompletableDeferred<Unit>?
        synchronized(lock) {
            d = resumeSignal
            resumeSignal = null
        }
        d?.complete(Unit)
    }

    /**
     * Suspends while the user has paused the viewer; throws [BrowserViewerStoppedException] when stopped.
     * Browser actions call this before touching a page.
     */
    suspend fun awaitGate() {
        while (true) {
            if (stopped || haltFlag) throw BrowserViewerStoppedException()
            val wait: CompletableDeferred<Unit>? = synchronized(lock) {
                if (stopped || haltFlag) throw BrowserViewerStoppedException()
                if (!paused) null else resumeSignal ?: CompletableDeferred<Unit>().also { resumeSignal = it }
            }
            if (wait == null) {
                if (stopped || haltFlag) throw BrowserViewerStoppedException()
                return
            }
            wait.await()
        }
    }
}
