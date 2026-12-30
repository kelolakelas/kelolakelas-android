package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.auth.SessionUiState
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.PushTokenUpsertRequest
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.core.push.PushRegistrationManager
import com.kelolakelas.app.core.push.PushTokenApi
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.atomic.AtomicInteger

class SessionManagerTest {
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
    fun parentBootstrapSkipsMembershipRoutes() = runTest {
        val membershipCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                if (request.path in listOf("/api/v1/auth/memberships", "/api/v1/members/me/membership")) {
                    membershipCalls.incrementAndGet()
                    return MockResponse().setResponseCode(403)
                }
                return MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"user_id":"p-1","email":"ibu@kelolakelas.com","first_name":"Siti","last_name":"Rahma","is_parent":true,"is_platform_admin":false,"membership_count":0,"has_multiple_memberships":false}}"""
                )
            }
        }

        val store = InMemoryTokenStore(StoredTokens("parent-jwt", "ref-1", "sid-1"))
        val manager = SessionManager(KelolaKelasApiClient(testConfig(), store))
        manager.bootstrap()

        assertTrue(manager.state.value is SessionUiState.Parent)
        assertEquals(0, membershipCalls.get())
    }

    @Test
    fun zeroMembershipsTransitionsToExplicitEmptyState() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/me" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"user_id":"t-1","email":"guru@kelolakelas.com","first_name":"Andi","last_name":"Wijaya","is_parent":false,"is_platform_admin":false,"membership_count":0,"has_multiple_memberships":false}}"""
                )
                "/api/v1/auth/memberships" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":[]}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val store = InMemoryTokenStore(StoredTokens("staff-jwt", "ref-1", "sid-1"))
        val manager = SessionManager(KelolaKelasApiClient(testConfig(), store))
        manager.bootstrap()

        assertTrue(manager.state.value is SessionUiState.NoActiveMemberships)
    }

    @Test
    fun membership503IsFailClosed() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/me" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"user_id":"t-1","email":"admin@kelolakelas.com","first_name":"Dina","last_name":"Putri","is_parent":false,"is_platform_admin":false,"tenant_id":"ten-1","membership_count":1,"has_multiple_memberships":false}}"""
                )
                "/api/v1/auth/memberships" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":[{"tenant_id":"ten-1","tenant_name":"Bimbel Maju","member_id":"mem-1","role_id":"role-1","role_name":"Admin"}]}"""
                )
                "/api/v1/members/me/membership" -> MockResponse().setResponseCode(503).setBody(
                    """{"status":"error","message":"unavailable"}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val store = InMemoryTokenStore(StoredTokens("staff-jwt", "ref-1", "sid-1"))
        val manager = SessionManager(KelolaKelasApiClient(testConfig(), store))
        manager.bootstrap()

        val state = manager.state.value as SessionUiState.TenantOps
        assertNull(state.activeMembership)
        assertNotNull(state.membershipError)
    }

    @Test
    fun switchTenantRunsTeardownBeforeLoadingNewTenant() = runTest {
        var teardownCount = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/tenant" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"token":"jwt-ten-2","session_id":"sid-1","access_expires_at":"2026-12-31T00:00:00Z","membership":{"tenant_id":"ten-2","tenant_name":"Les Hebat","member_id":"mem-2","role_id":"role-2","role_name":"Teacher"}}}"""
                )
                "/api/v1/auth/me" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"user_id":"t-1","email":"guru@kelolakelas.com","first_name":"Andi","last_name":"Wijaya","is_parent":false,"is_platform_admin":false,"tenant_id":"ten-2","membership_count":2,"has_multiple_memberships":true}}"""
                )
                "/api/v1/auth/memberships" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":[{"tenant_id":"ten-1","tenant_name":"Bimbel Maju","member_id":"mem-1","role_id":"role-1","role_name":"Admin"},{"tenant_id":"ten-2","tenant_name":"Les Hebat","member_id":"mem-2","role_id":"role-2","role_name":"Teacher"}]}"""
                )
                "/api/v1/members/me/membership" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"member_id":"mem-2","role_id":"role-2","role_name":"Teacher","permissions":["chat:manage"]}}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val store = InMemoryTokenStore(StoredTokens("jwt-ten-1", "ref-1", "sid-1"))
        val manager = SessionManager(KelolaKelasApiClient(testConfig(), store))
        manager.registerTenantTeardown { teardownCount += 1 }
        manager.switchTenant("ten-2")

        assertEquals(1, teardownCount)
        assertEquals("jwt-ten-2", store.load()?.accessToken)
        val state = manager.state.value as SessionUiState.TenantOps
        assertEquals("ten-2", state.user.tenantId)
        assertTrue(state.activeMembership?.hasPermission("chat:manage") == true)
    }

    @Test
    fun offlineLogoutStillClearsLocalTokens() = runTest {
        server.shutdown()
        val store = InMemoryTokenStore(StoredTokens("valid-jwt", "ref-1", "sid-1"))
        val failingPushApi = object : PushTokenApi {
            override suspend fun register(payload: PushTokenUpsertRequest) = Unit
            override suspend fun unregister(token: String?) = error("offline")
        }
        val client = KelolaKelasApiClient(
            config = AppConfig("test", "http://127.0.0.1:1", "https://www.kelolakelas.com", "1.0.0"),
            tokenStore = store,
        )
        val manager = SessionManager(client, PushRegistrationManager(failingPushApi))
        manager.logout()

        assertNull(store.load())
        assertTrue(manager.state.value is SessionUiState.Unauthenticated)
        server = MockWebServer()
        server.start()
    }
}
