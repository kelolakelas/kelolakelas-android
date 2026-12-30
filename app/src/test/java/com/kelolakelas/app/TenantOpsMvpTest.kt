package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.ScheduleRequestDto
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.model.SessionDto
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.chat.PushDeepLinkTarget
import com.kelolakelas.app.feature.tenant.CrossTenantPushHandler
import com.kelolakelas.app.feature.tenant.CrossTenantPushOutcome
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.schedulerequests.ScheduleRequestsState
import com.kelolakelas.app.feature.tenant.schedulerequests.TenantScheduleRequestsController
import com.kelolakelas.app.feature.tenant.sessions.TeacherSessionsController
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
import java.util.concurrent.atomic.AtomicInteger

class TenantOpsMvpTest {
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
        tokenStore = InMemoryTokenStore(StoredTokens("jwt-staff", "ref-1", "sid-1")),
    )

    @Test
    fun permissionGateEnforcesKel214AndFailClosed() {
        val nilGate = PermissionGate.from(null)
        assertFalse(nilGate.canViewSessions)
        assertFalse(nilGate.canRecordAttendance)
        assertFalse(nilGate.canRescheduleOrSubstitute)

        val noMemberRead = PermissionGate.from(
            OwnMembershipResponse("m1", "r1", "Teacher", listOf("schedule:read", "schedule:update", "attendance:create"))
        )
        assertTrue(noMemberRead.canViewSessions)
        assertTrue(noMemberRead.canRecordAttendance)
        assertFalse(noMemberRead.canRescheduleOrSubstitute)
        assertTrue(noMemberRead.missingMemberReadForSubstitute)

        val fullGate = PermissionGate.from(
            OwnMembershipResponse("m1", "r1", "Admin", listOf("schedule:read", "schedule:update", "member:read", "enrollment:read", "enrollment:update", "chat:manage", "billing:read"))
        )
        assertTrue(fullGate.canEditSession(SessionDto(id = "s1", status = "scheduled")))
        assertFalse(fullGate.canEditSession(SessionDto(id = "s2", status = "cancelled")))
        assertTrue(fullGate.canSendPaymentLink)
    }

    @Test
    fun bulkAttendanceSubmitsAllItemsInSingleRequest() = runTest {
        val bulkCalls = AtomicInteger(0)
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/sessions/sess-1/attendees" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":[{"enrollment_id":"e1","first_name":"Ani"},{"enrollment_id":"e2","first_name":"Budi"}]}"""
                    )
                    path == "/api/v1/attendance/bulk" && request.method == "POST" -> {
                        bulkCalls.incrementAndGet()
                        MockResponse().setResponseCode(201).setBody(
                            """{"status":"success","data":{"session_id":"sess-1","attendances":[{"id":"a1","enrollment_id":"e1","session_id":"sess-1","status":"present"},{"id":"a2","enrollment_id":"e2","session_id":"sess-1","status":"present"}]}}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val gate = PermissionGate.from(OwnMembershipResponse("m1", "r1", "Teacher", listOf("schedule:read", "attendance:create")))
        val controller = TeacherSessionsController(testClient())
        controller.openSession(SessionDto(id = "sess-1", status = "scheduled"), gate)
        controller.markAllPresent()
        assertTrue(controller.submitBulkAttendance(gate))
        assertEquals(1, bulkCalls.get())
        assertTrue(controller.state.value.feedbackMessage?.contains("2/2") == true)
    }

    @Test
    fun privateSubsetApprovalEnforcesCapAndHandlesStale409() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/schedule-requests/req-2/approve" -> MockResponse().setResponseCode(409).setBody(
                        """{"status":"error","message":"proposal changed","code":"private_selection_stale"}"""
                    )
                    path == "/api/v1/schedule-requests/req-2" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"id":"req-2","status":"pending","private_slot_limit":1,"slots":[{"day_of_week":2,"start_time":"15:00:00","end_time":"16:00:00"}]}}"""
                    )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val gate = PermissionGate.from(OwnMembershipResponse("m1", "r1", "Admin", listOf("enrollment:read", "enrollment:update")))
        val controller = TenantScheduleRequestsController(testClient())

        // N = 1 radio behavior
        val req1 = ScheduleRequestDto(
            id = "req-1",
            status = "pending",
            privateSlotLimit = 1,
            slots = listOf(
                ScheduleSlotDto(1, "14:00:00", "15:00:00"),
                ScheduleSlotDto(3, "14:00:00", "15:00:00"),
            ),
        )
        controller.openRequest(req1)
        assertFalse(controller.state.value.canSubmitApproval)
        controller.toggleSlotSelection(0)
        controller.toggleSlotSelection(1)
        assertEquals(setOf(1), controller.state.value.selectedSlotIndexes)
        assertTrue(controller.state.value.canSubmitApproval)

        // N = 2 capped selection + 409 stale reload
        val req2 = ScheduleRequestDto(
            id = "req-2",
            status = "pending",
            privateSlotLimit = 2,
            slots = listOf(
                ScheduleSlotDto(1, "14:00:00", "15:00:00"),
                ScheduleSlotDto(2, "14:00:00", "15:00:00"),
                ScheduleSlotDto(3, "14:00:00", "15:00:00"),
            ),
        )
        controller.openRequest(req2)
        controller.toggleSlotSelection(0)
        controller.toggleSlotSelection(1)
        controller.toggleSlotSelection(2)
        assertEquals(setOf(0, 1), controller.state.value.selectedSlotIndexes)

        assertFalse(controller.approveActiveRequest(gate))
        assertEquals(1, controller.state.value.activeRequest?.privateSlotLimit)
        assertTrue(controller.state.value.selectedSlotIndexes.isEmpty())

        // Badge cap (KEL-218)
        assertNull(ScheduleRequestsState.formatBadgeCount(0))
        assertEquals("42", ScheduleRequestsState.formatBadgeCount(42))
        assertEquals("99+", ScheduleRequestsState.formatBadgeCount(120))
    }

    @Test
    fun crossTenantPushRequiresExplicitSwitch() {
        val target = PushDeepLinkTarget.ScheduleRequestDetail("sr-1", "ten-other")
        val outcome = CrossTenantPushHandler.evaluate(target, activeTenantId = "ten-current")
        assertTrue(outcome is CrossTenantPushOutcome.RequireTenantSwitch)
        assertEquals(
            CrossTenantPushOutcome.OpenDirectly,
            CrossTenantPushHandler.evaluate(target, activeTenantId = "ten-other"),
        )
    }
}
