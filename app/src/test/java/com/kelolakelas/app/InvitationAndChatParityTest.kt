package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.SessionManager
import com.kelolakelas.app.core.auth.SessionUiState
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.ChatMessageDto
import com.kelolakelas.app.core.model.ConversationDto
import com.kelolakelas.app.core.model.WsEventDto
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.auth.InvitationController
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.ChatWsTransport
import kotlinx.coroutines.test.runTest
import okhttp3.Request
import okhttp3.WebSocket
import okhttp3.WebSocketListener
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.ByteString
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class InvitationAndChatParityTest {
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

    private fun testClient(): KelolaKelasApiClient = KelolaKelasApiClient(
        config = AppConfig("test", server.url("/").toString().trimEnd('/'), "https://www.kelolakelas.com", "1.0.0"),
        tokenStore = InMemoryTokenStore(StoredTokens("jwt-user", "ref-1", "sid-1")),
    )

    @Test
    fun invitationVerifyAcceptAndHttp204Revoke() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/invitations/verify" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"id":"i1","tenant_id":"t1","role_id":"r1","email":"guru@test.com","token":"tok-1","tenant_name":"Bimbel Jaya","role_name":"Teacher","existing_account":true}}"""
                    )
                    path == "/api/v1/invitations/accept" && request.method == "POST" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":{"tenant_id":"t1","member_id":"m1","role_id":"r1"}}"""
                        )
                    path == "/api/v1/invitations/i1" && request.method == "DELETE" ->
                        MockResponse().setResponseCode(204)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val api = testClient()
        val controller = InvitationController(api)
        controller.verify("tok-1")
        assertEquals("Bimbel Jaya", controller.state.value.invitation?.tenantName)
        assertTrue(controller.state.value.invitation?.existingAccount == true)
        val accepted = controller.acceptExistingAccount()
        assertEquals("t1", accepted?.tenantId)

        // HTTP 204 must succeed cleanly without JSON decode failure
        api.revokeInvitation("i1")
    }

    @Test
    fun chatOrdersChronologicallyAndUpdatesInactiveInboxUnreadOnWsEvent() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/chat/conversations" && request.method == "GET" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":[{"id":"c1","tenant_id":"t1","kind":"staff","unread_count":0,"created_at":"2026-12-01T08:00:00Z"},{"id":"c2","tenant_id":"t1","kind":"report","unread_count":1,"created_at":"2026-12-01T09:00:00Z"}]}"""
                        )
                    path == "/api/v1/chat/conversations/c1" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":{"id":"c1","tenant_id":"t1","kind":"staff","unread_count":0}}"""
                        )
                    path == "/api/v1/chat/conversations/c1/messages" && request.method == "GET" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":[{"id":"m2","conversation_id":"c1","sender_kind":"staff","body":"Kedua","created_at":"2026-12-01T10:02:00Z"},{"id":"m1","conversation_id":"c1","sender_kind":"parent","body":"Pertama","created_at":"2026-12-01T10:01:00Z"}]}"""
                        )
                    path == "/api/v1/chat/conversations/c1/read" ->
                        MockResponse().setResponseCode(200).setBody("""{"status":"success","data":null}""")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val controller = ChatController(testClient())
        controller.loadInbox()
        controller.openConversation("c1")
        assertEquals(listOf("m1", "m2"), controller.state.value.messages.map { it.id })

        val wsMsg = ChatMessageDto("m3", "c2", "u9", "staff", "Balasan baru", null, "2026-12-01T10:05:00Z")
        controller.applyWsEvent(WsEventDto("message.created", "c2", message = wsMsg))
        val updatedC2 = controller.state.value.conversations.first { it.id == "c2" }
        assertEquals(2, updatedC2.unreadCount)
        assertEquals("Balasan baru", updatedC2.lastMessage?.body)
    }

    @Test
    fun platformAdminWithoutMembershipsRoutesToWebOnlyAndTeardownUnregisters() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/auth/me" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":{"user_id":"pa-1","email":"ops@kelolakelas.com","first_name":"Ops","last_name":"Admin","is_parent":false,"is_platform_admin":true,"membership_count":0,"has_multiple_memberships":false}}"""
                )
                "/api/v1/auth/memberships" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","data":[]}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }

        val manager = SessionManager(testClient())
        var calls = 0
        val unregister = manager.registerTenantTeardown { calls += 1 }
        unregister()

        manager.bootstrap()
        assertTrue(manager.state.value is SessionUiState.PlatformAdminWebOnly)
        manager.logout()
        assertEquals(0, calls)
    }

    @Test
    fun wsManagerBuildUrlEncodesTicket() {
        val ws = ChatWebSocketManager(
            apiBaseUrl = "https://api.kelolakelas.com",
            mintTicket = { "a+b/c" },
            restCatchUp = {},
            transport = object : ChatWsTransport {
                override fun connect(url: String, listener: WebSocketListener): WebSocket = error("unused")
            },
        )
        assertNotNull(ws.buildWsUrl("a+b/c"))
        assertEquals("wss://api.kelolakelas.com/api/v1/chat/ws?ticket=a%2Bb%2Fc", ws.buildWsUrl("a+b/c"))
    }
}
