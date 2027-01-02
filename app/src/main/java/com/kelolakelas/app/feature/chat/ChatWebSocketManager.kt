package com.kelolakelas.app.feature.chat

import com.kelolakelas.app.core.model.WsEventDto
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.Response
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import java.net.URLEncoder
import kotlin.math.min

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
        val request = Request.Builder()
            .url(url)
            .removeHeader("Origin")
            .build()
        return client.newWebSocket(request, listener)
    }
}

/**
 * Foreground/background-aware WebSocket manager with thread-safe state,
 * exponential backoff reconnects, and periodic REST fallback polling.
 */
class ChatWebSocketManager(
    private val apiBaseUrl: String,
    private val mintTicket: suspend () -> String,
    private val restCatchUp: suspend () -> Unit,
    private val transport: ChatWsTransport,
    private val maxReconnectAttempts: Int = 3,
    private val baseReconnectDelayMs: Long = 1_000L,
    private val fallbackPollIntervalMs: Long = 10_000L,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.Default),
) {
    private val json = Json { ignoreUnknownKeys = true }
    private val mutex = Mutex()

    private val _events = MutableSharedFlow<WsEventDto>(extraBufferCapacity = 64)
    val events: SharedFlow<WsEventDto> = _events.asSharedFlow()

    private val _connectionState = MutableStateFlow(WsConnectionState.DISCONNECTED)
    val connectionState: StateFlow<WsConnectionState> = _connectionState.asStateFlow()

    @Volatile
    private var activeSocket: WebSocket? = null
    @Volatile
    private var inForeground = false
    @Volatile
    private var consecutiveFailures = 0
    private var reconnectJob: Job? = null
    private var pollingJob: Job? = null

    suspend fun onForeground() {
        mutex.withLock {
            inForeground = true
            consecutiveFailures = 0
            cancelJobsLocked()
        }
        runCatching { restCatchUp() }
        connectFreshTicket()
    }

    fun onBackground() {
        inForeground = false
        reconnectJob?.cancel()
        reconnectJob = null
        pollingJob?.cancel()
        pollingJob = null
        closeInternal()
    }

    fun teardown() {
        inForeground = false
        consecutiveFailures = 0
        reconnectJob?.cancel()
        reconnectJob = null
        pollingJob?.cancel()
        pollingJob = null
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
        val shouldConnect = mutex.withLock {
            if (!inForeground) return@withLock false
            closeSocketOnlyLocked()
            _connectionState.value = WsConnectionState.CONNECTING
            true
        }
        if (!shouldConnect) return

        val ticket = runCatching { mintTicket() }.getOrNull()
        if (ticket.isNullOrBlank()) {
            handleConnectionFailure()
            return
        }
        if (!inForeground) return

        val url = buildWsUrl(ticket)
        val socket = transport.connect(
            url,
            object : WebSocketListener() {
                override fun onOpen(webSocket: WebSocket, response: Response) {
                    if (!inForeground) return
                    consecutiveFailures = 0
                    pollingJob?.cancel()
                    pollingJob = null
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
                    } else if (code != 1000) {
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
        mutex.withLock {
            if (!inForeground) {
                socket.close(1000, "lifecycle")
            } else {
                activeSocket = socket
            }
        }
    }

    private fun handleConnectionFailure() {
        val failures = ++consecutiveFailures
        if (failures >= maxReconnectAttempts) {
            _connectionState.value = WsConnectionState.FALLBACK_POLLING
            startFallbackPollingIfNeeded()
        } else {
            _connectionState.value = WsConnectionState.DISCONNECTED
            scheduleReconnect(failures)
        }
    }

    private fun scheduleReconnect(attempt: Int) {
        if (!inForeground) return
        reconnectJob?.cancel()
        val shift = min(attempt - 1, 4)
        val delayMs = baseReconnectDelayMs * (1L shl shift)
        reconnectJob = scope.launch {
            delay(delayMs)
            if (inForeground) {
                connectFreshTicket()
            }
        }
    }

    private fun startFallbackPollingIfNeeded() {
        if (!inForeground || pollingJob?.isActive == true) return
        pollingJob = scope.launch {
            while (isActive && inForeground && _connectionState.value == WsConnectionState.FALLBACK_POLLING) {
                delay(fallbackPollIntervalMs)
                if (inForeground) {
                    runCatching { restCatchUp() }
                }
            }
        }
    }

    private fun cancelJobsLocked() {
        reconnectJob?.cancel()
        reconnectJob = null
        pollingJob?.cancel()
        pollingJob = null
    }

    private fun closeSocketOnlyLocked() {
        activeSocket?.close(1000, "lifecycle")
        activeSocket = null
    }

    private fun closeInternal() {
        activeSocket?.close(1000, "lifecycle")
        activeSocket = null
        _connectionState.value = WsConnectionState.DISCONNECTED
    }
}
