package com.kelolakelas.app.core.push

import com.kelolakelas.app.core.model.PushTokenUpsertRequest
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

enum class PushPermissionStatus {
    NOT_DETERMINED,
    GRANTED,
    DENIED,
}

interface PushTokenApi {
    suspend fun register(payload: PushTokenUpsertRequest)
    suspend fun unregister(token: String?)
}

class ApiPushTokenAdapter(private val apiClient: KelolaKelasApiClient) : PushTokenApi {
    override suspend fun register(payload: PushTokenUpsertRequest) {
        apiClient.registerPushToken(payload)
    }

    override suspend fun unregister(token: String?) {
        apiClient.unregisterPushToken(token)
    }
}

class PushRegistrationManager(
    private val api: PushTokenApi,
    private val appVersion: String = "1.0.0",
) {
    private val mutex = Mutex()
    private var permissionStatus: PushPermissionStatus = PushPermissionStatus.NOT_DETERMINED
    private var latestDeviceToken: String? = null
    private var registeredToken: String? = null

    suspend fun updatePermissionStatus(status: PushPermissionStatus, isAuthenticated: Boolean) {
        val shouldSync = mutex.withLock {
            permissionStatus = status
            status == PushPermissionStatus.GRANTED && isAuthenticated
        }
        if (shouldSync) syncIfPossible()
    }

    suspend fun onNewToken(token: String, isAuthenticated: Boolean) {
        val trimmed = token.trim()
        if (trimmed.isEmpty()) return
        val shouldSync = mutex.withLock {
            latestDeviceToken = trimmed
            isAuthenticated
        }
        if (shouldSync) syncIfPossible()
    }

    suspend fun syncIfPossible() {
        val candidate = mutex.withLock {
            if (permissionStatus != PushPermissionStatus.GRANTED) return@withLock null
            val token = latestDeviceToken ?: return@withLock null
            if (registeredToken == token) return@withLock null
            token
        } ?: return

        val payload = PushTokenUpsertRequest(
            token = candidate,
            platform = "android",
            provider = "fcm",
            appVersion = appVersion,
        )
        runCatching {
            api.register(payload)
            mutex.withLock { registeredToken = candidate }
        }
    }

    suspend fun unregisterBeforeLogout() {
        val tokenToDelete = mutex.withLock {
            val t = registeredToken ?: latestDeviceToken
            registeredToken = null
            t
        } ?: return
        // Best-effort revocation: offline logout must still succeed.
        runCatching { api.unregister(tokenToDelete) }
    }
}
