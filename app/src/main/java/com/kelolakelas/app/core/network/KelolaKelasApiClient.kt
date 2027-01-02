package com.kelolakelas.app.core.network

import com.kelolakelas.app.core.auth.TokenRefreshCoordinator
import com.kelolakelas.app.core.auth.TokenStore
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.IOException
import java.util.concurrent.TimeUnit

class KelolaKelasApiClient(
    val config: AppConfig,
    val tokenStore: TokenStore,
    private val httpClient: OkHttpClient = defaultHttpClient(),
    onSessionExpired: (suspend () -> Unit)? = null,
) {
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    val refreshCoordinator = TokenRefreshCoordinator(
        tokenStore = tokenStore,
        refreshExecutor = { refreshToken ->
            val body = json.encodeToString(RefreshRequest(refreshToken))
            val raw = executeRaw(
                path = "/api/v1/auth/refresh",
                method = "POST",
                jsonBody = body,
                bearerToken = null,
            )
            decodeEnvelope<RefreshResponse>(raw)
        },
        onSessionExpired = onSessionExpired,
    )

    fun newWebSocketHttpClient(): OkHttpClient = httpClient.newBuilder()
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .build()

    // --- Auth & Session ---

    suspend fun login(email: String, password: String, deviceLabel: String? = "Android App"): LoginResponse =
        sendPublic("/api/v1/auth/login", "POST", json.encodeToString(LoginRequest(email.trim(), password, deviceLabel)))

    suspend fun register(payload: RegisterRequest): RegisterResponse =
        sendPublic("/api/v1/auth/register", "POST", json.encodeToString(payload))

    suspend fun registerTenant(payload: RegisterTenantRequest): RegisterTenantResponse =
        sendPublic("/api/v1/tenants/register", "POST", json.encodeToString(payload))

    suspend fun requestPasswordReset(email: String) {
        val raw = executeRaw(
            path = "/api/v1/auth/password-reset/request",
            method = "POST",
            jsonBody = json.encodeToString(PasswordResetRequestPayload(email.trim())),
            bearerToken = null,
        )
        ensureSuccess(raw)
    }

    suspend fun confirmPasswordReset(token: String, password: String) {
        val raw = executeRaw(
            path = "/api/v1/auth/password-reset/confirm",
            method = "POST",
            jsonBody = json.encodeToString(PasswordResetConfirmPayload(token.trim(), password)),
            bearerToken = null,
        )
        ensureSuccess(raw)
    }

    suspend fun logout(allDevices: Boolean = false): LogoutResponse =
        sendAuthenticated(
            path = "/api/v1/auth/logout",
            method = "POST",
            jsonBody = json.encodeToString(LogoutRequest(allDevices)),
            allowRefreshRetry = false,
        )

    suspend fun fetchMe(): AuthMeResponse =
        sendAuthenticated("/api/v1/auth/me", "GET")

    suspend fun fetchMemberships(): List<TenantMembershipChoice> =
        sendAuthenticated("/api/v1/auth/memberships", "GET")

    suspend fun fetchOwnMembership(): OwnMembershipResponse =
        sendAuthenticated("/api/v1/members/me/membership", "GET")

    suspend fun switchTenant(tenantId: String): SwitchTenantResponse =
        sendAuthenticated(
            path = "/api/v1/auth/tenant",
            method = "POST",
            jsonBody = json.encodeToString(SwitchTenantRequest(tenantId)),
        )

    // --- Push Tokens ---

    suspend fun registerPushToken(payload: PushTokenUpsertRequest) {
        sendAuthenticatedUnit(
            path = "/api/v1/devices/push-token",
            method = "PUT",
            jsonBody = json.encodeToString(payload),
        )
    }

    suspend fun unregisterPushToken(token: String? = null): PushTokenDeleteResponse =
        sendAuthenticated(
            path = "/api/v1/devices/push-token",
            method = "DELETE",
            jsonBody = json.encodeToString(PushTokenDeleteRequest(token)),
            allowRefreshRetry = false,
        )

    // --- Public Catalog, Reviews & Public Tenant ---

    suspend fun listCatalogClasses(
        page: Int = 1,
        pageSize: Int = 20,
        search: String? = null,
        categoryId: String? = null,
        tenantId: String? = null,
        type: String? = null,
        minPrice: Long? = null,
        maxPrice: Long? = null,
        sort: String? = null,
    ): CatalogListDataDto = sendPublic(
        path = "/api/v1/catalog/classes",
        method = "GET",
        jsonBody = null,
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!search.isNullOrBlank()) put("search", search.trim())
            if (!categoryId.isNullOrBlank()) put("category_id", categoryId)
            if (!tenantId.isNullOrBlank()) put("tenant_id", tenantId)
            if (!type.isNullOrBlank()) put("type", type)
            if (minPrice != null) put("min_price", minPrice.toString())
            if (maxPrice != null) put("max_price", maxPrice.toString())
            if (!sort.isNullOrBlank()) put("sort", sort)
        },
    )

    suspend fun getCatalogClass(classId: String): CatalogItemDto =
        sendPublic("/api/v1/catalog/classes/$classId", "GET", null)

    suspend fun listClassReviews(
        classId: String,
        page: Int = 1,
        pageSize: Int = 10,
    ): PaginatedResponse<ClassReviewDto> = sendPublic(
        path = "/api/v1/catalog/classes/$classId/reviews",
        method = "GET",
        jsonBody = null,
        queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
    )

    suspend fun getPublicTenant(tenantId: String): PublicTenantDto =
        sendPublic("/api/v1/tenants/$tenantId/public", "GET", null)

    // --- Parent Checkout, Voucher Preview, Schedule Requests & Reviews ---

    suspend fun previewVoucher(classId: String, voucherCode: String): VoucherPreviewResponse =
        sendAuthenticated(
            path = "/api/v1/catalog/classes/$classId/voucher-preview",
            method = "POST",
            jsonBody = json.encodeToString(VoucherPreviewRequest(voucherCode.trim())),
        )

    suspend fun createGroupEnrollment(
        classId: String,
        payload: EnrollmentCheckoutRequest,
        idempotencyKey: String,
    ): EnrollmentCheckoutResponse = sendAuthenticated(
        path = "/api/v1/catalog/classes/$classId/enrollments",
        method = "POST",
        jsonBody = json.encodeToString(payload),
        extraHeaders = mapOf("Idempotency-Key" to idempotencyKey),
    )

    suspend fun createScheduleRequest(
        classId: String,
        payload: CreateScheduleRequestPayload,
    ): ScheduleRequestDto = sendAuthenticated(
        path = "/api/v1/catalog/classes/$classId/schedule-requests",
        method = "POST",
        jsonBody = json.encodeToString(payload),
    )

    suspend fun cancelScheduleRequest(id: String): ScheduleRequestDto =
        sendAuthenticated("/api/v1/schedule-requests/$id/cancel", "POST", "{}")

    suspend fun acceptScheduleRecommendation(id: String): EnrollmentCheckoutResponse =
        sendAuthenticated("/api/v1/schedule-requests/$id/recommendation/accept", "POST", "{}")

    suspend fun declineScheduleRecommendation(id: String): ScheduleRequestDto =
        sendAuthenticated("/api/v1/schedule-requests/$id/recommendation/decline", "POST", "{}")

    suspend fun getEnrollment(id: String): EnrollmentDto =
        sendAuthenticated("/api/v1/enrollments/$id", "GET")

    suspend fun submitEnrollmentReview(enrollmentId: String, rating: Int, comment: String) {
        sendAuthenticatedUnit(
            path = "/api/v1/enrollments/$enrollmentId/review",
            method = "PUT",
            jsonBody = json.encodeToString(SubmitReviewRequest(rating = rating, comment = comment)),
        )
    }

    // --- Invitations ---

    suspend fun verifyInvitation(token: String): InvitationVerifyDto = sendPublic(
        path = "/api/v1/invitations/verify",
        method = "GET",
        jsonBody = null,
        queryParams = mapOf("token" to token.trim()),
    )

    suspend fun registerWithInvitation(payload: InvitationRegisterRequest): AuthUserDto =
        sendPublic("/api/v1/invitations/register", "POST", json.encodeToString(payload))

    suspend fun acceptInvitation(token: String): InvitationAcceptResponse =
        sendAuthenticated(
            path = "/api/v1/invitations/accept",
            method = "POST",
            jsonBody = json.encodeToString(InvitationAcceptRequest(token.trim())),
        )

    suspend fun listInvitations(): List<TenantInvitationDto> =
        sendAuthenticated("/api/v1/invitations", "GET")

    suspend fun createInvitation(email: String, roleId: String): TenantInvitationDto =
        sendAuthenticated(
            path = "/api/v1/invitations",
            method = "POST",
            jsonBody = json.encodeToString(CreateInvitationRequest(email.trim(), roleId)),
        )

    suspend fun revokeInvitation(id: String) {
        sendAuthenticatedUnit("/api/v1/invitations/$id", "DELETE")
    }

    // --- Parent: Students ---

    suspend fun listStudents(page: Int = 1, pageSize: Int = 50): PaginatedResponse<StudentDto> =
        sendAuthenticated(
            path = "/api/v1/students",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun createStudent(payload: StudentUpsertRequest): StudentDto =
        sendAuthenticated("/api/v1/students", "POST", json.encodeToString(payload))

    suspend fun updateStudent(id: String, payload: StudentUpsertRequest): StudentDto =
        sendAuthenticated("/api/v1/students/$id", "PATCH", json.encodeToString(payload))

    suspend fun deleteStudent(id: String) {
        sendAuthenticatedUnit("/api/v1/students/$id", "DELETE")
    }

    // --- Parent & Teacher: Progress ---

    suspend fun listSessions(
        from: String? = null,
        to: String? = null,
        studentId: String? = null,
        classId: String? = null,
        mine: Boolean = false,
        page: Int = 1,
        pageSize: Int = 50,
    ): PaginatedResponse<SessionDto> = sendAuthenticated(
        path = "/api/v1/sessions",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!from.isNullOrBlank()) put("from", from)
            if (!to.isNullOrBlank()) put("to", to)
            if (!studentId.isNullOrBlank()) put("student_id", studentId)
            if (!classId.isNullOrBlank()) put("class_id", classId)
            if (mine) put("mine", "true")
        },
    )

    suspend fun listAttendance(
        studentId: String? = null,
        enrollmentId: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): PaginatedResponse<AttendanceDto> = sendAuthenticated(
        path = "/api/v1/attendance",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!studentId.isNullOrBlank()) put("student_id", studentId)
            if (!enrollmentId.isNullOrBlank()) put("enrollment_id", enrollmentId)
        },
    )

    suspend fun listReports(
        studentId: String? = null,
        enrollmentId: String? = null,
        search: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): PaginatedResponse<ReportDto> = sendAuthenticated(
        path = "/api/v1/reports",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!studentId.isNullOrBlank()) put("student_id", studentId)
            if (!enrollmentId.isNullOrBlank()) put("enrollment_id", enrollmentId)
            if (!search.isNullOrBlank()) put("search", search.trim())
            if (!dateFrom.isNullOrBlank()) put("date_from", dateFrom)
            if (!dateTo.isNullOrBlank()) put("date_to", dateTo)
        },
    )

    suspend fun getReport(id: String): ReportDto =
        sendAuthenticated("/api/v1/reports/$id", "GET")

    // --- Enrollments & Billing ---

    suspend fun listEnrollments(
        studentId: String? = null,
        status: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): PaginatedResponse<EnrollmentDto> = sendAuthenticated(
        path = "/api/v1/enrollments",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!studentId.isNullOrBlank()) put("student_id", studentId)
            if (!status.isNullOrBlank()) put("status", status)
        },
    )

    suspend fun cancelEnrollment(id: String): EnrollmentDto =
        sendAuthenticated("/api/v1/enrollments/$id/cancel", "POST", "{}")

    suspend fun listTransactions(
        enrollmentId: String? = null,
        studentId: String? = null,
        status: String? = null,
        search: String? = null,
        dateBy: String? = null,
        dateFrom: String? = null,
        dateTo: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): PaginatedResponse<BillingTransactionDto> = sendAuthenticated(
        path = "/api/v1/billing/transactions",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            if (!enrollmentId.isNullOrBlank()) put("enrollment_id", enrollmentId)
            if (!studentId.isNullOrBlank()) put("student_id", studentId)
            if (!status.isNullOrBlank()) put("status", status)
            if (!search.isNullOrBlank()) put("search", search.trim())
            if (!dateBy.isNullOrBlank()) put("date_by", dateBy)
            if (!dateFrom.isNullOrBlank()) put("date_from", dateFrom)
            if (!dateTo.isNullOrBlank()) put("date_to", dateTo)
        },
    )

    suspend fun getTransaction(id: String): BillingTransactionDto =
        sendAuthenticated("/api/v1/billing/transactions/$id", "GET")

    suspend fun getSalesSummary(from: String? = null, to: String? = null): SalesSummaryDto =
        sendAuthenticated(
            path = "/api/v1/billing/transactions/summary",
            method = "GET",
            queryParams = buildMap {
                if (!from.isNullOrBlank()) put("from", from)
                if (!to.isNullOrBlank()) put("to", to)
            },
        )

    suspend fun refundTransaction(transactionId: String, reason: String, transferReference: String): TransactionRefundDto =
        sendAuthenticated(
            path = "/api/v1/billing/transactions/$transactionId/refund",
            method = "POST",
            jsonBody = json.encodeToString(RefundTransactionRequest(reason.trim(), transferReference.trim())),
        )

    suspend fun exportTransactionsCsv(
        status: String? = "paid",
        search: String? = null,
        dateBy: String? = "paid_at",
        dateFrom: String? = null,
        dateTo: String? = null,
    ): String {
        val raw = executeAuthenticatedRaw(
            path = "/api/v1/billing/transactions/export",
            method = "GET",
            jsonBody = null,
            queryParams = buildMap {
                if (!status.isNullOrBlank()) put("status", status)
                if (!search.isNullOrBlank()) put("search", search.trim())
                if (!dateBy.isNullOrBlank()) put("date_by", dateBy)
                if (!dateFrom.isNullOrBlank()) put("date_from", dateFrom)
                if (!dateTo.isNullOrBlank()) put("date_to", dateTo)
            },
            acceptHeader = "text/csv, application/json",
            allowRefreshRetry = true,
        )
        if (raw.code !in 200..299) {
            throw ErrorMapper.fromHttpStatus(raw.code, extractMessage(raw.body), extractCode(raw.body))
        }
        return raw.body
    }

    // --- Chat ---

    suspend fun listConversations(page: Int = 1, pageSize: Int = 50): List<ConversationDto> =
        sendAuthenticated(
            path = "/api/v1/chat/conversations",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun getConversation(id: String): ConversationDto =
        sendAuthenticated("/api/v1/chat/conversations/$id", "GET")

    suspend fun createConversation(kind: String, subjectId: String? = null): ConversationDto =
        sendAuthenticated(
            path = "/api/v1/chat/conversations",
            method = "POST",
            jsonBody = json.encodeToString(CreateConversationRequest(kind = kind, subjectId = subjectId)),
        )

    suspend fun listMessages(conversationId: String, limit: Int = 50, before: String? = null): List<ChatMessageDto> =
        sendAuthenticated(
            path = "/api/v1/chat/conversations/$conversationId/messages",
            method = "GET",
            queryParams = buildMap {
                put("limit", limit.toString())
                if (!before.isNullOrBlank()) put("before", before)
            },
        )

    suspend fun sendMessage(
        conversationId: String,
        body: String,
        clientMessageId: String,
    ): ChatMessageDto = sendAuthenticated(
        path = "/api/v1/chat/conversations/$conversationId/messages",
        method = "POST",
        jsonBody = json.encodeToString(SendMessageRequest(body, clientMessageId)),
    )

    suspend fun markConversationRead(conversationId: String) {
        sendAuthenticatedUnit("/api/v1/chat/conversations/$conversationId/read", "POST", "{}")
    }

    suspend fun mintChatWsTicket(): WsTicketResponse =
        sendAuthenticated("/api/v1/chat/ws-tickets", "POST", "{}")

    // --- Teacher & Tenant Ops ---

    suspend fun listSessionAttendees(sessionId: String): List<SessionAttendeeDto> =
        sendAuthenticated("/api/v1/sessions/$sessionId/attendees", "GET")

    suspend fun submitBulkAttendance(request: BulkAttendanceRequest): BulkAttendanceResponse =
        sendAuthenticated("/api/v1/attendance/bulk", "POST", json.encodeToString(request))

    suspend fun rescheduleSession(sessionId: String, request: RescheduleSessionRequest): SessionDto =
        sendAuthenticated("/api/v1/sessions/$sessionId/reschedule", "POST", json.encodeToString(request))

    suspend fun assignSubstituteTutor(sessionId: String, tutorId: String): SessionDto =
        sendAuthenticated(
            "/api/v1/sessions/$sessionId/substitute-tutor",
            "PATCH",
            json.encodeToString(SubstituteTutorRequest(tutorId)),
        )

    suspend fun listTutors(): PaginatedResponse<TutorOptionDto> =
        sendAuthenticated("/api/v1/tutors", "GET", queryParams = mapOf("page" to "1", "page_size" to "100"))

    suspend fun createReport(request: CreateReportRequest): ReportDto =
        sendAuthenticated("/api/v1/reports", "POST", json.encodeToString(request))

    suspend fun updateReport(reportId: String, request: UpdateReportRequest): ReportDto =
        sendAuthenticated("/api/v1/reports/$reportId", "PATCH", json.encodeToString(request))

    suspend fun deleteReport(reportId: String) {
        sendAuthenticatedUnit("/api/v1/reports/$reportId", "DELETE")
    }

    suspend fun listScheduleRequests(status: String? = null): List<ScheduleRequestDto> =
        sendAuthenticated(
            path = "/api/v1/schedule-requests",
            method = "GET",
            queryParams = buildMap {
                if (!status.isNullOrBlank()) put("status", status)
            },
        )

    suspend fun getScheduleRequest(id: String): ScheduleRequestDto =
        sendAuthenticated("/api/v1/schedule-requests/$id", "GET")

    suspend fun approveScheduleRequest(id: String, payload: ApproveScheduleRequestPayload) {
        sendAuthenticatedUnit(
            path = "/api/v1/schedule-requests/$id/approve",
            method = "POST",
            jsonBody = json.encodeToString(payload),
        )
    }

    suspend fun rejectScheduleRequest(id: String, payload: RejectScheduleRequestPayload) {
        sendAuthenticatedUnit(
            path = "/api/v1/schedule-requests/$id/reject",
            method = "POST",
            jsonBody = json.encodeToString(payload),
        )
    }

    suspend fun sendScheduleRequestPaymentLink(id: String): ChatMessageDto =
        sendAuthenticated("/api/v1/schedule-requests/$id/send-payment-link", "POST", "{}")

    // --- Tenant Categories, Classes & Schedules ---

    suspend fun listCategories(page: Int = 1, pageSize: Int = 100, search: String? = null): PaginatedResponse<CategoryDto> =
        sendAuthenticated(
            path = "/api/v1/categories",
            method = "GET",
            queryParams = buildMap {
                put("page", page.toString())
                put("page_size", pageSize.toString())
                if (!search.isNullOrBlank()) put("search", search.trim())
            },
        )

    suspend fun createCategory(payload: CreateCategoryRequest): CategoryDto =
        sendAuthenticated("/api/v1/categories", "POST", json.encodeToString(payload))

    suspend fun updateCategory(id: String, payload: UpdateCategoryRequest): CategoryDto =
        sendAuthenticated("/api/v1/categories/$id", "PATCH", json.encodeToString(payload))

    suspend fun deleteCategory(id: String) {
        sendAuthenticatedUnit("/api/v1/categories/$id", "DELETE")
    }

    suspend fun listClasses(page: Int = 1, pageSize: Int = 50, search: String? = null): PaginatedResponse<ClassEntityDto> =
        sendAuthenticated(
            path = "/api/v1/classes",
            method = "GET",
            queryParams = buildMap {
                put("page", page.toString())
                put("page_size", pageSize.toString())
                if (!search.isNullOrBlank()) put("search", search.trim())
            },
        )

    suspend fun getClassDetail(id: String): ClassEntityDto =
        sendAuthenticated("/api/v1/classes/$id", "GET")

    suspend fun createClassWithCategory(
        payload: CreateClassWithCategoryRequest,
        idempotencyKey: String,
    ): ClassWithCategoryResponse = sendAuthenticated(
        path = "/api/v1/classes/with-category",
        method = "POST",
        jsonBody = json.encodeToString(payload),
        extraHeaders = mapOf("Idempotency-Key" to idempotencyKey),
    )

    suspend fun updateClass(id: String, payload: UpdateClassRequest): ClassEntityDto =
        sendAuthenticated("/api/v1/classes/$id", "PATCH", json.encodeToString(payload))

    suspend fun setClassPublished(id: String, isPublished: Boolean): ClassEntityDto =
        sendAuthenticated("/api/v1/classes/$id/published", "PATCH", json.encodeToString(PublishClassRequest(isPublished)))

    suspend fun deleteClass(id: String) {
        sendAuthenticatedUnit("/api/v1/classes/$id", "DELETE")
    }

    suspend fun listClassSchedules(classId: String, page: Int = 1, pageSize: Int = 100): PaginatedResponse<ClassScheduleDto> =
        sendAuthenticated(
            path = "/api/v1/classes/$classId/schedules",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun createSchedules(payload: CreateSchedulesRequest): CreateSchedulesResponse =
        sendAuthenticated("/api/v1/schedules", "POST", json.encodeToString(payload))

    suspend fun updateSchedulePermanent(payload: PermanentScheduleUpdateRequest): PermanentScheduleUpdateResponse =
        sendAuthenticated("/api/v1/schedules/permanent", "PUT", json.encodeToString(payload))

    suspend fun updateScheduleTutorPermanent(payload: PermanentTutorUpdateRequest): PermanentTutorUpdateResponse =
        sendAuthenticated("/api/v1/schedules/tutor-permanent", "PATCH", json.encodeToString(payload))

    suspend fun deleteSchedule(id: String) {
        sendAuthenticatedUnit("/api/v1/schedules/$id", "DELETE")
    }

    // --- Tenant Vouchers ---

    suspend fun listVouchers(page: Int = 1, pageSize: Int = 20): PaginatedResponse<VoucherDto> =
        sendAuthenticated(
            path = "/api/v1/billing/vouchers",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun createVoucher(payload: CreateVoucherRequest): VoucherDto =
        sendAuthenticated("/api/v1/billing/vouchers", "POST", json.encodeToString(payload))

    suspend fun updateVoucher(id: String, payload: UpdateVoucherRequest): VoucherDto =
        sendAuthenticated("/api/v1/billing/vouchers/$id", "PATCH", json.encodeToString(payload))

    suspend fun deleteVoucher(id: String) {
        sendAuthenticatedUnit("/api/v1/billing/vouchers/$id", "DELETE")
    }

    // --- Tenant Finance ---

    suspend fun getWallet(): WalletDto =
        sendAuthenticated("/api/v1/billing/wallet", "GET")

    suspend fun listLedger(page: Int = 1, pageSize: Int = 20): PaginatedResponse<LedgerEntryDto> =
        sendAuthenticated(
            path = "/api/v1/billing/ledger",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun listBankAccounts(): List<BankAccountDto> =
        sendAuthenticated<BankAccountListDataDto>("/api/v1/billing/bank-accounts", "GET").items

    suspend fun createBankAccount(payload: CreateBankAccountRequest): BankAccountDto =
        sendAuthenticated("/api/v1/billing/bank-accounts", "POST", json.encodeToString(payload))

    suspend fun updateBankAccount(id: String, payload: UpdateBankAccountRequest): BankAccountDto =
        sendAuthenticated("/api/v1/billing/bank-accounts/$id", "PATCH", json.encodeToString(payload))

    suspend fun setPrimaryBankAccount(id: String): BankAccountDto =
        sendAuthenticated("/api/v1/billing/bank-accounts/$id/set-primary", "POST", "{}")

    suspend fun deleteBankAccount(id: String) {
        sendAuthenticatedUnit("/api/v1/billing/bank-accounts/$id", "DELETE")
    }

    suspend fun listWithdrawals(page: Int = 1, pageSize: Int = 20): PaginatedResponse<WithdrawalDto> =
        sendAuthenticated(
            path = "/api/v1/billing/withdrawals",
            method = "GET",
            queryParams = mapOf("page" to page.toString(), "page_size" to pageSize.toString()),
        )

    suspend fun createWithdrawal(payload: CreateWithdrawalRequest): WithdrawalDto =
        sendAuthenticated("/api/v1/billing/withdrawals", "POST", json.encodeToString(payload))

    suspend fun cancelWithdrawal(id: String): WithdrawalDto =
        sendAuthenticated("/api/v1/billing/withdrawals/$id", "DELETE")

    // --- Tenant Members, Creator Requests, Roles & Settings ---

    suspend fun listMembers(
        page: Int = 1,
        pageSize: Int = 20,
        search: String? = null,
        roleId: String? = null,
        status: String? = null,
        sort: String = "joined_at",
    ): PaginatedResponse<MemberDto> = sendAuthenticated(
        path = "/api/v1/members",
        method = "GET",
        queryParams = buildMap {
            put("page", page.toString())
            put("page_size", pageSize.toString())
            put("sort", sort)
            if (!search.isNullOrBlank()) put("search", search.trim())
            if (!roleId.isNullOrBlank()) put("role_id", roleId)
            if (!status.isNullOrBlank()) put("status", status)
        },
    )

    suspend fun updateMemberRole(memberId: String, roleId: String): MemberDto =
        sendAuthenticated(
            "/api/v1/members/$memberId/role",
            "PUT",
            json.encodeToString(UpdateMemberRoleRequest(roleId)),
        )

    suspend fun removeMember(memberId: String) {
        sendAuthenticatedUnit("/api/v1/members/$memberId", "DELETE")
    }

    suspend fun listCreatorRequests(): List<CreatorRequestDto> =
        sendAuthenticated("/api/v1/creator-requests", "GET")

    suspend fun createCreatorRequest(payload: CreateCreatorRequestPayload): CreatorRequestDto =
        sendAuthenticated("/api/v1/creator-requests", "POST", json.encodeToString(payload))

    suspend fun listPermissions(): List<PermissionDto> =
        sendAuthenticated("/api/v1/permissions", "GET")

    suspend fun listRoles(): List<RoleDto> =
        sendAuthenticated("/api/v1/roles", "GET")

    suspend fun createRole(payload: CreateRoleRequest): RoleDto =
        sendAuthenticated("/api/v1/roles", "POST", json.encodeToString(payload))

    suspend fun updateRole(id: String, payload: UpdateRoleRequest): RoleDto =
        sendAuthenticated("/api/v1/roles/$id", "PUT", json.encodeToString(payload))

    suspend fun deleteRole(id: String) {
        sendAuthenticatedUnit("/api/v1/roles/$id", "DELETE")
    }

    suspend fun getTenantSettings(): TenantSettingsDto =
        sendAuthenticated("/api/v1/tenant/settings", "GET")

    suspend fun updateTenantSettings(payload: UpdateTenantSettingsRequest): TenantSettingsDto =
        sendAuthenticated("/api/v1/tenant/settings", "PATCH", json.encodeToString(payload))

    suspend fun getTenantLocation(): TenantLocationDto =
        sendAuthenticated("/api/v1/tenant/settings/location", "GET")

    suspend fun updateTenantLocation(payload: UpdateTenantLocationRequest): TenantLocationDto =
        sendAuthenticated("/api/v1/tenant/settings/location", "PUT", json.encodeToString(payload))

    // --- Core HTTP Plumbing ---

    private suspend inline fun <reified T> sendPublic(
        path: String,
        method: String,
        jsonBody: String?,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
    ): T {
        val raw = executeRaw(path, method, jsonBody, bearerToken = null, queryParams = queryParams, extraHeaders = extraHeaders)
        return decodeEnvelope(raw)
    }

    private suspend inline fun <reified T> sendAuthenticated(
        path: String,
        method: String,
        jsonBody: String? = null,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        allowRefreshRetry: Boolean = true,
    ): T {
        val raw = executeAuthenticatedRaw(path, method, jsonBody, queryParams, extraHeaders, allowRefreshRetry = allowRefreshRetry)
        return decodeEnvelope(raw)
    }

    private suspend fun sendAuthenticatedUnit(
        path: String,
        method: String,
        jsonBody: String? = null,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        allowRefreshRetry: Boolean = true,
    ) {
        val raw = executeAuthenticatedRaw(path, method, jsonBody, queryParams, extraHeaders, allowRefreshRetry = allowRefreshRetry)
        ensureSuccess(raw)
    }

    private suspend fun executeAuthenticatedRaw(
        path: String,
        method: String,
        jsonBody: String?,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        acceptHeader: String = "application/json",
        allowRefreshRetry: Boolean,
    ): RawHttpResponse {
        val initial = tokenStore.load() ?: throw ApiError.SessionExpired
        val response = executeRaw(path, method, jsonBody, initial.accessToken, queryParams, extraHeaders, acceptHeader)
        if (response.code != 401 || !allowRefreshRetry) {
            return response
        }
        val refreshed = refreshCoordinator.refreshIfNeeded(failedAccessToken = initial.accessToken)
        return executeRaw(path, method, jsonBody, refreshed.accessToken, queryParams, extraHeaders, acceptHeader)
    }

    internal fun buildRequest(
        path: String,
        method: String,
        jsonBody: String?,
        bearerToken: String?,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        acceptHeader: String = "application/json",
    ): Request {
        val base = config.apiBaseUrl.trimEnd('/')
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val urlBuilder = (base + cleanPath).toHttpUrl().newBuilder()
        queryParams.forEach { (key, value) ->
            urlBuilder.addQueryParameter(key, value)
        }
        val requestBody = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(urlBuilder.build())
            .header("Accept", acceptHeader)
            // Mobile clients must never send a browser Origin header to the Rust Gateway.
            .removeHeader("Origin")
        extraHeaders.forEach { (key, value) ->
            builder.header(key, value)
        }
        if (!bearerToken.isNullOrEmpty()) {
            builder.header("Authorization", "Bearer $bearerToken")
        }
        when (method.uppercase()) {
            "GET" -> builder.get()
            "POST" -> builder.post(requestBody ?: "".toRequestBody(JSON_MEDIA_TYPE))
            "PUT" -> builder.put(requestBody ?: "".toRequestBody(JSON_MEDIA_TYPE))
            "PATCH" -> builder.patch(requestBody ?: "".toRequestBody(JSON_MEDIA_TYPE))
            "DELETE" -> builder.delete(requestBody)
            else -> builder.method(method, requestBody)
        }
        return builder.build()
    }

    private suspend fun executeRaw(
        path: String,
        method: String,
        jsonBody: String?,
        bearerToken: String?,
        queryParams: Map<String, String> = emptyMap(),
        extraHeaders: Map<String, String> = emptyMap(),
        acceptHeader: String = "application/json",
    ): RawHttpResponse = withContext(Dispatchers.IO) {
        val request = buildRequest(path, method, jsonBody, bearerToken, queryParams, extraHeaders, acceptHeader)
        try {
            httpClient.newCall(request).execute().use { response ->
                RawHttpResponse(
                    code = response.code,
                    body = response.body?.string().orEmpty(),
                )
            }
        } catch (_: IOException) {
            throw ApiError.NetworkUnavailable
        }
    }

    private fun ensureSuccess(raw: RawHttpResponse) {
        if (raw.code !in 200..299) {
            throw ErrorMapper.fromHttpStatus(raw.code, extractMessage(raw.body), extractCode(raw.body))
        }
    }

    private inline fun <reified T> decodeEnvelope(raw: RawHttpResponse): T {
        if (raw.code !in 200..299) {
            throw ErrorMapper.fromHttpStatus(raw.code, extractMessage(raw.body), extractCode(raw.body))
        }
        return try {
            val envelope = json.decodeFromString<ApiEnvelope<T>>(raw.body)
            envelope.data ?: throw ApiError.Decoding
        } catch (error: ApiError) {
            throw error
        } catch (_: Exception) {
            throw ApiError.Decoding
        }
    }

    private fun extractMessage(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            json.decodeFromString<ApiEnvelope<JsonElement>>(body).message
        }.getOrNull()
    }

    private fun extractCode(body: String): String? {
        if (body.isBlank()) return null
        return runCatching {
            json.decodeFromString<ApiEnvelope<JsonElement>>(body).code
        }.getOrNull()
    }

    private data class RawHttpResponse(val code: Int, val body: String)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                chain.proceed(chain.request().newBuilder().removeHeader("Origin").build())
            }
            .build()
    }
}
