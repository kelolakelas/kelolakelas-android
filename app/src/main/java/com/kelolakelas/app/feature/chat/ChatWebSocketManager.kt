package com.kelolakelas.app.feature.chat

import com.kelolakelas.app.core.model.WsEventDto
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder

enum class WsConnectionState {
    DISCONNECTED,
    CONNECTING,
    CONNECTED,
    FALLBACK_POLLING,
}

interface ChatWsTransport {
    fun connect(url: String, listener: WebSocketListener): WebSocket
}

class OkHttpChatWsTransport(
    private val client: OkHttpClient,
) : ChatWsTransport {
    override fun connect(url: String, listener: WebSocketListener): WebSocket {
        // Never send a browser Origin header on mobile WebSocket upgrades.
        val request = Request.Builder()
            .url(url)
            .removeHeader("Origin")
            .build()
        return client.newWebSocket(request, listener)
    }
}

/**
 * Shared foreground/background-aware WebSocket manager for Parent & Tenant chat.
 * Background (`ON_STOP`) closes the socket cleanly; foreground (`ON_START`) runs
 * REST catch-up first and then mints a fresh single-use ticket.
 */
class ChatWebSocketManager(
    private val apiBaseUrl: String,
    private val mintTicket: suspend () -> String,
    private val restCatchUp: suspend () -> Unit,
    private val transport: ChatWsTransport,
    private val maxReconnectAttempts: Int = 3,
) {
    private val json = Json { ignoreUnknownKeys = true }

    private val _events = MutableSharedFlow<WsEventDto>(extraBufferCapacity = 32)
    val events: SharedFlow<WsEventDto> = _events.asSharedFlow()

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    private var activeSocket: WebSocket? = null
    private var inForeground = false
    private var consecutiveFailures = 0

    suspend fun onForeground() {
        inForeground = true
        consecutiveFailures = 0
        // Always catch up via REST before opening a fresh ticketed socket.
        runCatching { restCatchUp() }
        connectFreshTicket()
    }

    fun onBackground() {
        inForeground = false
        closeInternal()
    }

    fun teardown() {
        inForeground = false
        consecutiveFailures = 0
        closeInternal()
    }

    internal fun buildWsUrl(ticket: String): String {
        val base = apiBaseUrl.trimEnd('/')
        val wsBase = when {
            base.startsWith("https://") -> "wss://" + base.removePrefix("https://")
            base.startsWith("http://") -> "ws://" + base.removePrefix("http://")
            else -> base
        }
        val encoded = URLEncoder.encode(ticket, Charsets.UTF_8.name())
        return "$wsBase/api/v1/chat/ws?ticket=$encoded"
    }

    private suspend fun connectFreshTicket() {
        if (!inForeground) return
        closeSocketOnly()
        _connectionState.value = WsConnectionState.CONNECTING

        val ticket = runCatching { mintTicket() }.getOrNull()
        if (ticket.isNullOrBlank()) {
            handleConnectionFailure()
            return
        }
        if (!inForeground) return

        val url = buildWsUrl(ticket)
        activeSocket = transport.connect(
            url,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    consecutiveFailures = 0
                    _connectionState.value = WsConnectionState.CONNECTED
                }

                override fun onMessage(webSocket: WebSocket, text: String) {
                    runCatching { json.decodeFromString<WsEventDto>(text) }
                        .onSuccess { _events.tryEmit(it) }
                }

                override fun onClosing(webSocket: WebSocket, code: Int, reason: String) {
                    webSocket.close(1000, null)
                }

                override fun onClosed(webSocket: WebSocket, code: Int, reason: String) {
                    if (activeSocket === webSocket) {
                        activeSocket = null
                    }
                    if (!inForeground) {
                        _connectionState.value = WsConnectionState.DISCONNECTED
                    } else if (code == 1008 || code != 1000) {
                        handleConnectionFailure()
                    } else {
                        _connectionState.value = WsConnectionState.DISCONNECTED
                    }
                }

                override fun onFailure(webSocket: WebSocket, t: Throwable, response: Response?) {
                    if (activeSocket === webSocket) {
                        activeSocket = null
                    }
                    if (inForeground) {
                        handleConnectionFailure()
                    } else {
                        _connectionState.value = WsConnectionState.DISCONNECTED
                    }
                }
            },
        )
    }

    private fun handleConnectionFailure() {
        consecutiveFailures += 1
        _connectionState.value = if (consecutiveFailures >= maxReconnectAttempts) {
            WsConnectionState.FALLBACK_POLLING
        } else {
            WsConnectionState.DISCONNECTED
        }
    }

    private fun closeSocketOnly() {
        activeSocket?.close(1000, "lifecycle")
        activeSocket = null
    }

    private fun closeInternal() {
        closeSocketOnly()
        _connectionState.value = WsConnectionState.DISCONNECTED
    }
}
