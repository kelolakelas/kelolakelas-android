package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.AttendanceDto
import com.kelolakelas.app.core.model.BillingTransactionDto
import com.kelolakelas.app.core.model.EnrollmentDto
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.chat.ChatController
import com.kelolakelas.app.feature.chat.ChatWebSocketManager
import com.kelolakelas.app.feature.chat.ChatWsTransport
import com.kelolakelas.app.feature.chat.PushDeepLinkTarget
import com.kelolakelas.app.feature.parent.billing.ParentBillingController
import com.kelolakelas.app.feature.parent.billing.QrCodeRenderer
import com.kelolakelas.app.feature.parent.progress.ParentProgressController
import com.kelolakelas.app.feature.parent.students.ParentStudentsController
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicInteger

class ParentMvpTest {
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
        tokenStore = InMemoryTokenStore(StoredTokens("jwt-parent", "ref-1", "sid-1")),
    )

    @Test
    fun studentDobValidationRejectsFutureDateWib() {
        val controller = ParentStudentsController(
            api = testClient(),
            todayWibProvider = { LocalDate.of(2026, 12, 30) },
        )
        assertNotNull(controller.validateDateOfBirth("2026-12-31"))
        assertEquals(null, controller.validateDateOfBirth("2026-12-30"))
        assertEquals(null, controller.validateDateOfBirth("2015-05-10"))
        assertNotNull(controller.validateDateOfBirth("bukan-tanggal"))
    }

    @Test
    fun attendanceSummaryCountsAllFourStatuses() {
        val summary = ParentProgressController.summarizeAttendance(
            listOf(
                AttendanceDto("1", "e1", "s1", "2026-12-01", "present"),
                AttendanceDto("2", "e1", "s2", "2026-12-02", "present"),
                AttendanceDto("3", "e1", "s3", "2026-12-03", "late"),
                AttendanceDto("4", "e1", "s4", "2026-12-04", "excused"),
                AttendanceDto("5", "e1", "s5", "2026-12-05", "absent"),
            )
        )
        assertEquals(2, summary.present)
        assertEquals(1, summary.late)
        assertEquals(1, summary.excused)
        assertEquals(1, summary.absent)
        assertEquals(5, summary.total)
    }

    @Test
    fun billingSelectsLatestByUpdatedAtAndGuardsExpiry() {
        val enrollment = EnrollmentDto(id = "enr-1", status = "active", billingCycle = "monthly")
        val older = BillingTransactionDto(
            id = "tx-old",
            enrollmentId = "enr-1",
            status = "paid",
            grossAmount = 150_000,
            updatedAt = "2026-11-01T10:00:00Z",
        )
        val renewalExpired = BillingTransactionDto(
            id = "tx-new",
            enrollmentId = "enr-1",
            status = "pending",
            paymentMethod = "VA",
            vaNumber = "1234567890",
            grossAmount = 150_000,
            invoiceExpiresAt = "2026-12-30T09:00:00Z",
            updatedAt = "2026-12-30T08:00:00Z",
        )

        val afterExpiry = ParentBillingController.combine(
            listOf(enrollment),
            listOf(older, renewalExpired),
            now = Instant.parse("2026-12-30T10:00:00Z"),
        ).single()

        assertEquals("tx-new", afterExpiry.latestTransaction?.id)
        assertTrue(afterExpiry.isRenewal)
        assertEquals("Tagihan perpanjangan", afterExpiry.label)
        assertFalse(afterExpiry.isInstructionActive)
        assertFalse(afterExpiry.hasNativeVa)

        val beforeExpiry = ParentBillingController.combine(
            listOf(enrollment),
            listOf(older, renewalExpired),
            now = Instant.parse("2026-12-30T08:30:00Z"),
        ).single()
        assertTrue(beforeExpiry.hasNativeVa)

        val matrix = QrCodeRenderer.encodeMatrix("00020101021126KELOLAKELAS", 64)
        assertEquals(64, matrix.size)
    }

    @Test
    fun chatRetainsClientMessageIdOnRetryAndBlocksNotificationRoomSend() = runTest {
        val capturedIds = mutableListOf<String>()
        var attempts = 0
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/chat/conversations/conv-notif" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"id":"conv-notif","tenant_id":"t1","kind":"notification","unread_count":1}}"""
                    )
                    path == "/api/v1/chat/conversations/conv-notif/messages" && request.method == "GET" ->
                        MockResponse().setResponseCode(200).setBody("""{"status":"success","data":[]}""")
                    path == "/api/v1/chat/conversations/conv-notif/read" ->
                        MockResponse().setResponseCode(200).setBody("""{"status":"success","data":null}""")
                    path == "/api/v1/chat/conversations/conv-staff" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"id":"conv-staff","tenant_id":"t1","kind":"staff","unread_count":0}}"""
                    )
                    path == "/api/v1/chat/conversations/conv-staff/messages" && request.method == "GET" ->
                        MockResponse().setResponseCode(200).setBody("""{"status":"success","data":[]}""")
                    path == "/api/v1/chat/conversations/conv-staff/read" ->
                        MockResponse().setResponseCode(200).setBody("""{"status":"success","data":null}""")
                    path == "/api/v1/chat/conversations/conv-staff/messages" && request.method == "POST" -> {
                        val body = request.body.readUtf8()
                        val match = Regex("\"client_message_id\":\"([^\"]+)\"").find(body)
                        match?.groupValues?.get(1)?.let { capturedIds.add(it) }
                        attempts += 1
                        if (attempts == 1) {
                            MockResponse().setResponseCode(503).setBody("""{"status":"error","message":"down"}""")
                        } else {
                            MockResponse().setResponseCode(201).setBody(
                                """{"status":"success","data":{"id":"m-1","conversation_id":"conv-staff","sender_kind":"parent","body":"Halo guru","client_message_id":"retry-key-1","created_at":"2026-12-30T10:00:00Z"}}"""
                            )
                        }
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val ids = ArrayDeque(listOf("retry-key-1", "retry-key-2"))
        val controller = ChatController(testClient(), idGenerator = { ids.removeFirst() })

        controller.openConversation("conv-notif")
        assertFalse(controller.state.value.canComposeInActiveConversation)
        assertFalse(controller.sendText("conv-notif", "balas"))

        controller.openConversation("conv-staff")
        assertTrue(controller.state.value.canComposeInActiveConversation)
        assertFalse(controller.sendText("conv-staff", "Halo guru"))
        assertTrue(controller.sendText("conv-staff", "Halo guru"))
        assertEquals(listOf("retry-key-1", "retry-key-1"), capturedIds)
        assertFalse(controller.sendText("conv-staff", "x".repeat(2001)))
    }

    @Test
    fun wsLifecycleClosesOnBackgroundAndCatchesUpWithFreshTicketOnForeground() = runTest {
        val tickets = AtomicInteger(0)
        val catchUps = AtomicInteger(0)
        val closedCount = AtomicInteger(0)
        val connectedUrls = mutableListOf<String>()

        val transport = object : ChatWsTransport {
            override fun connect(url: String, listener: WebSocketListener): WebSocket {
                connectedUrls.add(url)
                return object : WebSocket {
                    override fun request(): Request = Request.Builder().url("https://dev-api.kelolakelas.com").build()
                    override fun queueSize(): Long = 0
                    override fun send(text: String): Boolean = false
                    override fun send(bytes: ByteString): Boolean = false
                    override fun close(code: Int, reason: String?): Boolean {
                        closedCount.incrementAndGet()
                        return true
                    }
                    override fun cancel() = Unit
                }
            }
        }

        val ws = ChatWebSocketManager(
            apiBaseUrl = "https://dev-api.kelolakelas.com",
            mintTicket = { "ticket-${tickets.incrementAndGet()}" },
            restCatchUp = { catchUps.incrementAndGet() },
            transport = transport,
        )

        ws.onForeground()
        ws.onBackground()
        ws.onForeground()

        assertEquals(2, catchUps.get())
        assertEquals(2, tickets.get())
        assertTrue(closedCount.get() >= 1)
        assertEquals(
            listOf(
                "wss://dev-api.kelolakelas.com/api/v1/chat/ws?ticket=ticket-1",
                "wss://dev-api.kelolakelas.com/api/v1/chat/ws?ticket=ticket-2",
            ),
            connectedUrls,
        )
    }

    @Test
    fun pushPayloadDeepLinkRoutingMatchesContract() {
        assertEquals(
            PushDeepLinkTarget.ChatConversation("conv-1", "ten-1"),
            ChatController.routeFromPushPayload(mapOf("kind" to "chat_message", "conversation_id" to "conv-1", "tenant_id" to "ten-1")),
        )
        assertEquals(
            PushDeepLinkTarget.ChatConversation("conv-sys", null),
            ChatController.routeFromPushPayload(mapOf("kind" to "system_notification", "conversation_id" to "conv-sys")),
        )
        assertEquals(
            PushDeepLinkTarget.TransactionDetail("tx-9"),
            ChatController.routeFromPushPayload(mapOf("kind" to "billing_paid", "transaction_id" to "tx-9")),
        )
        assertEquals(
            PushDeepLinkTarget.ScheduleRequestDetail("sr-2", "ten-2"),
            ChatController.routeFromPushPayload(mapOf("kind" to "schedule_request", "request_id" to "sr-2", "tenant_id" to "ten-2")),
        )
    }
}
