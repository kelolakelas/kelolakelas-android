package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.ScheduleSlotDto
import com.kelolakelas.app.core.network.ApiError
import com.kelolakelas.app.core.network.ErrorMapper
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.catalog.PublicCatalogController
import com.kelolakelas.app.feature.parent.billing.ParentBillingController
import kotlinx.coroutines.test.runTest
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CatalogAndCheckoutTest {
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
    fun catalogDecodesFlexibleDescriptionAndSendsIdempotencyHeaderOnCheckout() = runTest {
        val idempotencyKeys = mutableListOf<String?>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/catalog/classes" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"catalog_open":true,"items":[{"id":"c1","tenant_id":"t1","tenant_name":"Bimbel Maju","category_id":"cat1","category_name":"Matematika","name":"Kelas Aljabar","description":{"text":"Belajar aljabar dasar"},"type":"group","price":150000,"is_enrollable":true,"schedules":[]}],"pagination":{"page":1,"page_size":12,"total_items":1,"total_pages":1}}}"""
                    )
                    path == "/api/v1/catalog/classes/c1/voucher-preview" && request.method == "POST" ->
                        MockResponse().setResponseCode(422).setBody(
                            """{"status":"error","message":"Voucher tidak berlaku","code":"voucher_rejected"}"""
                        )
                    path == "/api/v1/catalog/classes/c1/enrollments" && request.method == "POST" -> {
                        idempotencyKeys.add(request.getHeader("Idempotency-Key"))
                        if (idempotencyKeys.size == 1) {
                            MockResponse().setResponseCode(503).setBody("""{"status":"error","message":"temporary"}""")
                        } else {
                            MockResponse().setResponseCode(201).setBody(
                                """{"status":"success","data":{"enrollment":{"id":"e1","tenant_id":"t1","student_id":"s1","class_id":"c1","status":"pending","billing_cycle":"monthly"},"payment":{"transaction_id":"tx1","gross_amount":150000,"status":"pending","payment_method":"VA","va_number":"1234567890"}}}"""
                            )
                        }
                    }
                    path == "/api/v1/catalog/classes/c2/schedule-requests" && request.method == "POST" ->
                        MockResponse().setResponseCode(201).setBody(
                            """{"status":"success","data":{"id":"sr1","tenant_id":"t1","class_id":"c2","student_id":"s1","parent_id":"p1","status":"pending","billing_cycle":"monthly","payment_method":"VA","slots":[{"day_of_week":1,"start_time":"16:00:00","end_time":"17:00:00"}]}}"""
                        )
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val controller = PublicCatalogController(testClient(), idempotencyKeyGenerator = { "idem-key-1" })
        controller.loadCatalog(search = "aljabar & fisika")
        assertEquals(1, controller.state.value.items.size)
        assertEquals("Belajar aljabar dasar", controller.state.value.items.first().descriptionText)

        controller.previewVoucher("c1", "INVALID")
        assertEquals("Voucher tidak berlaku", controller.state.value.voucherError)

        // First checkout fails -> retry reuses exact same Idempotency-Key header
        assertEquals(null, controller.checkoutGroupClass("c1", "s1", "sch1", "monthly", "VA", null))
        val checkout = controller.checkoutGroupClass("c1", "s1", "sch1", "monthly", "VA", null)
        assertNotNull(checkout)
        assertEquals(listOf("idem-key-1", "idem-key-1"), idempotencyKeys)

        val request = controller.submitPrivateScheduleRequest(
            classId = "c2",
            studentId = "s1",
            billingCycle = "monthly",
            paymentMethod = "VA",
            slots = listOf(ScheduleSlotDto(1, "16:00:00", "17:00:00")),
            note = "Sore hari",
        )
        assertEquals("sr1", request?.id)
    }

    @Test
    fun http422MapsToValidationAndDomainCodesReturnIndonesianMessages() {
        val err = ErrorMapper.fromHttpStatus(422, "Invalid voucher", "voucher_rejected")
        assertTrue(err is ApiError.Validation)
        assertEquals("voucher_rejected", err.errorCode)
        assertEquals("Invalid voucher", ErrorMapper.userMessage(err))

        val dup = ErrorMapper.fromHttpStatus(409, "duplicate", "duplicate_enrollment")
        assertEquals("Siswa sudah memiliki pendaftaran aktif atau tertunda pada kelas ini.", ErrorMapper.userMessage(dup))
    }

    @Test
    fun parentReviewHandlesNullDataEnvelope() = runTest {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse = when (request.path) {
                "/api/v1/enrollments/e1/review" -> MockResponse().setResponseCode(200).setBody(
                    """{"status":"success","message":"Review saved","data":null}"""
                )
                else -> MockResponse().setResponseCode(404)
            }
        }
        val billing = ParentBillingController(testClient())
        assertTrue(billing.submitReview("e1", 5, "Sangat bagus!"))
    }
}
