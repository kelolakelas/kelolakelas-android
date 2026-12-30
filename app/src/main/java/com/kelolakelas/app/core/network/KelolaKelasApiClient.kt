package com.kelolakelas.app.core.network

import com.kelolakelas.app.core.auth.TokenRefreshCoordinator
import com.kelolakelas.app.core.auth.TokenStore
import com.kelolakelas.app.core.config.AppConfig
import com.kelolakelas.app.core.model.ApiEnvelope
import com.kelolakelas.app.core.model.AuthMeResponse
import com.kelolakelas.app.core.model.LoginRequest
import com.kelolakelas.app.core.model.LoginResponse
import com.kelolakelas.app.core.model.LogoutRequest
import com.kelolakelas.app.core.model.LogoutResponse
import com.kelolakelas.app.core.model.OwnMembershipResponse
import com.kelolakelas.app.core.model.PasswordResetConfirmPayload
import com.kelolakelas.app.core.model.PasswordResetRequestPayload
import com.kelolakelas.app.core.model.PushTokenDeleteRequest
import com.kelolakelas.app.core.model.PushTokenDeleteResponse
import com.kelolakelas.app.core.model.PushTokenUpsertRequest
import com.kelolakelas.app.core.model.RefreshRequest
import com.kelolakelas.app.core.model.RefreshResponse
import com.kelolakelas.app.core.model.RegisterRequest
import com.kelolakelas.app.core.model.RegisterResponse
import com.kelolakelas.app.core.model.RegisterTenantRequest
import com.kelolakelas.app.core.model.RegisterTenantResponse
import com.kelolakelas.app.core.model.SwitchTenantRequest
import com.kelolakelas.app.core.model.SwitchTenantResponse
import com.kelolakelas.app.core.model.TenantMembershipChoice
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

    suspend fun registerPushToken(payload: PushTokenUpsertRequest) {
        val raw = executeAuthenticatedRaw(
            path = "/api/v1/devices/push-token",
            method = "PUT",
            jsonBody = json.encodeToString(payload),
            allowRefreshRetry = true,
        )
        ensureSuccess(raw)
    }

    suspend fun unregisterPushToken(token: String? = null): PushTokenDeleteResponse =
        sendAuthenticated(
            path = "/api/v1/devices/push-token",
            method = "DELETE",
            jsonBody = json.encodeToString(PushTokenDeleteRequest(token)),
            allowRefreshRetry = false,
        )

    // --- Parent: Students ---

    suspend fun listStudents(page: Int = 1, pageSize: Int = 50): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.StudentDto> =
        sendAuthenticated("/api/v1/students?page=$page&page_size=$pageSize", "GET")

    suspend fun createStudent(payload: com.kelolakelas.app.core.model.StudentUpsertRequest): com.kelolakelas.app.core.model.StudentDto =
        sendAuthenticated("/api/v1/students", "POST", json.encodeToString(payload))

    suspend fun updateStudent(id: String, payload: com.kelolakelas.app.core.model.StudentUpsertRequest): com.kelolakelas.app.core.model.StudentDto =
        sendAuthenticated("/api/v1/students/$id", "PATCH", json.encodeToString(payload))

    suspend fun deleteStudent(id: String) {
        val raw = executeAuthenticatedRaw("/api/v1/students/$id", "DELETE", null, allowRefreshRetry = true)
        ensureSuccess(raw)
    }

    // --- Parent & Teacher: Progress ---

    suspend fun listSessions(
        from: String? = null,
        to: String? = null,
        studentId: String? = null,
        mine: Boolean = false,
        page: Int = 1,
        pageSize: Int = 50,
    ): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.SessionDto> {
        val params = buildList {
            add("page=$page")
            add("page_size=$pageSize")
            if (!from.isNullOrBlank()) add("from=$from")
            if (!to.isNullOrBlank()) add("to=$to")
            if (!studentId.isNullOrBlank()) add("student_id=$studentId")
            if (mine) add("mine=true")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/sessions?$params", "GET")
    }

    suspend fun listAttendance(
        studentId: String? = null,
        enrollmentId: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.AttendanceDto> {
        val params = buildList {
            add("page=$page")
            add("page_size=$pageSize")
            if (!studentId.isNullOrBlank()) add("student_id=$studentId")
            if (!enrollmentId.isNullOrBlank()) add("enrollment_id=$enrollmentId")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/attendance?$params", "GET")
    }

    suspend fun listReports(
        studentId: String? = null,
        enrollmentId: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.ReportDto> {
        val params = buildList {
            add("page=$page")
            add("page_size=$pageSize")
            if (!studentId.isNullOrBlank()) add("student_id=$studentId")
            if (!enrollmentId.isNullOrBlank()) add("enrollment_id=$enrollmentId")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/reports?$params", "GET")
    }

    suspend fun getReport(id: String): com.kelolakelas.app.core.model.ReportDto =
        sendAuthenticated("/api/v1/reports/$id", "GET")

    // --- Parent: Enrollments & Billing ---

    suspend fun listEnrollments(
        studentId: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.EnrollmentDto> {
        val params = buildList {
            add("page=$page")
            add("page_size=$pageSize")
            if (!studentId.isNullOrBlank()) add("student_id=$studentId")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/enrollments?$params", "GET")
    }

    suspend fun cancelEnrollment(id: String): com.kelolakelas.app.core.model.EnrollmentDto =
        sendAuthenticated("/api/v1/enrollments/$id/cancel", "POST", "{}")

    suspend fun listTransactions(
        enrollmentId: String? = null,
        studentId: String? = null,
        page: Int = 1,
        pageSize: Int = 50,
    ): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.BillingTransactionDto> {
        val params = buildList {
            add("page=$page")
            add("page_size=$pageSize")
            if (!enrollmentId.isNullOrBlank()) add("enrollment_id=$enrollmentId")
            if (!studentId.isNullOrBlank()) add("student_id=$studentId")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/billing/transactions?$params", "GET")
    }

    suspend fun getTransaction(id: String): com.kelolakelas.app.core.model.BillingTransactionDto =
        sendAuthenticated("/api/v1/billing/transactions/$id", "GET")

    // --- Chat ---

    suspend fun listConversations(page: Int = 1, pageSize: Int = 20): List<com.kelolakelas.app.core.model.ConversationDto> =
        sendAuthenticated("/api/v1/chat/conversations?page=$page&page_size=$pageSize", "GET")

    suspend fun getConversation(id: String): com.kelolakelas.app.core.model.ConversationDto =
        sendAuthenticated("/api/v1/chat/conversations/$id", "GET")

    suspend fun listMessages(conversationId: String, limit: Int = 20, before: String? = null): List<com.kelolakelas.app.core.model.ChatMessageDto> {
        val params = buildList {
            add("limit=$limit")
            if (!before.isNullOrBlank()) add("before=$before")
        }.joinToString("&")
        return sendAuthenticated("/api/v1/chat/conversations/$conversationId/messages?$params", "GET")
    }

    suspend fun sendMessage(
        conversationId: String,
        body: String,
        clientMessageId: String,
    ): com.kelolakelas.app.core.model.ChatMessageDto =
        sendAuthenticated(
            path = "/api/v1/chat/conversations/$conversationId/messages",
            method = "POST",
            jsonBody = json.encodeToString(com.kelolakelas.app.core.model.SendMessageRequest(body, clientMessageId)),
        )

    suspend fun markConversationRead(conversationId: String) {
        val raw = executeAuthenticatedRaw(
            path = "/api/v1/chat/conversations/$conversationId/read",
            method = "POST",
            jsonBody = "{}",
            allowRefreshRetry = true,
        )
        ensureSuccess(raw)
    }

    suspend fun mintChatWsTicket(): com.kelolakelas.app.core.model.WsTicketResponse =
        sendAuthenticated("/api/v1/chat/ws-tickets", "POST", "{}")

    // --- Teacher & Tenant Ops ---

    suspend fun listSessionAttendees(sessionId: String): List<com.kelolakelas.app.core.model.SessionAttendeeDto> =
        sendAuthenticated("/api/v1/sessions/$sessionId/attendees", "GET")

    suspend fun submitBulkAttendance(
        request: com.kelolakelas.app.core.model.BulkAttendanceRequest,
    ): com.kelolakelas.app.core.model.BulkAttendanceResponse =
        sendAuthenticated("/api/v1/attendance/bulk", "POST", json.encodeToString(request))

    suspend fun rescheduleSession(
        sessionId: String,
        request: com.kelolakelas.app.core.model.RescheduleSessionRequest,
    ): com.kelolakelas.app.core.model.SessionDto =
        sendAuthenticated("/api/v1/sessions/$sessionId/reschedule", "POST", json.encodeToString(request))

    suspend fun assignSubstituteTutor(
        sessionId: String,
        tutorId: String,
    ): com.kelolakelas.app.core.model.SessionDto =
        sendAuthenticated(
            "/api/v1/sessions/$sessionId/substitute-tutor",
            "PATCH",
            json.encodeToString(com.kelolakelas.app.core.model.SubstituteTutorRequest(tutorId)),
        )

    suspend fun listTutors(): com.kelolakelas.app.core.model.PaginatedResponse<com.kelolakelas.app.core.model.TutorOptionDto> =
        sendAuthenticated("/api/v1/tutors?page=1&page_size=100", "GET")

    suspend fun createReport(request: com.kelolakelas.app.core.model.CreateReportRequest): com.kelolakelas.app.core.model.ReportDto =
        sendAuthenticated("/api/v1/reports", "POST", json.encodeToString(request))

    suspend fun updateReport(
        reportId: String,
        request: com.kelolakelas.app.core.model.UpdateReportRequest,
    ): com.kelolakelas.app.core.model.ReportDto =
        sendAuthenticated("/api/v1/reports/$reportId", "PATCH", json.encodeToString(request))

    suspend fun deleteReport(reportId: String) {
        val raw = executeAuthenticatedRaw("/api/v1/reports/$reportId", "DELETE", null, allowRefreshRetry = true)
        ensureSuccess(raw)
    }

    suspend fun listScheduleRequests(status: String? = null): List<com.kelolakelas.app.core.model.ScheduleRequestDto> {
        val suffix = if (!status.isNullOrBlank()) "?status=$status" else ""
        return sendAuthenticated("/api/v1/schedule-requests$suffix", "GET")
    }

    suspend fun getScheduleRequest(id: String): com.kelolakelas.app.core.model.ScheduleRequestDto =
        sendAuthenticated("/api/v1/schedule-requests/$id", "GET")

    suspend fun approveScheduleRequest(
        id: String,
        payload: com.kelolakelas.app.core.model.ApproveScheduleRequestPayload,
    ) {
        val raw = executeAuthenticatedRaw(
            path = "/api/v1/schedule-requests/$id/approve",
            method = "POST",
            jsonBody = json.encodeToString(payload),
            allowRefreshRetry = true,
        )
        ensureSuccess(raw)
    }

    suspend fun rejectScheduleRequest(
        id: String,
        payload: com.kelolakelas.app.core.model.RejectScheduleRequestPayload,
    ) {
        val raw = executeAuthenticatedRaw(
            path = "/api/v1/schedule-requests/$id/reject",
            method = "POST",
            jsonBody = json.encodeToString(payload),
            allowRefreshRetry = true,
        )
        ensureSuccess(raw)
    }

    suspend fun sendScheduleRequestPaymentLink(id: String): com.kelolakelas.app.core.model.ChatMessageDto =
        sendAuthenticated("/api/v1/schedule-requests/$id/send-payment-link", "POST", "{}")

    private suspend inline fun <reified T> sendPublic(
        path: String,
        method: String,
        jsonBody: String?,
    ): T {
        val raw = executeRaw(path, method, jsonBody, bearerToken = null)
        return decodeEnvelope(raw)
    }

    private suspend inline fun <reified T> sendAuthenticated(
        path: String,
        method: String,
        jsonBody: String? = null,
        allowRefreshRetry: Boolean = true,
    ): T {
        val raw = executeAuthenticatedRaw(path, method, jsonBody, allowRefreshRetry)
        return decodeEnvelope(raw)
    }

    private suspend fun executeAuthenticatedRaw(
        path: String,
        method: String,
        jsonBody: String?,
        allowRefreshRetry: Boolean,
    ): RawHttpResponse {
        val initial = tokenStore.load() ?: throw ApiError.SessionExpired
        val response = executeRaw(path, method, jsonBody, bearerToken = initial.accessToken)
        if (response.code != 401 || !allowRefreshRetry) {
            return response
        }
        val refreshed = refreshCoordinator.refreshIfNeeded(failedAccessToken = initial.accessToken)
        return executeRaw(path, method, jsonBody, bearerToken = refreshed.accessToken)
    }

    internal fun buildRequest(
        path: String,
        method: String,
        jsonBody: String?,
        bearerToken: String?,
    ): Request {
        val base = config.apiBaseUrl.trimEnd('/')
        val cleanPath = if (path.startsWith("/")) path else "/$path"
        val url = (base + cleanPath).toHttpUrl()
        val requestBody = jsonBody?.toRequestBody(JSON_MEDIA_TYPE)
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            // Mobile clients must never send a browser Origin header to the Rust Gateway.
            .removeHeader("Origin")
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
    ): RawHttpResponse = withContext(Dispatchers.IO) {
        val request = buildRequest(path, method, jsonBody, bearerToken)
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
            throw ErrorMapper.fromHttpStatus(raw.code, extractMessage(raw.body))
        }
    }

    private inline fun <reified T> decodeEnvelope(raw: RawHttpResponse): T {
        if (raw.code !in 200..299) {
            throw ErrorMapper.fromHttpStatus(raw.code, extractMessage(raw.body))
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

    private data class RawHttpResponse(val code: Int, val body: String)

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                // Guarantee Origin is never forwarded even if added upstream.
                chain.proceed(chain.request().newBuilder().removeHeader("Origin").build())
            }
            .build()
    }
}
