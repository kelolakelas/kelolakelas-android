package com.kelolakelas.app

import com.kelolakelas.app.core.auth.InMemoryTokenStore
import com.kelolakelas.app.core.auth.StoredTokens
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.CreateCategoryRequest
import com.kelolakelas.app.core.model.CreateClassWithCategoryRequest
import com.kelolakelas.app.core.model.NewClassPayload
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.network.KelolaKelasApiClient
import com.kelolakelas.app.feature.tenant.PermissionGate
import com.kelolakelas.app.feature.tenant.classes.TenantClassesController
import com.kelolakelas.app.feature.tenant.finance.TenantFinanceController
import com.kelolakelas.app.feature.tenant.overview.TenantOverviewController
import com.kelolakelas.app.feature.tenant.transactions.TenantTransactionsController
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
import java.time.LocalDate

class TenantAdminControllersTest {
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
        tokenStore = InMemoryTokenStore(StoredTokens("jwt-admin", "ref-1", "sid-1")),
    )

    @Test
    fun overviewSummaryUsesFromToQueryParamsAndExportReturnsRawCsv() = runTest {
        val capturedPaths = mutableListOf<String>()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val rawPath = request.path.orEmpty()
                capturedPaths.add(rawPath)
                val path = rawPath.substringBefore('?')
                return when (path) {
                    "/api/v1/billing/transactions/summary" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"from":"2026-12-02","to":"2026-12-31","totals":[{"currency":"IDR","transaction_count":5,"gross_amount":500000,"net_amount":475000}]}}"""
                    )
                    "/api/v1/billing/transactions/export" -> MockResponse()
                        .setResponseCode(200)
                        .addHeader("Content-Type", "text/csv; charset=utf-8")
                        .setBody("order_id,gross\nORD-1,150000\n")
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val gate = PermissionGate.from(OwnMembershipResponse("m1", "r1", "Creator", listOf("billing:read")))
        val overview = TenantOverviewController(testClient(), todayUtcProvider = { LocalDate.of(2026, 12, 31) })
        overview.load(gate)
        assertEquals(500_000L, overview.state.value.salesSummary?.totals?.first()?.grossAmount)
        assertTrue(capturedPaths.any { it.contains("from=2026-12-02") && it.contains("to=2026-12-31") })

        val txController = TenantTransactionsController(testClient(), todayUtcProvider = { LocalDate.of(2026, 12, 31) })
        val csv = txController.exportCsv(gate)
        assertNotNull(csv)
        assertTrue(csv!!.contains("ORD-1,150000"))
    }

    @Test
    fun classesWithCategorySendsIdempotencyHeaderAndWithdrawalSendsBodyKey() = runTest {
        var classIdemHeader: String? = null
        var withdrawalBody = ""
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path?.substringBefore('?')
                return when {
                    path == "/api/v1/classes/with-category" && request.method == "POST" -> {
                        classIdemHeader = request.getHeader("Idempotency-Key")
                        MockResponse().setResponseCode(201).setBody(
                            """{"status":"success","data":{"class":{"id":"cl1","name":"Fisika","type":"group","price":200000},"category":{"id":"cat1","name":"Sains"}}}"""
                        )
                    }
                    path == "/api/v1/categories" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"items":[],"pagination":{"page":1,"page_size":100,"total_items":0,"total_pages":0}}}"""
                    )
                    path == "/api/v1/classes" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"items":[],"pagination":{"page":1,"page_size":100,"total_items":0,"total_pages":0}}}"""
                    )
                    path == "/api/v1/billing/wallet" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"available_balance":250000,"pending_balance":0}}"""
                    )
                    path == "/api/v1/billing/ledger" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"items":[],"pagination":{"page":1,"page_size":20,"total_items":0,"total_pages":0}}}"""
                    )
                    path == "/api/v1/billing/bank-accounts" -> MockResponse().setResponseCode(200).setBody(
                        """{"status":"success","data":{"items":[{"id":"b1","bank_code":"BCA","account_number":"****1234","account_name":"Bimbel","is_primary":true}]}}"""
                    )
                    path == "/api/v1/billing/withdrawals" && request.method == "GET" ->
                        MockResponse().setResponseCode(200).setBody(
                            """{"status":"success","data":{"items":[],"pagination":{"page":1,"page_size":20,"total_items":0,"total_pages":0}}}"""
                        )
                    path == "/api/v1/billing/withdrawals" && request.method == "POST" -> {
                        withdrawalBody = request.body.readUtf8()
                        MockResponse().setResponseCode(201).setBody(
                            """{"status":"success","data":{"id":"w1","amount":100000,"admin_fee":0,"net_amount":100000,"status":"requested","bank_code":"BCA","account_name":"Bimbel","account_number":"****1234"}}"""
                        )
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }

        val gate = PermissionGate.from(
            OwnMembershipResponse(
                "m1",
                "r1",
                "Creator",
                listOf("class:read", "class:create", "billing:read", "billing:withdraw"),
            )
        )
        val classesController = TenantClassesController(testClient(), idempotencyKeyGenerator = { "cls-idem-1" })
        assertTrue(
            classesController.createClassWithCategory(
                CreateClassWithCategoryRequest(
                    category = CreateCategoryRequest("Sains"),
                    classPayload = NewClassPayload("Fisika", "group", 200_000),
                    teacherIds = listOf("mem-1"),
                ),
                gate,
            )
        )
        assertEquals("cls-idem-1", classIdemHeader)

        val finance = TenantFinanceController(testClient(), idempotencyKeyGenerator = { "wd-idem-1" })
        finance.load(gate)
        assertTrue(finance.requestWithdrawal(100_000, gate))
        assertTrue(withdrawalBody.contains("\"idempotency_key\":\"wd-idem-1\""))
    }
}
