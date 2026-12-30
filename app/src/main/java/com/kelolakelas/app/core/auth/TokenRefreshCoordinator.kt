package com.kelolakelas.app.core.auth

import com.kelolakelas.app.core.model.RefreshResponse
import com.kelolakelas.app.core.network.ApiError
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.util.concurrent.atomic.AtomicLong

/**
 * Serializes refresh calls via a coroutine Mutex so concurrent 401 responses trigger
 * exactly one `/api/v1/auth/refresh` call and logout always wins over an in-flight refresh.
 */
class TokenRefreshCoordinator(
    private val tokenStore: TokenStore,
    private val refreshExecutor: suspend (refreshToken: String) -> RefreshResponse,
    @Volatile var onSessionExpired: (suspend () -> Unit)? = null,
) {
    private val mutex = Mutex()
    private val generation = AtomicLong(0L)

    suspend fun invalidateForLogout() {
        generation.incrementAndGet()
        tokenStore.clear()
    }

    suspend fun refreshIfNeeded(failedAccessToken: String): StoredTokens {
        val requestGeneration = generation.get()
        return mutex.withLock {
            // Re-check generation after acquiring the lock (logout may have won while waiting).
            if (generation.get() != requestGeneration) {
                throw ApiError.Cancelled
            }

            val stored = tokenStore.load() ?: throw ApiError.SessionExpired
            if (stored.accessToken != failedAccessToken) {
                return@withLock stored
            }

            val refreshed = try {
                refreshExecutor(stored.refreshToken)
            } catch (error: ApiError) {
                if (generation.get() != requestGeneration) {
                    throw ApiError.Cancelled
                }
                if (error.isAuthFailure) {
                    tokenStore.clear()
                    onSessionExpired?.invoke()
                    throw ApiError.SessionExpired
                }
                throw error
            }

            // Discard late refresh result if logout occurred while the request was in flight.
            if (generation.get() != requestGeneration) {
                throw ApiError.Cancelled
            }

            val updated = StoredTokens(
                accessToken = refreshed.token,
                refreshToken = refreshed.refreshToken,
                sessionId = refreshed.sessionId ?: stored.sessionId,
                accessExpiresAt = refreshed.accessExpiresAt,
                refreshExpiresAt = refreshed.refreshExpiresAt,
            )
            tokenStore.save(updated)
            updated
        }
    }
}
