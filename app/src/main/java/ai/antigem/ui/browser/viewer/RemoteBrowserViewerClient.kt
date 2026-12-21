package ai.antigem.ui.browser.viewer

import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okio.ByteString
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/**
 * Receives the live browser from an external viewer sidecar (Playwright + Chromium on Linux) over WebSocket:
 * JSON text messages carry page/tab state and binary messages carry real JPEG screencast frames.
 */
internal class RemoteBrowserViewerClient(private val url: String, private val callbacks: Callbacks) {
    interface Callbacks {
        fun onConnected()
        fun onText(text: String)
        fun onBinary(data: ByteArray)
        fun onClosed(reason: String?)
    }

    private val client = OkHttpClient.Builder()
        .proxySelector(ai.antigem.data.remote.core.LocalDirectProxySelector)
        .connectTimeout(6, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .retryOnConnectionFailure(false)
        .build()

    @Volatile private var socket: WebSocket? = null
    @Volatile private var closed = false

    fun connect() {
        val request = Request.Builder().url(url).build()
        socket = client.newWebSocket(request, object : WebSocketListener() {
            override fun onOpen(webSocket: WebSocket, response: Response) {
                if (!closed) callbacks.onConnected()
            }

            override fun onMessage(webSocket: WebSocket, text: String) {
                if (!closed) callbacks.onText(text)
            }

            override fun onMessage(webSocket: WebSocket, bytes: ByteString) {
                if (!closed) callbacks.onBinary(bytes.toByteArray())
            }

            override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                runCatching { webSocket.close(1000, null) }
                if (!closed) {
                    closed = true
                    callbacks.onClosed(null)
                }
            }

            override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                if (!closed) {
                    closed = true
                    callbacks.onClosed(null)
                }
            }

            override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                if (!closed) {
                    closed = true
                    callbacks.onClosed(t.message ?: "Connection error")
                }
            }
        })
    }

    fun send(json: JSONObject): Boolean {
        if (closed) return false
        return runCatching { socket?.send(json.toString()) ?: false }.getOrDefault(false)
    }

    fun close() {
        if (closed) return
        closed = true
        val s = socket
        socket = null
        runCatching { s?.close(1000, "bye") }
        runCatching { client.dispatcher.executorService.shutdown() }
    }
}
