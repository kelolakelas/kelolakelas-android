package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.auth.TokenRefreshCoordinator
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.RefreshResponse
import com.kelolakelas.app.core.network.ApiError
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.core.network.RedactingLogger
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

class TokenRefreshCoordinatorTest {
    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun testConfig(): AppConfig = AppConfig(
        environmentName = "test",
        apiBaseUrl = server.url("/").toString().trimEnd('/'),
        webBaseUrl = "https://www.kelolakelas.com",
        appVersion = "1.0.0",
    )

    @Test
    fun fiveConcurrent401RequestsTriggerSingleRefreshAndStripOrigin() = runTest {
        val refreshCalls = AtomicInteger(0)
        val recordedOrigins = CopyOnWriteArrayList<String>()

        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                request.getHeader("Origin")?.let { recordedOrigins.add(it) }
                return when (request.path) {
                    "/api/v1/auth/refresh" -> {
                        refreshCalls.incrementAndGet()
                        Thread.sleep(80)
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":{"token":"new-access","tenant_id":"00000000-0000-0000-0000-000000000000","session_id":"sid-1","refresh_token":"new-refresh","access_expires_at":"2026-12-31T00:00:00Z","refresh_expires_at":"2027-01-30T00:00:00Z"}}"""
                        )
                    }
                    "/api/v1/auth/me" -> {
                        if (request.getHeader("Authorization") == "Bearer new-access") {
                            MockResponse().setResponseCode(200).setBody(
                                """{"status":"success","data":{"user_id":"u-1","email":"parent@kelolakelas.com","first_name":"Budi","last_name":"Santoso","is_parent":true,"is_platform_admin":false,"membership_count":0,"has_multiple_memberships":false}}"""
                            )
                        } else {
                            MockResponse().setResponseCode(401).setBody("""{"status":"error","message":"expired"}""")
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val store = InMemoryTokenStore(
            StoredTokens(accessToken = "old-access", refreshToken = "old-refresh", sessionId = "sid-1")
        )
        val client = KelolaKelasApiClient(config = testConfig(), tokenStore = store)

        val responses = (1..5).map {
            async { client.fetchMe() }
        }.awaitAll()

        assertEquals(5, responses.size)
        assertEquals(1, refreshCalls.get())
        assertEquals("new-access", store.load()?.accessToken)
        assertEquals("new-refresh", store.load()?.refreshToken)
        assertTrue(recordedOrigins.isEmpty())
    }

    @Test
    fun refresh401WipesStoreAndNotifiesExpiration() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse =
                MockResponse().setResponseCode(401).setBody("""{"status":"error","message":"Invalid or expired refresh token"}""")
        }

        val store = InMemoryTokenStore(
            StoredTokens(accessToken = "old-access", refreshToken = "revoked-refresh", sessionId = "sid-1")
        )
        val expiredNotified = AtomicBoolean(false)
        val client = KelolaKelasApiClient(
            config = testConfig(),
            tokenStore = store,
            onSessionExpired = { expiredNotified.set(true) },
        )

        val result = runCatching { client.fetchMe() }
        assertTrue(result.exceptionOrNull() is ApiError.SessionExpired)
        assertNull(store.load())
        assertTrue(expiredNotified.get())
    }

    @Test
    fun logoutDuringInFlightRefreshDiscardsLateToken() = runTest {
        val store = InMemoryTokenStore(
            StoredTokens(accessToken = "old-access", refreshToken = "old-refresh", sessionId = "sid-1")
        )
        val coordinator = TokenRefreshCoordinator(
            tokenStore = store,
            refreshExecutor = {
                delay(120)
                RefreshResponse(
                    token = "late-access",
                    tenantId = null,
                    sessionId = "sid-1",
                    refreshToken = "late-refresh",
                )
            },
        )

        val refreshJob = async {
            runCatching { coordinator.refreshIfNeeded("old-access") }
        }
        delay(25)
        coordinator.invalidateForLogout()

        val outcome = refreshJob.await()
        assertTrue(outcome.exceptionOrNull() is ApiError.Cancelled)
        assertNull(store.load())
    }

    @Test
    fun redactingLoggerScrubsSecrets() {
        val jwt = "eyJhbGciOiJIUzI1NiJ9.eyJ1c2VyX2lkIjoidTEifQ.abcdefghijklmnop"
        val hex64 = "a".repeat(64)
        val raw = "Authorization: Bearer $jwt {\"refresh_token\":\"$hex64\"}"
        val sanitized = RedactingLogger.sanitize(raw)
        assertFalse(sanitized.contains(jwt))
        assertFalse(sanitized.contains(hex64))
        assertTrue(sanitized.contains("[REDACTED]"))
    }
}
