package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class PaginationMeta(
    val page: Int = 1,
    @SerialName("page_size") val pageSize: Int = 20,
    @SerialName("total_items") val totalItems: Int = 0,
    @SerialName("total_pages") val totalPages: Int = 0,
)

@Serializable
data class PaginatedResponse<T>(
    val items: List<T> = emptyList(),
    val pagination: PaginationMeta = PaginationMeta(),
)

@Serializable
data class StudentDto(
    val id: String,
    @SerialName("parent_id") val parentId: String = "",
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
    val nickname: String? = null,
    val gender: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
) {
    val fullName: String
        get() = "$firstName $lastName".trim().ifEmpty { nickname.orEmpty() }
}

@Serializable
data class StudentUpsertRequest(
    @SerialName("first_name") val firstName: String,
    @SerialName("last_name") val lastName: String,
    val nickname: String? = null,
    val gender: String? = null,
    @SerialName("date_of_birth") val dateOfBirth: String? = null,
)

@Serializable
data class ClassSummaryDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    val name: String = "",
    val type: String = "",
    val price: Long = 0,
)

@Serializable
data class ScheduleSummaryDto(
    val id: String? = null,
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val location: String? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
)

@Serializable
data class EnrollmentRefDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("student_id") val studentId: String = "",
    @SerialName("class_id") val classId: String = "",
    val status: String = "",
    val student: StudentDto? = null,
    @SerialName("class") val classInfo: ClassSummaryDto? = null,
)

@Serializable
data class SessionDto(
    val id: String,
    @SerialName("class_id") val classId: String = "",
    @SerialName("tutor_id") val tutorId: String? = null,
    @SerialName("session_date") val sessionDate: String = "",
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val status: String = "",
    @SerialName("schedule_id") val scheduleId: String? = null,
    @SerialName("enrollment_id") val enrollmentId: String? = null,
    @SerialName("rescheduled_from_session_id") val rescheduledFromSessionId: String? = null,
    @SerialName("class") val classInfo: ClassSummaryDto? = null,
    val schedule: ScheduleSummaryDto? = null,
    val enrollment: EnrollmentRefDto? = null,
)

@Serializable
data class AttendanceDto(
    val id: String,
    @SerialName("enrollment_id") val enrollmentId: String,
    @SerialName("session_id") val sessionId: String,
    val date: String = "",
    val status: String = "",
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val session: SessionDto? = null,
)

@Serializable
data class ReportDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("enrollment_id") val enrollmentId: String = "",
    @SerialName("reporter_id") val reporterId: String = "",
    val title: String = "",
    @SerialName("evaluation_notes") val evaluationNotes: String? = null,
    val score: Double? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    val enrollment: EnrollmentRefDto? = null,
)

@Serializable
data class PrivateScheduleDto(
    val id: String? = null,
    @SerialName("day_of_week") val dayOfWeek: Int = 1,
    @SerialName("start_time") val startTime: String = "",
    @SerialName("end_time") val endTime: String = "",
    val location: String? = null,
    @SerialName("valid_from") val validFrom: String? = null,
    @SerialName("valid_until") val validUntil: String? = null,
)

@Serializable
data class EnrollmentDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("student_id") val studentId: String = "",
    @SerialName("class_id") val classId: String = "",
    val status: String = "",
    @SerialName("billing_cycle") val billingCycle: String = "",
    @SerialName("schedule_id") val scheduleId: String? = null,
    val schedule: ScheduleSummaryDto? = null,
    @SerialName("private_schedules") val privateSchedules: List<PrivateScheduleDto>? = null,
    @SerialName("joined_at") val joinedAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("class") val classInfo: ClassSummaryDto? = null,
    val student: StudentDto? = null,
)

@Serializable
data class BillingTransactionDto(
    val id: String,
    @SerialName("merchant_order_id") val merchantOrderId: String? = null,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("parent_id") val parentId: String = "",
    @SerialName("student_id") val studentId: String = "",
    @SerialName("enrollment_id") val enrollmentId: String = "",
    @SerialName("subtotal_amount") val subtotalAmount: Long = 0,
    @SerialName("discount_amount") val discountAmount: Long = 0,
    @SerialName("gross_amount") val grossAmount: Long = 0,
    @SerialName("platform_fee") val platformFee: Long = 0,
    @SerialName("payment_gateway_fee") val paymentGatewayFee: Long = 0,
    @SerialName("net_amount") val netAmount: Long = 0,
    val currency: String = "IDR",
    val status: String = "",
    @SerialName("payment_method") val paymentMethod: String? = null,
    @SerialName("va_number") val vaNumber: String? = null,
    @SerialName("qr_string") val qrString: String? = null,
    @SerialName("app_url") val appUrl: String? = null,
    @SerialName("checkout_session_url") val checkoutSessionUrl: String? = null,
    @SerialName("invoice_expires_at") val invoiceExpiresAt: String? = null,
    @SerialName("expired_at") val expiredAt: String? = null,
    @SerialName("paid_at") val paidAt: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
    @SerialName("reconciliation_status") val reconciliationStatus: String? = null,
)
