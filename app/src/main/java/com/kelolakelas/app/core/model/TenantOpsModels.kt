package com.kelolakelas.app.core.model

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class SessionAttendeeDto(
    @SerialName("enrollment_id") val enrollmentId: String,
    @SerialName("student_id") val studentId: String = "",
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
    @SerialName("attendance_status") val attendanceStatus: String? = null,
) {
    val fullName: String
        get() = "$firstName $lastName".trim().ifEmpty { enrollmentId }
}

@Serializable
data class BulkAttendanceItem(
    @SerialName("enrollment_id") val enrollmentId: String,
    val status: String,
)

@Serializable
data class BulkAttendanceRequest(
    @SerialName("session_id") val sessionId: String,
    val items: List<BulkAttendanceItem>,
)

@Serializable
data class BulkAttendanceResponse(
    @SerialName("session_id") val sessionId: String,
    val attendances: List<AttendanceDto> = emptyList(),
)

@Serializable
data class RescheduleSessionRequest(
    @SerialName("new_date") val newDate: String,
    @SerialName("new_start_time") val newStartTime: String,
    @SerialName("new_end_time") val newEndTime: String,
    @SerialName("new_tutor_id") val newTutorId: String? = null,
    val reason: String? = null,
)

@Serializable
data class SubstituteTutorRequest(
    @SerialName("tutor_id") val tutorId: String,
)

@Serializable
data class TutorOptionDto(
    val id: String,
    @SerialName("first_name") val firstName: String = "",
    @SerialName("last_name") val lastName: String = "",
    val email: String = "",
) {
    val fullName: String
        get() = "$firstName $lastName".trim().ifEmpty { email }
}

@Serializable
data class CreateReportRequest(
    @SerialName("enrollment_id") val enrollmentId: String,
    val title: String,
    @SerialName("evaluation_notes") val evaluationNotes: String? = null,
    val score: Double? = null,
)

@Serializable
data class UpdateReportRequest(
    val title: String? = null,
    @SerialName("evaluation_notes") val evaluationNotes: String? = null,
    val score: Double? = null,
)

@Serializable
data class ScheduleSlotDto(
    @SerialName("day_of_week") val dayOfWeek: Int,
    @SerialName("start_time") val startTime: String,
    @SerialName("end_time") val endTime: String,
)

@Serializable
data class ScheduleRequestDto(
    val id: String,
    @SerialName("tenant_id") val tenantId: String = "",
    @SerialName("class_id") val classId: String = "",
    @SerialName("student_id") val studentId: String = "",
    @SerialName("parent_id") val parentId: String = "",
    val status: String = "pending",
    @SerialName("billing_cycle") val billingCycle: String = "monthly",
    @SerialName("payment_method") val paymentMethod: String = "VC",
    @SerialName("private_slot_limit") val privateSlotLimit: Int? = null,
    val slots: List<ScheduleSlotDto> = emptyList(),
    @SerialName("approved_slots") val approvedSlots: List<ScheduleSlotDto>? = null,
    @SerialName("recommended_slots") val recommendedSlots: List<ScheduleSlotDto>? = null,
    val note: String? = null,
    @SerialName("rejection_reason") val rejectionReason: String? = null,
    @SerialName("created_at") val createdAt: String? = null,
    @SerialName("updated_at") val updatedAt: String? = null,
)

@Serializable
data class ApproveScheduleRequestPayload(
    @SerialName("selected_slot_indexes") val selectedSlotIndexes: List<Int>,
    @SerialName("proposal_snapshot") val proposalSnapshot: List<ScheduleSlotDto>,
    @SerialName("expected_private_slot_limit") val expectedPrivateSlotLimit: Int? = null,
)

@Serializable
data class RejectScheduleRequestPayload(
    val reason: String? = null,
    @SerialName("recommended_slots") val recommendedSlots: List<ScheduleSlotDto>? = null,
)
